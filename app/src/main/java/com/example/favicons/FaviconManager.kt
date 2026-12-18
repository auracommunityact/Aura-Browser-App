package com.example.favicons

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class FaviconHttpResponse(
    val statusCode: Int,
    val contentType: String,
    val finalUrl: String,
    val body: ByteArray
)

/**
 * Abstraction for fetching website HTML heads and icon binaries with redirect support.
 */
interface FaviconHttpFetcher {
    suspend fun fetchBytes(url: String, maxBytes: Int = 512_000): FaviconHttpResponse?
}

/**
 * Production HTTP(S) favicon fetcher using [HttpURLConnection] with bounded reads,
 * safe HTTP->HTTPS redirect following (up to 5 hops), and strict timeouts.
 */
class HttpUrlConnectionFaviconFetcher(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : FaviconHttpFetcher {

    override suspend fun fetchBytes(url: String, maxBytes: Int): FaviconHttpResponse? =
        withContext(ioDispatcher) {
            var currentUrl = url
            var redirects = 0
            while (redirects <= MAX_REDIRECTS) {
                val connection = runCatching {
                    (URL(currentUrl).openConnection() as? HttpURLConnection)?.apply {
                        instanceFollowRedirects = false
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = READ_TIMEOUT_MS
                        requestMethod = "GET"
                        setRequestProperty(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) VEYRA/1.0 Mobile Safari/537.36"
                        )
                        setRequestProperty("Accept", "image/avif,image/webp,image/png,image/x-icon,image/*,*/*;q=0.8")
                    }
                }.getOrNull() ?: return@withContext null

                try {
                    val code = connection.responseCode
                    if (code in setOf(301, 302, 303, 307, 308)) {
                        val location = connection.getHeaderField("Location")
                        val nextUrl = FaviconDomainKey.resolveRelativeUrl(currentUrl, location)
                        if (nextUrl.isNullOrBlank()) return@withContext null
                        currentUrl = nextUrl
                        redirects++
                        continue
                    }

                    if (code !in 200..299) {
                        return@withContext null
                    }

                    val contentType = connection.contentType.orEmpty()
                    val body = connection.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) {
                                // For HTML head scans, return the bounded prefix cleanly
                                if (contentType.contains("text/html", ignoreCase = true)) {
                                    out.write(buffer, 0, read - (total - maxBytes))
                                    break
                                }
                                return@withContext null
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }

                    return@withContext FaviconHttpResponse(
                        statusCode = code,
                        contentType = contentType,
                        finalUrl = currentUrl,
                        body = body
                    )
                } catch (_: Exception) {
                    return@withContext null
                } finally {
                    runCatching { connection.disconnect() }
                }
            }
            null
        }

    companion object {
        private const val MAX_REDIRECTS = 5
        private const val CONNECT_TIMEOUT_MS = 4500
        private const val READ_TIMEOUT_MS = 4500
    }
}

/**
 * Coordinates website favicon resolution, deduplication, GeckoView manifest ingestion,
 * reliable fallback retrieval, and persistent local caching.
 *
 * Resolution order:
 * 1. In-memory & local persistent disk cache (instant, zero network).
 * 2. GeckoView-supplied icon URL (`onWebAppManifest`) or persisted preferred icon URL.
 * 3. Website HTML `<link rel="apple-touch-icon"|"icon">` + origin `/favicon.ico`.
 * 4. Reliable favicon fallback services (Google S2 -> DuckDuckGo ip3).
 * 5. Graceful `FaviconState.Unavailable` (UI renders a clean default globe icon) with negative TTL cache.
 */
class FaviconManager(
    private val diskCache: FaviconDiskCache,
    private val scope: CoroutineScope,
    private val fetcher: FaviconHttpFetcher = HttpUrlConnectionFaviconFetcher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(
        context: Context,
        scope: CoroutineScope,
        fetcher: FaviconHttpFetcher = HttpUrlConnectionFaviconFetcher()
    ) : this(
        diskCache = FaviconDiskCache(context.applicationContext),
        scope = scope,
        fetcher = fetcher
    )

    private val _states = MutableStateFlow<Map<String, FaviconState>>(emptyMap())
    val states: StateFlow<Map<String, FaviconState>> = _states.asStateFlow()

    private val inFlight = ConcurrentHashMap<String, Deferred<FaviconState>>()

    init {
        scope.launch(ioDispatcher) {
            hydrateFromDiskCache()
        }
    }

    internal fun hydrateFromDiskCache() {
        val now = clock()
        val cached = diskCache.loadAll()
        if (cached.isEmpty()) return
        val restored = HashMap<String, FaviconState>(cached.size)
        cached.forEach { (domain, entry) ->
            if (entry.isNegative) {
                if (now - entry.updatedAt < NEGATIVE_TTL_MS) {
                    restored[domain] = FaviconState.Unavailable
                }
            } else {
                val file = diskCache.resolveFile(entry)
                if (file != null) {
                    restored[domain] = FaviconState.Available(
                        domainKey = domain,
                        localFilePath = file.absolutePath,
                        sourceUrl = entry.sourceUrl,
                        source = entry.source,
                        updatedAt = entry.updatedAt
                    )
                }
            }
        }
        if (restored.isNotEmpty()) {
            _states.update { current -> restored + current }
        }
    }

    /**
     * Asynchronously ensures favicons are loaded/cached for a batch of URLs (such as Home
     * shortcuts and Recently Visited websites) without blocking the UI.
     */
    fun prefetchForUrls(
        urls: Collection<String>,
        preferredIconUrls: Map<String, String?> = emptyMap()
    ) {
        val seenDomains = HashSet<String>()
        urls.forEach { rawUrl ->
            val domain = FaviconDomainKey.normalize(rawUrl) ?: return@forEach
            if (!seenDomains.add(domain)) return@forEach
            val preferred = preferredIconUrls[rawUrl] ?: preferredIconUrls[domain]
            requestFavicon(siteUrl = rawUrl, preferredIconUrl = preferred, forceRefresh = false)
        }
    }

    /**
     * Ingests a favicon URL discovered directly by GeckoView (e.g., via `onWebAppManifest`).
     * Downloads, validates, caches locally, and notifies [onPersisted] so Room/DataStore can
     * refresh persisted site records.
     */
    fun registerGeckoViewIcon(
        pageUrl: String,
        iconUrl: String,
        onPersisted: (domainKey: String, resolvedIconUrl: String) -> Unit = { _, _ -> }
    ) {
        val domain = FaviconDomainKey.normalize(pageUrl) ?: return
        val resolvedIcon = FaviconDomainKey.resolveRelativeUrl(pageUrl, iconUrl) ?: return

        val existing = diskCache.get(domain)
        if (existing != null && !existing.isNegative && existing.sourceUrl == resolvedIcon && diskCache.resolveFile(existing) != null) {
            onPersisted(domain, resolvedIcon)
            return
        }

        scope.launch(ioDispatcher) {
            val saved = downloadAndCacheImage(
                domainKey = domain,
                candidateUrl = resolvedIcon,
                source = FaviconSource.GECKO_MANIFEST
            )
            if (saved != null) {
                onPersisted(domain, resolvedIcon)
            }
        }
    }

    /**
     * Resolves a favicon asynchronously for [siteUrl], deduplicating concurrent requests for the
     * same domain and serving cached icons immediately whenever fresh.
     */
    fun requestFavicon(
        siteUrl: String,
        preferredIconUrl: String? = null,
        forceRefresh: Boolean = false,
        onResolved: (domainKey: String, resolvedIconUrl: String?) -> Unit = { _, _ -> }
    ): Deferred<FaviconState>? {
        val domain = FaviconDomainKey.normalize(siteUrl) ?: return null
        val now = clock()

        if (!forceRefresh) {
            val existingState = _states.value[domain]
            if (existingState is FaviconState.Available && existingState.localFilePath != null &&
                (now - existingState.updatedAt) < POSITIVE_TTL_MS
            ) {
                onResolved(domain, existingState.sourceUrl)
                return null
            }
            val diskEntry = diskCache.get(domain)
            if (diskEntry != null) {
                if (!diskEntry.isNegative) {
                    val file = diskCache.resolveFile(diskEntry)
                    if (file != null && (now - diskEntry.updatedAt) < POSITIVE_TTL_MS) {
                        val available = FaviconState.Available(
                            domainKey = domain,
                            localFilePath = file.absolutePath,
                            sourceUrl = diskEntry.sourceUrl,
                            source = diskEntry.source,
                            updatedAt = diskEntry.updatedAt
                        )
                        _states.update { it + (domain to available) }
                        onResolved(domain, diskEntry.sourceUrl)
                        return null
                    }
                } else if ((now - diskEntry.updatedAt) < NEGATIVE_TTL_MS) {
                    _states.update { it + (domain to FaviconState.Unavailable) }
                    return null
                }
            }
        }

        // Deduplicate concurrent fetches for the exact same domain
        inFlight[domain]?.let { existingJob ->
            if (existingJob.isActive) return existingJob
        }

        if (_states.value[domain] !is FaviconState.Available) {
            _states.update { it + (domain to FaviconState.Loading) }
        }

        val deferred = scope.async(ioDispatcher) {
            try {
                resolveAndCacheInternal(
                    domainKey = domain,
                    siteUrl = siteUrl,
                    preferredIconUrl = preferredIconUrl
                ).also { result ->
                    val resolvedUrl = (result as? FaviconState.Available)?.sourceUrl
                    onResolved(domain, resolvedUrl)
                }
            } finally {
                inFlight.remove(domain)
            }
        }

        inFlight[domain] = deferred
        return deferred
    }

    fun getCachedSourceUrl(siteUrl: String): String? {
        val domain = FaviconDomainKey.normalize(siteUrl) ?: return null
        val live = _states.value[domain] as? FaviconState.Available
        if (live?.sourceUrl != null) return live.sourceUrl
        return diskCache.get(domain)?.takeIf { !it.isNegative }?.sourceUrl
    }

    fun clearCache() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        scope.launch(ioDispatcher) {
            diskCache.clearAll()
            _states.value = emptyMap()
        }
    }

    private suspend fun resolveAndCacheInternal(
        domainKey: String,
        siteUrl: String,
        preferredIconUrl: String?
    ): FaviconState {
        // 1. Try GeckoView-supplied or persisted preferred icon URL first
        if (!preferredIconUrl.isNullOrBlank()) {
            val resolvedPreferred = FaviconDomainKey.resolveRelativeUrl(siteUrl, preferredIconUrl)
            if (resolvedPreferred != null) {
                downloadAndCacheImage(domainKey, resolvedPreferred, FaviconSource.GECKO_MANIFEST)?.let {
                    return it
                }
            }
        }

        val origin = FaviconDomainKey.buildOrigin(siteUrl)
        if (origin != null) {
            // 2. Try website HTML <link rel="icon"> then <link rel="apple-touch-icon"> tags (bounded 64KB head scan)
            var foundHtmlIcon = false
            val originHtml = fetcher.fetchBytes(origin, maxBytes = HTML_HEAD_MAX_BYTES)
            if (originHtml != null && originHtml.contentType.contains("text/html", ignoreCase = true)) {
                val headText = runCatching { String(originHtml.body, Charsets.UTF_8) }.getOrEmpty()
                val htmlCandidates = FaviconDomainKey.extractFaviconCandidatesFromHtml(
                    htmlHead = headText,
                    baseUrl = originHtml.finalUrl
                )
                for (candidate in htmlCandidates.take(3)) {
                    foundHtmlIcon = true
                    downloadAndCacheImage(domainKey, candidate, FaviconSource.SITE_HTML)?.let {
                        return it
                    }
                }
            }

            if (!foundHtmlIcon && !siteUrl.trimEnd('/').equals(origin.trimEnd('/'), ignoreCase = true)) {
                val pageHtml = fetcher.fetchBytes(siteUrl, maxBytes = HTML_HEAD_MAX_BYTES)
                if (pageHtml != null && pageHtml.contentType.contains("text/html", ignoreCase = true)) {
                    val pageHeadText = runCatching { String(pageHtml.body, Charsets.UTF_8) }.getOrEmpty()
                    val pageCandidates = FaviconDomainKey.extractFaviconCandidatesFromHtml(
                        htmlHead = pageHeadText,
                        baseUrl = pageHtml.finalUrl
                    )
                    for (candidate in pageCandidates.take(3)) {
                        downloadAndCacheImage(domainKey, candidate, FaviconSource.SITE_HTML)?.let {
                            return it
                        }
                    }
                }
            }

            // 3. Try direct origin /favicon.ico
            val rootIco = "$origin/favicon.ico"
            downloadAndCacheImage(domainKey, rootIco, FaviconSource.SITE_ROOT_ICO)?.let {
                return it
            }
        }

        // 4. Try reliable favicon fallback services (handles bot-protected / CDN-only sites)
        for (fallbackUrl in FaviconDomainKey.buildFallbackServiceUrls(siteUrl)) {
            downloadAndCacheImage(domainKey, fallbackUrl, FaviconSource.FALLBACK_SERVICE)?.let {
                return it
            }
        }

        // 5. All sources failed or offline -> persist negative cache with TTL so UI shows default globe
        diskCache.saveNegative(domainKey, now = clock())
        _states.update { current ->
            if (current[domainKey] is FaviconState.Available) {
                current
            } else {
                current + (domainKey to FaviconState.Unavailable)
            }
        }
        return _states.value[domainKey] ?: FaviconState.Unavailable
    }

    private suspend fun downloadAndCacheImage(
        domainKey: String,
        candidateUrl: String,
        source: FaviconSource
    ): FaviconState.Available? {
        val response = fetcher.fetchBytes(candidateUrl, maxBytes = MAX_IMAGE_BYTES) ?: return null
        if (response.contentType.contains("text/html", ignoreCase = true)) return null
        if (response.contentType.contains("svg", ignoreCase = true)) return null

        val saved = diskCache.saveImageBytes(
            domainKey = domainKey,
            bytes = response.body,
            sourceUrl = response.finalUrl,
            source = source,
            now = clock()
        ) ?: return null

        val file = diskCache.resolveFile(saved)
        val available = FaviconState.Available(
            domainKey = domainKey,
            localFilePath = file?.absolutePath,
            sourceUrl = saved.sourceUrl,
            source = saved.source,
            updatedAt = saved.updatedAt
        )
        _states.update { it + (domainKey to available) }
        return available
    }

    private fun Result<String>.getOrEmpty(): String = getOrDefault("")

    companion object {
        private const val HTML_HEAD_MAX_BYTES = 65_536
        private const val MAX_IMAGE_BYTES = 1_500_000
        internal const val POSITIVE_TTL_MS = 14L * 24L * 60L * 60L * 1000L // 14 days
        internal const val NEGATIVE_TTL_MS = 30L * 60L * 1000L // 30 minutes
    }
}
