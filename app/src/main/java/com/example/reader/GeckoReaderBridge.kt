package com.example.reader

import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Native bridge for VEYRA's built-in GeckoView WebExtension (`veyra-reader@veyra.aurastudio`).
 *
 * Extracts clean article content directly from the active webpage's live DOM (preserving
 * JavaScript-rendered SPA content and authenticated page sessions) and falls back cleanly
 * to [ArticleHtmlExtractor] when the WebExtension port is unavailable.
 */
object GeckoReaderBridge {

    private const val TAG = "GeckoReaderBridge"
    private const val EXTENSION_LOCATION = "resource://android/assets/extensions/veyra_reader/"
    private const val EXTENSION_ID = "veyra-reader@veyra.aurastudio"
    private const val NATIVE_APP_NAME = "veyraReader"
    private const val LIVE_DOM_TIMEOUT_MS = 2_400L
    private const val LIVE_SELECTION_TIMEOUT_MS = 900L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val extensionInstalled = AtomicBoolean(false)
    private val extensionInstalling = AtomicBoolean(false)
    private val activePortRef = AtomicReference<WebExtension.Port?>(null)
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<ExtractedArticle?>>()
    private val pendingSelectionRequests = ConcurrentHashMap<String, CompletableDeferred<String?>>()

    fun ensureInstalled(runtime: GeckoRuntime?) {
        if (runtime == null) return
        if (extensionInstalled.get() || !extensionInstalling.compareAndSet(false, true)) return

        runOnMainThread {
            try {
                runtime.webExtensionController
                    .ensureBuiltIn(EXTENSION_LOCATION, EXTENSION_ID)
                    .accept(
                        { extension ->
                            extensionInstalling.set(false)
                            if (extension != null) {
                                extensionInstalled.set(true)
                                bindExtensionMessaging(extension)
                            }
                        },
                        { error ->
                            extensionInstalling.set(false)
                            Log.w(TAG, "Built-in reader extension unavailable: ${error?.javaClass?.simpleName}")
                        }
                    )
            } catch (t: Throwable) {
                extensionInstalling.set(false)
                Log.w(TAG, "Failed installing built-in reader extension: ${t.javaClass.simpleName}")
            }
        }
    }

    /**
     * Attempts live DOM extraction from the active GeckoView tab first, then seamlessly falls
     * back to [ArticleHtmlExtractor.fetchAndExtract] if the extension port is not connected.
     */
    suspend fun extractArticleForPage(
        runtime: GeckoRuntime?,
        pageUrl: String,
        fallbackTitle: String
    ): ExtractedArticle? {
        ensureInstalled(runtime)

        val liveResult = extractFromLiveDom(pageUrl = pageUrl, fallbackTitle = fallbackTitle)
        if (liveResult != null && liveResult.blocks.isNotEmpty()) {
            return liveResult
        }

        return ArticleHtmlExtractor.fetchAndExtract(
            pageUrl = pageUrl,
            fallbackTitle = fallbackTitle
        )
    }

    /**
     * Queries the active tab's live DOM selection (`window.getSelection()`) via the built-in
     * WebExtension without uploading or logging any webpage text externally.
     */
    suspend fun extractSelectedText(
        runtime: GeckoRuntime?,
        pageUrl: String
    ): String? {
        ensureInstalled(runtime)
        val port = activePortRef.get() ?: return null
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String?>()
        pendingSelectionRequests[requestId] = deferred

        val payload = JSONObject().apply {
            put("type", "extract_selection")
            put("requestId", requestId)
            put("targetUrl", pageUrl)
        }

        val posted = runCatching {
            runOnMainThread {
                runCatching { port.postMessage(payload) }
                    .onFailure { deferred.complete(null) }
            }
            true
        }.getOrDefault(false)

        if (!posted) {
            pendingSelectionRequests.remove(requestId)
            return null
        }

        val selected = withTimeoutOrNull(LIVE_SELECTION_TIMEOUT_MS) { deferred.await() }
        pendingSelectionRequests.remove(requestId)
        return selected?.trim()?.takeIf { it.isNotEmpty() }
    }

    private suspend fun extractFromLiveDom(
        pageUrl: String,
        fallbackTitle: String
    ): ExtractedArticle? {
        val port = activePortRef.get() ?: return null
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<ExtractedArticle?>()
        pendingRequests[requestId] = deferred

        val payload = JSONObject().apply {
            put("type", "extract_article")
            put("requestId", requestId)
            put("targetUrl", pageUrl)
        }

        val posted = runCatching {
            runOnMainThread {
                runCatching { port.postMessage(payload) }
                    .onFailure { deferred.complete(null) }
            }
            true
        }.getOrDefault(false)

        if (!posted) {
            pendingRequests.remove(requestId)
            return null
        }

        val extracted = withTimeoutOrNull(LIVE_DOM_TIMEOUT_MS) { deferred.await() }
        pendingRequests.remove(requestId)
        return extracted?.let { article ->
            if (article.title.isBlank() && fallbackTitle.isNotBlank()) {
                article.copy(title = fallbackTitle)
            } else {
                article
            }
        }
    }

    private fun bindExtensionMessaging(extension: WebExtension) {
        val delegate = object : WebExtension.MessageDelegate {
            override fun onConnect(port: WebExtension.Port) {
                activePortRef.set(port)
                port.setDelegate(object : WebExtension.PortDelegate {
                    override fun onPortMessage(message: Any, port: WebExtension.Port) {
                        handlePortMessage(message)
                    }

                    override fun onDisconnect(port: WebExtension.Port) {
                        activePortRef.compareAndSet(port, null)
                        failAllPending()
                    }
                })
            }
        }
        try {
            extension.setMessageDelegate(delegate, NATIVE_APP_NAME)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed binding reader MessageDelegate: ${t.javaClass.simpleName}")
        }
    }

    private fun handlePortMessage(rawMessage: Any) {
        val json = rawMessage as? JSONObject ?: return
        val requestId = json.optString("requestId")
        when (json.optString("type")) {
            "article_extracted" -> {
                val deferred = pendingRequests.remove(requestId) ?: return
                deferred.complete(parseArticleJson(json))
            }
            "selection_extracted" -> {
                val deferred = pendingSelectionRequests.remove(requestId) ?: return
                val text = if (json.optBoolean("ok", false)) {
                    json.optString("selectedText").trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                deferred.complete(text)
            }
        }
    }

    internal fun parseArticleJson(json: JSONObject): ExtractedArticle? {
        if (!json.optBoolean("ok", false)) return null
        val url = json.optString("url").trim()
        val title = json.optString("title").trim()
        val siteName = json.optString("siteName").trim().ifBlank {
            ArticleHtmlExtractor.extractHost(url)
        }
        val byline = json.optString("byline").trim().takeIf { it.isNotEmpty() }
        val publishedDate = json.optString("publishedDate").trim().takeIf { it.isNotEmpty() }
        val leadImageUrl = json.optString("leadImageUrl").trim()
            .takeIf { it.isNotEmpty() }
            ?.let { ArticleHtmlExtractor.resolveSafeHttpUrl(it, url.ifBlank { "https://example.com" }) }

        val blocksArray = json.optJSONArray("blocks") ?: JSONArray()
        val blocks = mutableListOf<ArticleBlock>()
        for (i in 0 until blocksArray.length()) {
            val item = blocksArray.optJSONObject(i) ?: continue
            when (item.optString("type")) {
                "heading" -> {
                    val text = item.optString("text").trim()
                    val level = item.optInt("level", 2).coerceIn(1, 4)
                    if (text.isNotEmpty()) blocks.add(ArticleBlock.Heading(level, text))
                }
                "paragraph" -> {
                    val text = item.optString("text").trim()
                    if (text.isNotEmpty()) blocks.add(ArticleBlock.Paragraph(text))
                }
                "quote" -> {
                    val text = item.optString("text").trim()
                    if (text.isNotEmpty()) blocks.add(ArticleBlock.Quote(text))
                }
                "code" -> {
                    val text = item.optString("text").trim()
                    if (text.isNotEmpty()) blocks.add(ArticleBlock.CodeBlock(text))
                }
                "list" -> {
                    val ordered = item.optBoolean("ordered", false)
                    val arr = item.optJSONArray("items") ?: JSONArray()
                    val listItems = buildList {
                        for (j in 0 until arr.length()) {
                            val li = arr.optString(j).trim()
                            if (li.isNotEmpty()) add(li)
                        }
                    }
                    if (listItems.isNotEmpty()) {
                        blocks.add(ArticleBlock.ListBlock(ordered = ordered, items = listItems))
                    }
                }
                "image" -> {
                    val imgUrl = item.optString("url").trim()
                        .let { ArticleHtmlExtractor.resolveSafeHttpUrl(it, url.ifBlank { "https://example.com" }) }
                    val caption = item.optString("caption").trim()
                    if (!imgUrl.isNullOrBlank()) {
                        blocks.add(ArticleBlock.ImageBlock(url = imgUrl, caption = caption))
                    }
                }
            }
        }

        val wordCount = json.optInt("wordCount", 0)
        if (blocks.isEmpty() || wordCount < 25) return null

        return ExtractedArticle(
            url = url,
            title = title.ifBlank { siteName },
            siteName = siteName,
            byline = byline,
            publishedDate = publishedDate,
            leadImageUrl = leadImageUrl,
            wordCount = wordCount,
            blocks = blocks
        )
    }

    private fun failAllPending() {
        val entries = pendingRequests.entries.toList()
        pendingRequests.clear()
        entries.forEach { (_, d) -> d.complete(null) }

        val selEntries = pendingSelectionRequests.entries.toList()
        pendingSelectionRequests.clear()
        selEntries.forEach { (_, d) -> d.complete(null) }
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
