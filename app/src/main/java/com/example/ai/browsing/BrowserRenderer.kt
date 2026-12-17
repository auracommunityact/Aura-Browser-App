package com.example.ai.browsing

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface BrowserRenderer {
    suspend fun renderAndExtract(context: Context, url: String, timeoutMs: Long = 8000L): String?
}

/**
     * BrowserRenderer implementation leveraging WebReader and SafeHttpClient for secure web page extraction.
     */
class GeckoSessionBrowserRenderer : BrowserRenderer {
    private val webReader = WebReader()

    override suspend fun renderAndExtract(context: Context, url: String, timeoutMs: Long): String? = withContext(Dispatchers.IO) {
        val article = webReader.readWebpage(url)
        if (article != null) {
            buildString {
                append("Title: ").append(article.title).append("\n\n")
                for (block in article.blocks) {
                    when (block) {
                        is com.example.reader.ArticleBlock.Heading -> append("## ").append(block.text).append("\n\n")
                        is com.example.reader.ArticleBlock.Paragraph -> append(block.text).append("\n\n")
                        is com.example.reader.ArticleBlock.Quote -> append("> ").append(block.text).append("\n\n")
                        is com.example.reader.ArticleBlock.ListBlock -> append(block.items.joinToString("\n") { "• $it" }).append("\n\n")
                        else -> {}
                    }
                }
            }.trim().take(4000)
        } else {
            null
        }
    }
}
