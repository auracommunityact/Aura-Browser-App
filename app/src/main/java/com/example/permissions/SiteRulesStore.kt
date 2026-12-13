package com.example.permissions

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URI

/**
 * All 11 Chrome-style Site Settings permission categories supported by VEYRA's
 * Quick Site Control Sheet and Full Site Settings Manager.
 */
enum class SitePermissionCategory(
    val displayName: String,
    val subtitle: String,
    val defaultState: PermissionState,
    val supportsAskState: Boolean,
    val requiresReloadOnChange: Boolean,
    val requiresSecureOrigin: Boolean,
    val mappedWebsitePermission: WebsitePermissionType?
) {
    COOKIES(
        displayName = "Cookies",
        subtitle = "Allow sites to save and read cookie data",
        defaultState = PermissionState.ALLOW,
        supportsAskState = false,
        requiresReloadOnChange = true,
        requiresSecureOrigin = false,
        mappedWebsitePermission = null
    ),
    LOCATION(
        displayName = "Location",
        subtitle = "Ask before allowing sites to know your location",
        defaultState = PermissionState.ASK,
        supportsAskState = true,
        requiresReloadOnChange = false,
        requiresSecureOrigin = true,
        mappedWebsitePermission = WebsitePermissionType.LOCATION
    ),
    CAMERA(
        displayName = "Camera",
        subtitle = "Ask before allowing sites to use your camera",
        defaultState = PermissionState.ASK,
        supportsAskState = true,
        requiresReloadOnChange = false,
        requiresSecureOrigin = true,
        mappedWebsitePermission = WebsitePermissionType.CAMERA
    ),
    MICROPHONE(
        displayName = "Microphone",
        subtitle = "Ask before allowing sites to use your microphone",
        defaultState = PermissionState.ASK,
        supportsAskState = true,
        requiresReloadOnChange = false,
        requiresSecureOrigin = true,
        mappedWebsitePermission = WebsitePermissionType.MICROPHONE
    ),
    NOTIFICATIONS(
        displayName = "Notifications",
        subtitle = "Ask before allowing sites to send alerts",
        defaultState = PermissionState.ASK,
        supportsAskState = true,
        requiresReloadOnChange = false,
        requiresSecureOrigin = true,
        mappedWebsitePermission = WebsitePermissionType.NOTIFICATIONS
    ),
    JAVASCRIPT(
        displayName = "JavaScript",
        subtitle = "Allow sites to run JavaScript (recommended)",
        defaultState = PermissionState.ALLOW,
        supportsAskState = false,
        requiresReloadOnChange = true,
        requiresSecureOrigin = false,
        mappedWebsitePermission = WebsitePermissionType.JAVASCRIPT
    ),
    POPUPS(
        displayName = "Pop-ups & redirects",
        subtitle = "Block sites from showing unsolicited pop-ups",
        defaultState = PermissionState.BLOCK,
        supportsAskState = false,
        requiresReloadOnChange = false,
        requiresSecureOrigin = false,
        mappedWebsitePermission = WebsitePermissionType.POPUPS
    ),
    INTRUSIVE_ADS(
        displayName = "Intrusive ads",
        subtitle = "Block ads on sites that show intrusive or misleading ads",
        defaultState = PermissionState.BLOCK,
        supportsAskState = false,
        requiresReloadOnChange = true,
        requiresSecureOrigin = false,
        mappedWebsitePermission = null
    ),
    AUTO_DOWNLOADS(
        displayName = "Automatic downloads",
        subtitle = "Ask when a site tries to download files automatically",
        defaultState = PermissionState.ASK,
        supportsAskState = true,
        requiresReloadOnChange = false,
        requiresSecureOrigin = false,
        mappedWebsitePermission = WebsitePermissionType.AUTO_DOWNLOADS
    ),
    SOUND(
        displayName = "Sound",
        subtitle = "Allow sites to play sound (toggle off to mute a site)",
        defaultState = PermissionState.ALLOW,
        supportsAskState = false,
        requiresReloadOnChange = false,
        requiresSecureOrigin = false,
        mappedWebsitePermission = null
    ),
    SITE_DATA(
        displayName = "On-device site data",
        subtitle = "Allow sites to save data locally on your device",
        defaultState = PermissionState.ALLOW,
        supportsAskState = false,
        requiresReloadOnChange = true,
        requiresSecureOrigin = false,
        mappedWebsitePermission = null
    );

    companion object {
        val quickSheetCategories: List<SitePermissionCategory> = listOf(
            CAMERA,
            MICROPHONE,
            LOCATION,
            NOTIFICATIONS,
            POPUPS,
            JAVASCRIPT,
            SOUND
        )

        fun fromRaw(raw: String?): SitePermissionCategory? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }

        fun fromWebsitePermissionType(type: WebsitePermissionType): SitePermissionCategory? =
            entries.firstOrNull { it.mappedWebsitePermission == type }
    }
}

/**
 * Flat per-domain rule record stored in O(1) map `siteRules[hostname]`.
 * Any nullable property set to `null` inherits the global default cleanly.
 */
data class SiteRule(
    val hostname: String,
    val camera: PermissionState? = null,
    val microphone: PermissionState? = null,
    val location: PermissionState? = null,
    val notifications: PermissionState? = null,
    val popups: PermissionState? = null,
    val javascript: PermissionState? = null,
    val cookies: PermissionState? = null,
    val intrusiveAds: PermissionState? = null,
    val autoDownloads: PermissionState? = null,
    val siteData: PermissionState? = null,
    val muted: Boolean? = null,
    val desktopMode: Boolean? = null,
    val zoomPercent: Int? = null,
    val pinchZoomLocked: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun getCategoryState(category: SitePermissionCategory): PermissionState? = when (category) {
        SitePermissionCategory.COOKIES -> cookies
        SitePermissionCategory.LOCATION -> location
        SitePermissionCategory.CAMERA -> camera
        SitePermissionCategory.MICROPHONE -> microphone
        SitePermissionCategory.NOTIFICATIONS -> notifications
        SitePermissionCategory.JAVASCRIPT -> javascript
        SitePermissionCategory.POPUPS -> popups
        SitePermissionCategory.INTRUSIVE_ADS -> intrusiveAds
        SitePermissionCategory.AUTO_DOWNLOADS -> autoDownloads
        SitePermissionCategory.SOUND -> when (muted) {
            true -> PermissionState.BLOCK
            false -> PermissionState.ALLOW
            null -> null
        }
        SitePermissionCategory.SITE_DATA -> siteData
    }

    fun withCategoryState(
        category: SitePermissionCategory,
        state: PermissionState?,
        now: Long = System.currentTimeMillis()
    ): SiteRule = when (category) {
        SitePermissionCategory.COOKIES -> copy(cookies = state, updatedAt = now)
        SitePermissionCategory.LOCATION -> copy(location = state, updatedAt = now)
        SitePermissionCategory.CAMERA -> copy(camera = state, updatedAt = now)
        SitePermissionCategory.MICROPHONE -> copy(microphone = state, updatedAt = now)
        SitePermissionCategory.NOTIFICATIONS -> copy(notifications = state, updatedAt = now)
        SitePermissionCategory.JAVASCRIPT -> copy(javascript = state, updatedAt = now)
        SitePermissionCategory.POPUPS -> copy(popups = state, updatedAt = now)
        SitePermissionCategory.INTRUSIVE_ADS -> copy(intrusiveAds = state, updatedAt = now)
        SitePermissionCategory.AUTO_DOWNLOADS -> copy(autoDownloads = state, updatedAt = now)
        SitePermissionCategory.SOUND -> copy(
            muted = when (state) {
                PermissionState.BLOCK -> true
                PermissionState.ALLOW -> false
                else -> null
            },
            updatedAt = now
        )
        SitePermissionCategory.SITE_DATA -> copy(siteData = state, updatedAt = now)
    }

    fun overrideCount(): Int {
        var count = 0
        if (camera != null) count++
        if (microphone != null) count++
        if (location != null) count++
        if (notifications != null) count++
        if (popups != null) count++
        if (javascript != null) count++
        if (cookies != null) count++
        if (intrusiveAds != null) count++
        if (autoDownloads != null) count++
        if (siteData != null) count++
        if (muted != null) count++
        if (desktopMode != null) count++
        if (zoomPercent != null && zoomPercent != 100) count++
        if (pinchZoomLocked) count++
        return count
    }

    fun isEmpty(): Boolean = overrideCount() == 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("hostname", hostname)
        camera?.let { put("camera", it.name) }
        microphone?.let { put("mic", it.name) }
        location?.let { put("location", it.name) }
        notifications?.let { put("notifications", it.name) }
        popups?.let { put("popups", it.name) }
        javascript?.let { put("js", it.name) }
        cookies?.let { put("cookies", it.name) }
        intrusiveAds?.let { put("ads", it.name) }
        autoDownloads?.let { put("autoDownloads", it.name) }
        siteData?.let { put("siteData", it.name) }
        muted?.let { put("muted", it) }
        desktopMode?.let { put("desktopMode", it) }
        zoomPercent?.let { put("zoom", it) }
        if (pinchZoomLocked) put("pinchLock", true)
        put("updatedAt", updatedAt)
    }

    companion object {
        const val MIN_ZOOM = 50
        const val MAX_ZOOM = 200
        const val DEFAULT_ZOOM = 100
        const val ZOOM_STEP = 10

        fun fromJson(host: String, obj: JSONObject): SiteRule {
            fun optState(key: String): PermissionState? =
                obj.optString(key, "").takeIf { it.isNotBlank() }?.let { PermissionState.fromRaw(it) }

            return SiteRule(
                hostname = host,
                camera = optState("camera"),
                microphone = optState("mic"),
                location = optState("location"),
                notifications = optState("notifications"),
                popups = optState("popups"),
                javascript = optState("js"),
                cookies = optState("cookies"),
                intrusiveAds = optState("ads"),
                autoDownloads = optState("autoDownloads"),
                siteData = optState("siteData"),
                muted = if (obj.has("muted")) obj.optBoolean("muted") else null,
                desktopMode = if (obj.has("desktopMode")) obj.optBoolean("desktopMode") else null,
                zoomPercent = if (obj.has("zoom")) obj.optInt("zoom", DEFAULT_ZOOM).coerceIn(MIN_ZOOM, MAX_ZOOM) else null,
                pinchZoomLocked = obj.optBoolean("pinchLock", false),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }
    }
}

data class SiteControllerState(
    val siteRules: Map<String, SiteRule> = emptyMap(),
    val globalDefaults: Map<SitePermissionCategory, PermissionState> = SitePermissionCategory.entries.associateWith { it.defaultState },
    val incognitoRules: Map<String, SiteRule> = emptyMap()
) {
    fun ruleFor(hostname: String, isIncognito: Boolean): SiteRule? {
        return if (isIncognito) {
            incognitoRules[hostname] ?: siteRules[hostname]
        } else {
            siteRules[hostname]
        }
    }

    fun effectiveState(
        hostname: String,
        category: SitePermissionCategory,
        isIncognito: Boolean
    ): PermissionState {
        val rule = ruleFor(hostname, isIncognito)
        return rule?.getCategoryState(category)
            ?: globalDefaults[category]
            ?: category.defaultState
    }

    fun globalDefaultFor(category: SitePermissionCategory): PermissionState {
        return globalDefaults[category] ?: category.defaultState
    }

    fun exceptionsFor(category: SitePermissionCategory, targetState: PermissionState): List<String> {
        return siteRules.values
            .filter { it.getCategoryState(category) == targetState }
            .sortedBy { it.hostname }
            .map { it.hostname }
    }
}

/**
 * O(1) Domain-Keyed Site Controller Store.
 *
 * - Provides instant, zero-delay optimistic updates to [state] on the calling thread.
 * - Debounces and persists asynchronously off the main thread without blocking scrolling or toggles.
 * - Strictly isolates Incognito site overrides in memory only (never written to disk).
 */
class SiteRulesStore(
    context: Context?,
    private val scope: CoroutineScope,
    private val debouncePersistMs: Long = 120L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val prefs: SharedPreferences? = context?.applicationContext?.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<SiteControllerState> = _state.asStateFlow()

    private var persistJob: Job? = null

    /** O(1) lookup by normalized hostname. */
    fun getRule(rawUrlOrHost: String?, isIncognito: Boolean = false): SiteRule? {
        val host = normalizeHostname(rawUrlOrHost) ?: return null
        return _state.value.ruleFor(host, isIncognito)
    }

    /** O(1) effective permission state lookup (site override -> global default -> category default). */
    fun resolveEffectiveState(
        rawUrlOrHost: String?,
        category: SitePermissionCategory,
        isIncognito: Boolean = false
    ): PermissionState {
        val host = normalizeHostname(rawUrlOrHost)
            ?: return _state.value.globalDefaultFor(category)
        return _state.value.effectiveState(host, category, isIncognito)
    }

    /** O(1) per-site Desktop / PC Mode lookup with fallback to global default. */
    fun resolveDesktopMode(
        rawUrlOrHost: String?,
        globalDefault: Boolean,
        isIncognito: Boolean = false
    ): Boolean {
        val host = normalizeHostname(rawUrlOrHost) ?: return globalDefault
        return _state.value.ruleFor(host, isIncognito)?.desktopMode ?: globalDefault
    }

    /** O(1) per-site Page Zoom lookup with fallback to global default. */
    fun resolveZoomPercent(
        rawUrlOrHost: String?,
        globalZoomPercent: Int,
        isIncognito: Boolean = false
    ): Int {
        val host = normalizeHostname(rawUrlOrHost) ?: return globalZoomPercent.coerceIn(SiteRule.MIN_ZOOM, SiteRule.MAX_ZOOM)
        return (_state.value.ruleFor(host, isIncognito)?.zoomPercent ?: globalZoomPercent)
            .coerceIn(SiteRule.MIN_ZOOM, SiteRule.MAX_ZOOM)
    }

    /** O(1) per-site Sound / Mute lookup. */
    fun isSiteMuted(rawUrlOrHost: String?, isIncognito: Boolean = false): Boolean {
        return resolveEffectiveState(rawUrlOrHost, SitePermissionCategory.SOUND, isIncognito) == PermissionState.BLOCK
    }

    fun setCategoryRule(
        rawUrlOrHost: String?,
        category: SitePermissionCategory,
        state: PermissionState?,
        isIncognito: Boolean = false
    ) {
        val host = normalizeHostname(rawUrlOrHost) ?: return
        val globalDefault = _state.value.globalDefaultFor(category)
        val normalizedState = if (!isIncognito && state == globalDefault) null else state
        mutateRule(host, isIncognito) { current ->
            current.withCategoryState(category, normalizedState, clock())
        }
    }

    fun setSiteDesktopMode(
        rawUrlOrHost: String?,
        desktopMode: Boolean?,
        isIncognito: Boolean = false
    ) {
        val host = normalizeHostname(rawUrlOrHost) ?: return
        mutateRule(host, isIncognito) { current ->
            current.copy(desktopMode = desktopMode, updatedAt = clock())
        }
    }

    fun setSiteZoomPercent(
        rawUrlOrHost: String?,
        zoomPercent: Int?,
        isIncognito: Boolean = false
    ) {
        val host = normalizeHostname(rawUrlOrHost) ?: return
        val clamped = zoomPercent?.coerceIn(SiteRule.MIN_ZOOM, SiteRule.MAX_ZOOM)
        mutateRule(host, isIncognito) { current ->
            current.copy(zoomPercent = clamped?.takeIf { it != SiteRule.DEFAULT_ZOOM }, updatedAt = clock())
        }
    }

    fun setSitePinchZoomLocked(
        rawUrlOrHost: String?,
        locked: Boolean,
        isIncognito: Boolean = false
    ) {
        val host = normalizeHostname(rawUrlOrHost) ?: return
        mutateRule(host, isIncognito) { current ->
            current.copy(pinchZoomLocked = locked, updatedAt = clock())
        }
    }

    fun setSiteMuted(
        rawUrlOrHost: String?,
        muted: Boolean?,
        isIncognito: Boolean = false
    ) {
        val state = when (muted) {
            true -> PermissionState.BLOCK
            false -> PermissionState.ALLOW
            null -> null
        }
        setCategoryRule(rawUrlOrHost, SitePermissionCategory.SOUND, state, isIncognito)
    }

    fun setGlobalDefault(category: SitePermissionCategory, state: PermissionState) {
        val effective = if (!category.supportsAskState && state == PermissionState.ASK) {
            category.defaultState
        } else {
            state
        }
        _state.update { current ->
            val updatedGlobals = current.globalDefaults.toMutableMap()
            updatedGlobals[category] = effective
            current.copy(globalDefaults = updatedGlobals)
        }
        scheduleAsyncPersist()
    }

    fun addSiteException(
        category: SitePermissionCategory,
        rawDomain: String,
        state: PermissionState
    ): String? {
        val host = normalizeHostname(rawDomain) ?: return null
        val target = if (state == PermissionState.ASK) PermissionState.ALLOW else state
        mutateRule(host, isIncognito = false) { current ->
            current.withCategoryState(category, target, clock())
        }
        return host
    }

    fun removeSiteException(category: SitePermissionCategory, rawDomain: String) {
        val host = normalizeHostname(rawDomain) ?: return
        mutateRule(host, isIncognito = false) { current ->
            current.withCategoryState(category, null, clock())
        }
    }

    fun resetSite(rawUrlOrHost: String?, isIncognito: Boolean = false) {
        val host = normalizeHostname(rawUrlOrHost) ?: return
        _state.update { current ->
            if (isIncognito) {
                val updated = current.incognitoRules.toMutableMap()
                updated.remove(host)
                current.copy(incognitoRules = updated)
            } else {
                val updated = current.siteRules.toMutableMap()
                updated.remove(host)
                current.copy(siteRules = updated)
            }
        }
        if (!isIncognito) scheduleAsyncPersist()
    }

    fun resetAllSites() {
        _state.update { current ->
            current.copy(
                siteRules = emptyMap(),
                globalDefaults = SitePermissionCategory.entries.associateWith { it.defaultState }
            )
        }
        scheduleAsyncPersist()
    }

    fun clearIncognitoRules() {
        _state.update { it.copy(incognitoRules = emptyMap()) }
    }

    /**
     * Imports an existing persistent [WebsitePermissionType] override into the O(1) dictionary
     * without overwriting newer overrides.
     */
    fun syncFromWebsitePermission(
        rawOrigin: String?,
        type: WebsitePermissionType,
        state: PermissionState,
        isIncognito: Boolean = false
    ) {
        val category = SitePermissionCategory.fromWebsitePermissionType(type) ?: return
        setCategoryRule(rawOrigin, category, state, isIncognito)
    }

    private fun mutateRule(
        host: String,
        isIncognito: Boolean,
        transform: (SiteRule) -> SiteRule
    ) {
        _state.update { current ->
            if (isIncognito) {
                val base = current.incognitoRules[host] ?: current.siteRules[host] ?: SiteRule(hostname = host)
                val next = transform(base)
                val map = current.incognitoRules.toMutableMap()
                if (next.isEmpty()) map.remove(host) else map[host] = next
                current.copy(incognitoRules = map)
            } else {
                val base = current.siteRules[host] ?: SiteRule(hostname = host)
                val next = transform(base)
                val map = current.siteRules.toMutableMap()
                if (next.isEmpty()) map.remove(host) else map[host] = next
                current.copy(siteRules = map)
            }
        }
        if (!isIncognito) scheduleAsyncPersist()
    }

    private fun scheduleAsyncPersist() {
        val sp = prefs ?: return
        persistJob?.cancel()
        persistJob = scope.launch(Dispatchers.IO) {
            if (debouncePersistMs > 0L) {
                delay(debouncePersistMs)
            }
            val snapshot = _state.value
            val root = JSONObject()
            val rulesJson = JSONObject()
            snapshot.siteRules.forEach { (host, rule) ->
                if (!rule.isEmpty()) {
                    rulesJson.put(host, rule.toJson())
                }
            }
            val globalsJson = JSONObject()
            snapshot.globalDefaults.forEach { (cat, state) ->
                globalsJson.put(cat.name, state.name)
            }
            root.put(KEY_RULES, rulesJson)
            root.put(KEY_GLOBALS, globalsJson)
            sp.edit().putString(KEY_PAYLOAD, root.toString()).apply()
        }
    }

    private fun loadInitialState(): SiteControllerState {
        val raw = prefs?.getString(KEY_PAYLOAD, null).orEmpty()
        if (raw.isBlank()) return SiteControllerState()
        return runCatching {
            val root = JSONObject(raw)
            val rulesObj = root.optJSONObject(KEY_RULES)
            val loadedRules = LinkedHashMap<String, SiteRule>()
            if (rulesObj != null) {
                val keys = rulesObj.keys()
                while (keys.hasNext()) {
                    val host = keys.next()
                    val entryObj = rulesObj.optJSONObject(host) ?: continue
                    val rule = SiteRule.fromJson(host, entryObj)
                    if (!rule.isEmpty()) {
                        loadedRules[host] = rule
                    }
                }
            }
            val globalsObj = root.optJSONObject(KEY_GLOBALS)
            val loadedGlobals = SitePermissionCategory.entries.associateWith { it.defaultState }.toMutableMap()
            if (globalsObj != null) {
                SitePermissionCategory.entries.forEach { cat ->
                    val rawState = globalsObj.optString(cat.name, "")
                    if (rawState.isNotBlank()) {
                        val parsed = PermissionState.fromRaw(rawState)
                        if (cat.supportsAskState || parsed != PermissionState.ASK) {
                            loadedGlobals[cat] = parsed
                        }
                    }
                }
            }
            SiteControllerState(
                siteRules = loadedRules,
                globalDefaults = loadedGlobals
            )
        }.getOrDefault(SiteControllerState())
    }

    companion object {
        private const val PREFS_NAME = "veyra_site_controller_v1"
        private const val KEY_PAYLOAD = "site_controller_json"
        private const val KEY_RULES = "siteRules"
        private const val KEY_GLOBALS = "globalDefaults"

        /**
         * Normalizes any URL or domain string into a clean lowercase hostname key
         * for O(1) dictionary lookups (e.g. `https://www.GitHub.com/repo` -> `github.com`).
         */
        fun normalizeHostname(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank()) return null
            if (trimmed.startsWith("about:", ignoreCase = true) ||
                trimmed.startsWith("javascript:", ignoreCase = true) ||
                trimmed.startsWith("data:", ignoreCase = true)
            ) {
                return null
            }
            val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            val host = runCatching { URI(candidate).host }.getOrNull()
                ?.trim()
                ?.lowercase()
                ?.removePrefix("www.")
                ?.takeIf { it.isNotBlank() && !it.any { c -> c.isWhitespace() } }
            return host ?: trimmed
                .substringAfter("://", trimmed)
                .substringBefore("/")
                .substringBefore("?")
                .substringBefore("#")
                .substringBefore(":")
                .trim()
                .lowercase()
                .removePrefix("www.")
                .takeIf { it.isNotBlank() && it.contains('.') && !it.any { c -> c.isWhitespace() } }
        }
    }
}
