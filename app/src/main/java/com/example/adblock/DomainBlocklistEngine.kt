package com.example.adblock

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * High-speed, thread-safe DNS & domain blocklist engine for VEYRA Browser.
 *
 * - Loads maintained categorized baseline lists from `assets/adblock/veyra_blocklist.txt`
 *   so protection is active immediately on first launch and offline.
 * - Supports live HTTPS updates from maintained public hosts lists (Peter Lowe's Ad Servers
 *   and URLhaus threat hostfile), caching parsed domains privately in `filesDir/adblock/`.
 * - Uses O(labels) parent-domain suffix matching with zero regex overhead per request.
 * - Preserves authentication/OAuth/passkey domains and allowlisted websites so normal browsing never breaks.
 */
class DomainBlocklistEngine(
    private val context: Context? = null,
    private val httpClient: OkHttpClient = defaultUpdateClient()
) {
    private data class RuleSnapshot(
        val ads: Set<String> = emptySet(),
        val trackers: Set<String> = emptySet(),
        val analytics: Set<String> = emptySet(),
        val malicious: Set<String> = emptySet(),
        val phishing: Set<String> = emptySet(),
        val lastUpdatedAt: Long = 0L,
        val sourceLabel: String = "Built-in VEYRA Blocklists"
    ) {
        fun toMetadata(isUpdating: Boolean = false): BlocklistMetadata {
            return BlocklistMetadata(
                totalRules = ads.size + trackers.size + analytics.size + malicious.size + phishing.size,
                adsCount = ads.size,
                trackersCount = trackers.size,
                analyticsCount = analytics.size,
                maliciousCount = malicious.size,
                phishingCount = phishing.size,
                lastUpdatedAt = lastUpdatedAt,
                sourceLabel = sourceLabel,
                isUpdating = isUpdating
            )
        }
    }

    private val snapshotRef = AtomicReference(RuleSnapshot())

    init {
        loadLocalLists()
    }

    fun getMetadata(isUpdating: Boolean = false): BlocklistMetadata {
        return snapshotRef.get().toMetadata(isUpdating = isUpdating)
    }

    /**
     * Loads the bundled baseline list plus any cached HTTPS community updates.
     */
    fun loadLocalLists(): BlocklistMetadata {
        val bundledRaw = readBundledAssetText()
        val parsed = parseCategorizedBlocklist(bundledRaw)

        val ads = LinkedHashSet(parsed.ads)
        val trackers = LinkedHashSet(parsed.trackers)
        val analytics = LinkedHashSet(parsed.analytics)
        val malicious = LinkedHashSet(parsed.malicious)
        val phishing = LinkedHashSet(parsed.phishing)

        var lastUpdatedAt = 0L
        var sourceLabel = "Built-in VEYRA Blocklists"

        val cacheFile = getCommunityCacheFile()
        if (cacheFile != null && cacheFile.exists() && cacheFile.length() > 0L) {
            runCatching {
                val cachedParsed = parseCategorizedBlocklist(cacheFile.readText(Charsets.UTF_8))
                ads.addAll(cachedParsed.ads)
                trackers.addAll(cachedParsed.trackers)
                analytics.addAll(cachedParsed.analytics)
                malicious.addAll(cachedParsed.malicious)
                phishing.addAll(cachedParsed.phishing)
                lastUpdatedAt = cacheFile.lastModified()
                sourceLabel = "VEYRA + Maintained Community Lists"
            }
        }

        val next = RuleSnapshot(
            ads = ads,
            trackers = trackers,
            analytics = analytics,
            malicious = malicious,
            phishing = phishing,
            lastUpdatedAt = lastUpdatedAt,
            sourceLabel = sourceLabel
        )
        snapshotRef.set(next)
        return next.toMetadata()
    }

    /**
     * Downloads fresh maintained blocklists strictly over HTTPS and merges them atomically
     * with the bundled baseline rules. Never wipes existing rules if offline or on error.
     */
    suspend fun refreshCommunityLists(): Result<BlocklistMetadata> = withContext(Dispatchers.IO) {
        val fetchedAds = LinkedHashSet<String>()
        val fetchedMalicious = LinkedHashSet<String>()
        var succeededSources = 0

        // 1. Peter Lowe's maintained Ad & Tracking Server list (HTTPS)
        fetchHostsDomains(PETER_LOWE_LIST_URL, maxDomains = MAX_REMOTE_ADS_DOMAINS)?.let { domains ->
            if (domains.isNotEmpty()) {
                fetchedAds.addAll(domains)
                succeededSources++
            }
        }

        // 2. URLhaus Abuse.ch maintained Malicious hostfile (HTTPS)
        fetchHostsDomains(URLHAUS_HOSTFILE_URL, maxDomains = MAX_REMOTE_MALICIOUS_DOMAINS)?.let { domains ->
            if (domains.isNotEmpty()) {
                fetchedMalicious.addAll(domains)
                succeededSources++
            }
        }

        if (succeededSources == 0) {
            return@withContext Result.failure(IllegalStateException("Could not reach remote blocklist feeds. Keeping active local protection lists."))
        }

        // Persist safely in app-private filesDir so updates survive restarts
        val cacheFile = getCommunityCacheFile()
        if (cacheFile != null) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                tmp.bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.appendLine("# VEYRA Maintained Community Blocklist Cache")
                    writer.appendLine("[ADS]")
                    fetchedAds.forEach { writer.appendLine(it) }
                    writer.appendLine("[MALICIOUS]")
                    fetchedMalicious.forEach { writer.appendLine(it) }
                }
                if (!tmp.renameTo(cacheFile)) {
                    tmp.copyTo(cacheFile, overwrite = true)
                    tmp.delete()
                }
            }
        }

        val updatedMeta = loadLocalLists()
        Result.success(updatedMeta)
    }

    /**
     * Evaluates a browser request or navigation against the active configuration, allowlist,
     * and loaded blocklists.
     */
    fun evaluateRequest(
        requestUrl: String,
        pageUrl: String?,
        config: PrivateDnsConfig,
        allowlist: List<WhitelistEntry>,
        isMainFrame: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): BlockDecision {
        if (!config.isProtectionActive) return BlockDecision.Allow

        val requestHost = PrivateDnsValidator.extractHostFromUrl(requestUrl)
            ?: return BlockDecision.Allow

        if (isProtectedAuthOrCoreHost(requestHost)) {
            return BlockDecision.Allow
        }

        val pageHost = PrivateDnsValidator.extractHostFromUrl(pageUrl)
        if (isAllowlisted(pageHost, allowlist, nowMs) || isAllowlisted(requestHost, allowlist, nowMs)) {
            return BlockDecision.Allow
        }

        val snapshot = snapshotRef.get()

        if (config.isCategoryEnabled(BlockCategory.MALICIOUS)) {
            findSuffixMatch(requestHost, snapshot.malicious)?.let { matched ->
                return BlockDecision.Block(BlockCategory.MALICIOUS, matched, requestHost)
            }
        }

        if (config.isCategoryEnabled(BlockCategory.PHISHING)) {
            findSuffixMatch(requestHost, snapshot.phishing)?.let { matched ->
                return BlockDecision.Block(BlockCategory.PHISHING, matched, requestHost)
            }
        }

        if (config.isCategoryEnabled(BlockCategory.ADS)) {
            findSuffixMatch(requestHost, snapshot.ads)?.let { matched ->
                return BlockDecision.Block(BlockCategory.ADS, matched, requestHost)
            }
        }

        if (!isMainFrame && config.isCategoryEnabled(BlockCategory.TRACKERS)) {
            findSuffixMatch(requestHost, snapshot.trackers)?.let { matched ->
                return BlockDecision.Block(BlockCategory.TRACKERS, matched, requestHost)
            }
        }

        if (!isMainFrame && config.isCategoryEnabled(BlockCategory.ANALYTICS)) {
            findSuffixMatch(requestHost, snapshot.analytics)?.let { matched ->
                return BlockDecision.Block(BlockCategory.ANALYTICS, matched, requestHost)
            }
        }

        return BlockDecision.Allow
    }

    /**
     * Classifies a domain blocked externally (for example by GeckoView's native ContentBlocking)
     * using VEYRA's categorized rules when available.
     */
    fun classifyDomain(domain: String): BlockCategory? {
        val clean = domain.trim().lowercase(Locale.US).trimEnd('.')
        if (clean.isEmpty()) return null
        val snapshot = snapshotRef.get()
        return when {
            findSuffixMatch(clean, snapshot.malicious) != null -> BlockCategory.MALICIOUS
            findSuffixMatch(clean, snapshot.phishing) != null -> BlockCategory.PHISHING
            findSuffixMatch(clean, snapshot.ads) != null -> BlockCategory.ADS
            findSuffixMatch(clean, snapshot.trackers) != null -> BlockCategory.TRACKERS
            findSuffixMatch(clean, snapshot.analytics) != null -> BlockCategory.ANALYTICS
            else -> null
        }
    }

    /**
     * Serializes the active config, allowlist, and categorized blocklists into a JSON message
     * consumed by `assets/extensions/veyra_adblock/background.js`.
     */
    fun buildWebExtensionSyncPayload(
        config: PrivateDnsConfig,
        allowlist: List<WhitelistEntry>,
        includeRules: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): JSONObject {
        val activeAllowlist = allowlist.filterNot { it.isExpired(nowMs) }
        val allowArray = JSONArray()
        activeAllowlist.forEach { entry ->
            allowArray.put(
                JSONObject().apply {
                    put("domain", entry.domain)
                    put("expiresAt", entry.expiresAt ?: 0L)
                }
            )
        }

        val payload = JSONObject().apply {
            put("type", if (includeRules) "full_sync" else "config")
            put("enabled", config.isProtectionActive)
            put("blockAds", config.blockAds)
            put("blockTrackers", config.blockTrackers)
            put("blockAnalytics", config.blockAnalytics)
            put("blockMalicious", config.blockMalicious)
            put("blockPhishing", config.blockPhishing)
            put("allowlist", allowArray)
        }

        if (includeRules) {
            val snapshot = snapshotRef.get()
            payload.put("ads", JSONArray(snapshot.ads))
            payload.put("trackers", JSONArray(snapshot.trackers))
            payload.put("analytics", JSONArray(snapshot.analytics))
            payload.put("malicious", JSONArray(snapshot.malicious))
            payload.put("phishing", JSONArray(snapshot.phishing))
        }
        return payload
    }

    /**
     * Checks whether [host] (or any parent domain) is currently allowlisted (permanent or active pause).
     */
    fun isAllowlisted(
        host: String?,
        allowlist: List<WhitelistEntry>,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (host.isNullOrBlank() || allowlist.isEmpty()) return false
        val clean = host.lowercase(Locale.US).trimEnd('.').removePrefix("www.")
        val activeDomains = allowlist
            .asSequence()
            .filterNot { it.isExpired(nowMs) }
            .map { it.domain.lowercase(Locale.US).removePrefix("www.") }
            .toHashSet()
        return findSuffixMatch(clean, activeDomains) != null
    }

    private fun fetchHostsDomains(url: String, maxDomains: Int): Set<String>? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val request = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", "VEYRA-Browser/1.0")
            .build()

        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body ?: return@runCatching null
                val domains = LinkedHashSet<String>()
                var bytesRead = 0
                body.charStream().buffered().useLines { lines ->
                    for (line in lines) {
                        bytesRead += line.length + 1
                        if (bytesRead > MAX_REMOTE_LIST_BYTES || domains.size >= maxDomains) break
                        parseHostsLineDomain(line)?.let { domain ->
                            if (!isProtectedAuthOrCoreHost(domain)) {
                                domains.add(domain)
                            }
                        }
                    }
                }
                domains
            }
        }.getOrNull()
    }

    private fun readBundledAssetText(): String {
        val ctx = context ?: return FALLBACK_EMBEDDED_LIST
        return runCatching {
            ctx.assets.open(BUNDLED_ASSET_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse { FALLBACK_EMBEDDED_LIST }
    }

    private fun getCommunityCacheFile(): File? {
        val ctx = context ?: return null
        return File(File(ctx.filesDir, "adblock"), "community_lists.txt")
    }

    internal fun findSuffixMatch(host: String, rules: Set<String>): String? {
        if (host.isEmpty() || rules.isEmpty()) return null
        var candidate = host
        while (candidate.isNotEmpty()) {
            if (candidate in rules) return candidate
            val dot = candidate.indexOf('.')
            if (dot == -1) break
            candidate = candidate.substring(dot + 1)
        }
        return null
    }

    companion object {
        private const val BUNDLED_ASSET_PATH = "adblock/veyra_blocklist.txt"
        private const val PETER_LOWE_LIST_URL =
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext"
        private const val URLHAUS_HOSTFILE_URL =
            "https://urlhaus.abuse.ch/downloads/hostfile/"
        private const val MAX_REMOTE_LIST_BYTES = 1_500_000
        private const val MAX_REMOTE_ADS_DOMAINS = 3_500
        private const val MAX_REMOTE_MALICIOUS_DOMAINS = 2_500

        private val PROTECTED_AUTH_SUFFIXES = setOf(
            "accounts.google.com",
            "apis.google.com",
            "gstatic.com",
            "appleid.apple.com",
            "login.microsoftonline.com",
            "login.live.com",
            "github.com",
            "challenges.cloudflare.com"
        )

        private val FALLBACK_EMBEDDED_LIST = """
            [ADS]
            doubleclick.net
            googlesyndication.com
            googleadservices.com
            adservice.google.com
            taboola.com
            outbrain.com
            criteo.com
            amazon-adsystem.com
            pubmatic.com
            rubiconproject.com
            adnxs.com
            [TRACKERS]
            scorecardresearch.com
            quantserve.com
            hotjar.com
            fullstory.com
            clarity.ms
            appsflyer.com
            adjust.com
            [ANALYTICS]
            google-analytics.com
            googletagmanager.com
            mixpanel.com
            segment.io
            amplitude.com
            newrelic.com
            [MALICIOUS]
            coinhive.com
            coin-hive.com
            authedmine.com
            cryptoloot.pro
            malware.testing.google.test
            testsafebrowsing.appspot.com
            [PHISHING]
            phishing.testing.google.test
            login-verify-account-alert.test
            paypal-security-verify-login.test
        """.trimIndent()

        private fun defaultUpdateClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .callTimeout(18, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        internal fun isProtectedAuthOrCoreHost(host: String): Boolean {
            val lower = host.lowercase(Locale.US).trimEnd('.')
            return PROTECTED_AUTH_SUFFIXES.any { safe ->
                lower == safe || lower.endsWith(".$safe")
            }
        }

        internal data class ParsedCategories(
            val ads: Set<String>,
            val trackers: Set<String>,
            val analytics: Set<String>,
            val malicious: Set<String>,
            val phishing: Set<String>
        )

        internal fun parseCategorizedBlocklist(raw: String): ParsedCategories {
            val ads = LinkedHashSet<String>()
            val trackers = LinkedHashSet<String>()
            val analytics = LinkedHashSet<String>()
            val malicious = LinkedHashSet<String>()
            val phishing = LinkedHashSet<String>()

            var current = BlockCategory.ADS
            raw.lineSequence().forEach { rawLine ->
                val line = rawLine.substringBefore('#').trim()
                if (line.isEmpty()) return@forEach
                when (line.uppercase(Locale.US)) {
                    "[ADS]" -> current = BlockCategory.ADS
                    "[TRACKERS]" -> current = BlockCategory.TRACKERS
                    "[ANALYTICS]" -> current = BlockCategory.ANALYTICS
                    "[MALICIOUS]" -> current = BlockCategory.MALICIOUS
                    "[PHISHING]" -> current = BlockCategory.PHISHING
                    else -> {
                        val domain = parseHostsLineDomain(line) ?: return@forEach
                        when (current) {
                            BlockCategory.ADS -> ads.add(domain)
                            BlockCategory.TRACKERS -> trackers.add(domain)
                            BlockCategory.ANALYTICS -> analytics.add(domain)
                            BlockCategory.MALICIOUS -> malicious.add(domain)
                            BlockCategory.PHISHING -> phishing.add(domain)
                        }
                    }
                }
            }
            return ParsedCategories(ads, trackers, analytics, malicious, phishing)
        }

        /**
         * Parses either a bare domain (`doubleclick.net`) or standard hosts format
         * (`0.0.0.0 doubleclick.net` / `127.0.0.1 ads.example.com`).
         */
        internal fun parseHostsLineDomain(rawLine: String): String? {
            val clean = rawLine.substringBefore('#').trim()
            if (clean.isEmpty()) return null
            val parts = clean.split(Regex("\\s+"))
            val candidate = when {
                parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::1") -> parts[1]
                parts.size == 1 -> parts[0]
                else -> return null
            }.lowercase(Locale.US).trimEnd('.')

            if (candidate == "localhost" || candidate.endsWith(".local")) return null
            if (!PrivateDnsValidator.isValidFqdn(candidate)) return null
            return candidate
        }
    }
}
