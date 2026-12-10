package com.example.adblock

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.example.browser.GeckoRuntimeProvider
import com.example.settings.BrowserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates VEYRA Private DNS (DoH), maintained domain blocklists, allowlist/temporary pause
 * management, real-time blocking statistics, and Android network-switch monitoring.
 *
 * Design guarantees:
 * - Zero fabricated or simulated counters: statistics increment ONLY on genuinely blocked requests.
 * - Never interferes with Android's system Private DNS settings.
 * - Never silently disables protection when a DoH provider times out or fails.
 */
class VeyraPrivateDnsController(
    private val appContext: Context,
    private val settingsRepo: BrowserPreferencesRepository,
    private val scope: CoroutineScope,
    val blocklistEngine: DomainBlocklistEngine = DomainBlocklistEngine(appContext),
    private val dohClient: DohClient = DohClient(),
    private val onStatusFeedback: (String) -> Unit = {}
) {
    private val _uiState = MutableStateFlow(
        AdBlockerUiState(
            blocklist = blocklistEngine.getMetadata()
        )
    )
    val uiState: StateFlow<AdBlockerUiState> = _uiState.asStateFlow()

    private val recentDedupeTimestamps = ConcurrentHashMap<String, Long>()
    @Volatile
    var onRequestBlockedObserver: ((domain: String, category: BlockCategory) -> Unit)? = null
    private var statsPersistJob: Job? = null
    private var connectivityCheckJob: Job? = null
    private var lastAppliedConfig: PrivateDnsConfig? = null
    private var hasHydratedFromPreferences = false

    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handleNetworkChanged()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val label = describeNetworkType(networkCapabilities)
            if (_uiState.value.health.networkTypeLabel != label) {
                _uiState.update { it.copy(health = it.health.copy(networkTypeLabel = label)) }
            }
        }

        override fun onLost(network: Network) {
            handleNetworkChanged()
        }
    }

    init {
        GeckoAdBlockBridge.attachEngine(
            engine = blocklistEngine,
            onRealRequestBlocked = { domain, category ->
                recordBlockedRequest(domain = domain, category = category, source = "webext")
            }
        )
        registerNetworkObserver()
    }

    /**
     * Synchronizes persisted config, allowlist, and real stats loaded from [BrowserPreferencesRepository].
     */
    fun onPreferencesUpdated(
        config: PrivateDnsConfig,
        whitelist: List<WhitelistEntry>,
        persistedStats: ProtectionStats
    ) {
        val nowMs = System.currentTimeMillis()
        val activeWhitelist = whitelist.filterNot { it.isExpired(nowMs) }
        if (activeWhitelist.size != whitelist.size) {
            scope.launch { settingsRepo.saveAdBlockWhitelist(activeWhitelist) }
        }

        val configChanged = lastAppliedConfig != config
        lastAppliedConfig = config

        _uiState.update { current ->
            val mergedStats = if (!hasHydratedFromPreferences) {
                persistedStats.copy(
                    sessionBlocked = current.stats.sessionBlocked,
                    lastBlockedDomain = current.stats.lastBlockedDomain,
                    lastBlockedCategory = current.stats.lastBlockedCategory
                )
            } else {
                // Keep the higher real counter so in-flight blocks aren't clobbered before DataStore writes flush
                current.stats.copy(
                    adsBlocked = maxOf(current.stats.adsBlocked, persistedStats.adsBlocked),
                    trackersBlocked = maxOf(current.stats.trackersBlocked, persistedStats.trackersBlocked),
                    maliciousBlocked = maxOf(current.stats.maliciousBlocked, persistedStats.maliciousBlocked),
                    totalBlocked = maxOf(current.stats.totalBlocked, persistedStats.totalBlocked)
                )
            }
            val updatedHealth = if (!config.isProtectionActive) {
                current.health.copy(
                    status = DnsConnectionStatus.DISABLED,
                    activeProviderName = config.resolveActiveProviderLabel(),
                    activeProviderHost = "",
                    isDohEncrypted = false,
                    latencyMs = null,
                    message = "Ad Blocker & Private DNS are turned off",
                    isTesting = false
                )
            } else {
                current.health.copy(
                    activeProviderName = config.resolveActiveProviderLabel(),
                    activeProviderHost = config.resolveActiveProviderHost(),
                    isDohEncrypted = true
                )
            }
            current.copy(
                config = config,
                whitelist = activeWhitelist,
                stats = mergedStats,
                health = updatedHealth
            )
        }
        hasHydratedFromPreferences = true

        GeckoAdBlockBridge.syncWithRuntime(
            runtime = GeckoRuntimeProvider.getRuntimeOrNull(),
            config = config,
            allowlist = activeWhitelist,
            forceFullRuleSync = false
        )

        if (configChanged && config.isProtectionActive) {
            testCurrentDnsConnectivity(silent = true)
        }
    }

    /**
     * Evaluates a GeckoView navigation or redirect request before load.
     */
    fun evaluateNavigationRequest(requestUrl: String, currentPageUrl: String?): BlockDecision {
        val state = _uiState.value
        val decision = blocklistEngine.evaluateRequest(
            requestUrl = requestUrl,
            pageUrl = currentPageUrl,
            config = state.config,
            allowlist = state.whitelist,
            isMainFrame = true
        )
        if (decision is BlockDecision.Block) {
            recordBlockedRequest(decision.requestHost, decision.category, source = "nav")
        }
        return decision
    }

    /**
     * Records a genuinely blocked event reported by GeckoView ContentBlocking.Delegate.
     */
    fun onGeckoContentBlocked(uri: String, isAntiTrackingAdOrTracker: Boolean, isSafeBrowsingThreat: Boolean) {
        val state = _uiState.value
        if (!state.config.isProtectionActive) return
        val host = PrivateDnsValidator.extractHostFromUrl(uri) ?: return
        if (blocklistEngine.isAllowlisted(host, state.whitelist)) return

        val category = blocklistEngine.classifyDomain(host) ?: when {
            isSafeBrowsingThreat -> BlockCategory.MALICIOUS
            isAntiTrackingAdOrTracker -> BlockCategory.TRACKERS
            else -> return
        }
        if (!state.config.isCategoryEnabled(category)) return
        recordBlockedRequest(domain = host, category = category, source = "gecko_cb")
    }

    /**
     * Increments real blocking counters with short-window deduplication so a single
     * request reported by two layers is never double-counted.
     */
    fun recordBlockedRequest(domain: String, category: BlockCategory, source: String) {
        val cleanDomain = domain.trim().lowercase()
        if (cleanDomain.isEmpty()) return

        val now = System.currentTimeMillis()
        val dedupeKey = "$cleanDomain:${category.name}"
        val previous = recentDedupeTimestamps[dedupeKey]
        if (previous != null && (now - previous) < DEDUPE_WINDOW_MS) {
            return
        }
        recentDedupeTimestamps[dedupeKey] = now
        if (recentDedupeTimestamps.size > 256) {
            val cutoff = now - DEDUPE_WINDOW_MS * 4
            recentDedupeTimestamps.entries.removeIf { it.value < cutoff }
        }

        _uiState.update { current ->
            val s = current.stats
            val nextStats = when (category) {
                BlockCategory.ADS -> s.copy(
                    adsBlocked = s.adsBlocked + 1L,
                    totalBlocked = s.totalBlocked + 1L,
                    sessionBlocked = s.sessionBlocked + 1L,
                    lastBlockedDomain = cleanDomain,
                    lastBlockedCategory = category
                )
                BlockCategory.TRACKERS, BlockCategory.ANALYTICS -> s.copy(
                    trackersBlocked = s.trackersBlocked + 1L,
                    totalBlocked = s.totalBlocked + 1L,
                    sessionBlocked = s.sessionBlocked + 1L,
                    lastBlockedDomain = cleanDomain,
                    lastBlockedCategory = category
                )
                BlockCategory.MALICIOUS, BlockCategory.PHISHING -> s.copy(
                    maliciousBlocked = s.maliciousBlocked + 1L,
                    totalBlocked = s.totalBlocked + 1L,
                    sessionBlocked = s.sessionBlocked + 1L,
                    lastBlockedDomain = cleanDomain,
                    lastBlockedCategory = category
                )
            }
            current.copy(stats = nextStats)
        }

        onRequestBlockedObserver?.invoke(cleanDomain, category)
        scheduleStatsPersistence()
    }

    fun setMasterEnabled(enabled: Boolean) {
        val current = _uiState.value.config
        val nextMode = if (enabled) {
            if (current.customProviderInput.isNotBlank()) PrivateDnsMode.CUSTOM else PrivateDnsMode.AUTOMATIC
        } else {
            PrivateDnsMode.OFF
        }
        setMode(nextMode)
    }

    fun setMode(mode: PrivateDnsMode) {
        val current = _uiState.value.config
        if (current.mode == mode) return
        val next = current.copy(mode = mode)
        persistAndApplyConfig(next)
        val statusMsg = when (mode) {
            PrivateDnsMode.OFF -> "VEYRA Private DNS & Ad Blocker turned off"
            PrivateDnsMode.AUTOMATIC -> "Automatic Private DNS enabled (AdGuard DoH)"
            PrivateDnsMode.CUSTOM -> "Custom Private DNS enabled (${next.resolveActiveProviderLabel()})"
        }
        onStatusFeedback(statusMsg)
    }

    fun selectPreset(preset: DnsProviderPreset) {
        val current = _uiState.value.config
        val next = current.copy(
            mode = PrivateDnsMode.CUSTOM,
            selectedPreset = preset,
            customProviderInput = preset.dohUrl
        )
        persistAndApplyConfig(next)
        testCurrentDnsConnectivity(silent = false)
    }

    fun saveCustomProvider(rawInput: String): DnsValidationResult {
        val validation = PrivateDnsValidator.validateProviderInput(rawInput)
        if (validation is DnsValidationResult.Invalid) {
            onStatusFeedback(validation.reason)
            return validation
        }
        val valid = validation as DnsValidationResult.Valid
        val matchedPreset = DnsProviderPreset.entries.firstOrNull {
            it.dohUrl.equals(valid.dohUrl, ignoreCase = true) ||
                it.hostname.equals(valid.hostname, ignoreCase = true)
        }
        val next = _uiState.value.config.copy(
            mode = PrivateDnsMode.CUSTOM,
            selectedPreset = matchedPreset ?: _uiState.value.config.selectedPreset,
            customProviderInput = valid.dohUrl
        )
        persistAndApplyConfig(next)
        onStatusFeedback("Saved Private DNS provider: ${valid.hostname}")
        testCurrentDnsConnectivity(silent = false)
        return valid
    }

    fun setStrictDohOnly(strict: Boolean) {
        val next = _uiState.value.config.copy(strictDohOnly = strict)
        persistAndApplyConfig(next)
    }

    fun setCategoryEnabled(category: BlockCategory, enabled: Boolean) {
        val c = _uiState.value.config
        val next = when (category) {
            BlockCategory.ADS -> c.copy(blockAds = enabled)
            BlockCategory.TRACKERS -> c.copy(blockTrackers = enabled)
            BlockCategory.ANALYTICS -> c.copy(blockAnalytics = enabled)
            BlockCategory.MALICIOUS -> c.copy(blockMalicious = enabled)
            BlockCategory.PHISHING -> c.copy(blockPhishing = enabled)
        }
        persistAndApplyConfig(next)
    }

    fun testCurrentDnsConnectivity(
        overrideInput: String? = null,
        silent: Boolean = false
    ) {
        val config = _uiState.value.config
        if (overrideInput == null && !config.isProtectionActive) {
            _uiState.update {
                it.copy(
                    health = it.health.copy(
                        status = DnsConnectionStatus.DISABLED,
                        latencyMs = null,
                        isDohEncrypted = false,
                        isTesting = false,
                        message = "Turn on Automatic or Custom DNS to test connectivity"
                    )
                )
            }
            return
        }

        val targetUrl: String
        val targetHost: String
        val providerLabel: String

        if (!overrideInput.isNullOrBlank()) {
            val validation = PrivateDnsValidator.validateProviderInput(overrideInput)
            if (validation is DnsValidationResult.Invalid) {
                _uiState.update {
                    it.copy(
                        health = it.health.copy(
                            status = DnsConnectionStatus.ERROR,
                            isTesting = false,
                            latencyMs = null,
                            message = validation.reason
                        )
                    )
                }
                if (!silent) onStatusFeedback(validation.reason)
                return
            }
            val valid = validation as DnsValidationResult.Valid
            targetUrl = valid.dohUrl
            targetHost = valid.hostname
            providerLabel = valid.hostname
        } else {
            targetUrl = config.resolveActiveDohUrl() ?: return
            targetHost = config.resolveActiveProviderHost()
            providerLabel = config.resolveActiveProviderLabel()
        }

        val networkLabel = currentNetworkLabel()
        if (networkLabel == "Offline") {
            _uiState.update {
                it.copy(
                    health = DnsHealthState(
                        status = DnsConnectionStatus.OFFLINE,
                        activeProviderName = providerLabel,
                        activeProviderHost = targetHost,
                        isDohEncrypted = true,
                        latencyMs = null,
                        message = "Device is offline. Local blocklist protection remains active.",
                        checkedAt = System.currentTimeMillis(),
                        networkTypeLabel = networkLabel,
                        isTesting = false
                    )
                )
            }
            if (!silent) onStatusFeedback("Offline: unable to test DNS provider right now")
            return
        }

        connectivityCheckJob?.cancel()
        connectivityCheckJob = scope.launch {
            _uiState.update {
                it.copy(
                    health = it.health.copy(
                        status = DnsConnectionStatus.CHECKING,
                        activeProviderName = providerLabel,
                        activeProviderHost = targetHost,
                        isDohEncrypted = true,
                        networkTypeLabel = networkLabel,
                        isTesting = true,
                        message = "Verifying encrypted DoH connection to $targetHost…"
                    )
                )
            }

            val result = dohClient.testProviderConnectivity(targetUrl)
            val checkedAt = System.currentTimeMillis()
            val nextHealth = when (result) {
                is DohQueryResult.Success -> {
                    DnsHealthState(
                        status = DnsConnectionStatus.CONNECTED,
                        activeProviderName = providerLabel,
                        activeProviderHost = targetHost,
                        isDohEncrypted = true,
                        latencyMs = result.latencyMs,
                        message = "Encrypted ${result.protocolLabel} active • ${result.latencyMs} ms",
                        checkedAt = checkedAt,
                        networkTypeLabel = currentNetworkLabel(),
                        isTesting = false
                    )
                }
                is DohQueryResult.Failure -> {
                    // Never silently disable protection: mark degraded/error while local blocklists stay active
                    val fallbackAllowed = !_uiState.value.config.strictDohOnly
                    val nextStatus = when {
                        currentNetworkLabel() == "Offline" -> DnsConnectionStatus.OFFLINE
                        fallbackAllowed && (result.isTimeout || result.isOfflineOrDnsError) -> DnsConnectionStatus.DEGRADED
                        else -> DnsConnectionStatus.ERROR
                    }
                    val detail = if (nextStatus == DnsConnectionStatus.DEGRADED) {
                        "${result.message}. Using graceful fallback while local ad blocking stays active."
                    } else {
                        "${result.message}. Local request blocking remains enabled."
                    }
                    DnsHealthState(
                        status = nextStatus,
                        activeProviderName = providerLabel,
                        activeProviderHost = targetHost,
                        isDohEncrypted = false,
                        latencyMs = null,
                        message = detail,
                        checkedAt = checkedAt,
                        networkTypeLabel = currentNetworkLabel(),
                        isTesting = false
                    )
                }
            }

            _uiState.update { it.copy(health = nextHealth) }
            if (!silent) {
                onStatusFeedback(
                    if (nextHealth.status == DnsConnectionStatus.CONNECTED) {
                        "DNS verified: $targetHost (${nextHealth.latencyMs} ms)"
                    } else {
                        nextHealth.message
                    }
                )
            }
        }
    }

    fun addWhitelistDomain(rawInput: String): Boolean {
        val domain = PrivateDnsValidator.normalizeAllowlistDomain(rawInput)
        if (domain == null) {
            onStatusFeedback("Enter a valid website domain (e.g. example.com)")
            return false
        }
        val currentList = _uiState.value.whitelist.filterNot { it.domain == domain || it.isExpired() }
        val updated = listOf(WhitelistEntry(domain = domain, addedAt = System.currentTimeMillis(), expiresAt = null)) + currentList
        persistAndApplyWhitelist(updated)
        onStatusFeedback("Added $domain to allowlist")
        return true
    }

    fun temporarilyPauseForSite(rawUrlOrDomain: String, durationMinutes: Int = DEFAULT_TEMP_PAUSE_MINUTES): Boolean {
        val domain = PrivateDnsValidator.normalizeAllowlistDomain(rawUrlOrDomain)
        if (domain == null) {
            onStatusFeedback("Open a valid website to pause protection")
            return false
        }
        val now = System.currentTimeMillis()
        val expiresAt = now + durationMinutes.coerceIn(5, 240) * 60_000L
        val currentList = _uiState.value.whitelist.filterNot { it.domain == domain || it.isExpired(now) }
        val updated = listOf(WhitelistEntry(domain = domain, addedAt = now, expiresAt = expiresAt)) + currentList
        persistAndApplyWhitelist(updated)
        onStatusFeedback("Protection paused for $domain ($durationMinutes min)")
        return true
    }

    fun removeWhitelistDomain(rawUrlOrDomain: String) {
        val domain = PrivateDnsValidator.normalizeAllowlistDomain(rawUrlOrDomain)
            ?: rawUrlOrDomain.trim().lowercase()
        val current = _uiState.value.whitelist
        val updated = current.filterNot { it.domain == domain }
        if (updated.size == current.size) return
        persistAndApplyWhitelist(updated)
        onStatusFeedback("Protection restored for $domain")
    }

    fun restoreAllTemporaryPauses() {
        val current = _uiState.value.whitelist
        val updated = current.filterNot { it.isTemporary }
        if (updated.size == current.size) return
        persistAndApplyWhitelist(updated)
        onStatusFeedback("Restored protection for all temporarily paused sites")
    }

    fun getWhitelistEntryForUrl(url: String?): WhitelistEntry? {
        val domain = url?.let { PrivateDnsValidator.normalizeAllowlistDomain(it) } ?: return null
        val now = System.currentTimeMillis()
        return _uiState.value.whitelist.firstOrNull { entry ->
            !entry.isExpired(now) && (domain == entry.domain || domain.endsWith(".${entry.domain}"))
        }
    }

    fun refreshBlocklists() {
        if (_uiState.value.blocklist.isUpdating) return
        scope.launch {
            _uiState.update { it.copy(blocklist = it.blocklist.copy(isUpdating = true)) }
            val result = blocklistEngine.refreshCommunityLists()
            result.onSuccess { updatedMeta ->
                _uiState.update { it.copy(blocklist = updatedMeta.copy(isUpdating = false)) }
                GeckoAdBlockBridge.syncWithRuntime(
                    runtime = GeckoRuntimeProvider.getRuntimeOrNull(),
                    config = _uiState.value.config,
                    allowlist = _uiState.value.whitelist,
                    forceFullRuleSync = true
                )
                onStatusFeedback("Updated blocklists (${updatedMeta.totalRules} active domains)")
            }.onFailure { err ->
                _uiState.update { it.copy(blocklist = blocklistEngine.getMetadata(isUpdating = false)) }
                onStatusFeedback(err.message ?: "Unable to update blocklists right now")
            }
        }
    }

    fun resetStatistics() {
        statsPersistJob?.cancel()
        val zeroed = ProtectionStats()
        _uiState.update { it.copy(stats = zeroed) }
        scope.launch {
            settingsRepo.saveProtectionStats(zeroed)
        }
        onStatusFeedback("Blocking statistics reset to zero")
    }

    fun onGeckoRuntimeReady() {
        val state = _uiState.value
        GeckoAdBlockBridge.syncWithRuntime(
            runtime = GeckoRuntimeProvider.getRuntimeOrNull(),
            config = state.config,
            allowlist = state.whitelist,
            forceFullRuleSync = true
        )
    }

    fun cleanup() {
        connectivityCheckJob?.cancel()
        statsPersistJob?.cancel()
        runCatching {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        }
    }

    private fun persistAndApplyConfig(config: PrivateDnsConfig) {
        lastAppliedConfig = config
        _uiState.update { current ->
            current.copy(
                config = config,
                health = if (!config.isProtectionActive) {
                    current.health.copy(
                        status = DnsConnectionStatus.DISABLED,
                        activeProviderName = config.resolveActiveProviderLabel(),
                        activeProviderHost = "",
                        isDohEncrypted = false,
                        latencyMs = null,
                        message = "Ad Blocker & Private DNS are turned off",
                        isTesting = false
                    )
                } else {
                    current.health.copy(
                        activeProviderName = config.resolveActiveProviderLabel(),
                        activeProviderHost = config.resolveActiveProviderHost(),
                        isDohEncrypted = true
                    )
                }
            )
        }
        scope.launch { settingsRepo.savePrivateDnsConfig(config) }
        GeckoAdBlockBridge.syncWithRuntime(
            runtime = GeckoRuntimeProvider.getRuntimeOrNull(),
            config = config,
            allowlist = _uiState.value.whitelist,
            forceFullRuleSync = false
        )
    }

    private fun persistAndApplyWhitelist(entries: List<WhitelistEntry>) {
        _uiState.update { it.copy(whitelist = entries) }
        scope.launch { settingsRepo.saveAdBlockWhitelist(entries) }
        GeckoAdBlockBridge.syncWithRuntime(
            runtime = GeckoRuntimeProvider.getRuntimeOrNull(),
            config = _uiState.value.config,
            allowlist = entries,
            forceFullRuleSync = false
        )
    }

    private fun scheduleStatsPersistence() {
        statsPersistJob?.cancel()
        statsPersistJob = scope.launch {
            delay(STATS_PERSIST_DEBOUNCE_MS)
            settingsRepo.saveProtectionStats(_uiState.value.stats)
        }
    }

    private fun registerNetworkObserver() {
        try {
            connectivityManager?.registerDefaultNetworkCallback(networkCallback)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register NetworkCallback: ${t.javaClass.simpleName}")
        }
    }

    private fun handleNetworkChanged() {
        val label = currentNetworkLabel()
        val config = _uiState.value.config
        if (!config.isProtectionActive) {
            _uiState.update { it.copy(health = it.health.copy(networkTypeLabel = label)) }
            return
        }
        if (label == "Offline") {
            _uiState.update {
                it.copy(
                    health = it.health.copy(
                        status = DnsConnectionStatus.OFFLINE,
                        networkTypeLabel = label,
                        latencyMs = null,
                        message = "Network unavailable. Local blocklist protection remains active."
                    )
                )
            }
        } else {
            // Re-verify DoH connectivity cleanly after Wi-Fi / Cellular network switch
            scope.launch {
                delay(450L)
                testCurrentDnsConnectivity(silent = true)
            }
        }
    }

    private fun currentNetworkLabel(): String {
        val cm = connectivityManager ?: return "Active Network"
        val active = runCatching { cm.activeNetwork }.getOrNull() ?: return "Offline"
        val caps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull() ?: return "Offline"
        return describeNetworkType(caps)
    }

    private fun describeNetworkType(caps: NetworkCapabilities): String {
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN Network"
            else -> "Online"
        }
    }

    companion object {
        private const val TAG = "VeyraPrivateDns"
        private const val DEDUPE_WINDOW_MS = 1_500L
        private const val STATS_PERSIST_DEBOUNCE_MS = 1_200L
        const val DEFAULT_TEMP_PAUSE_MINUTES = 30
    }
}
