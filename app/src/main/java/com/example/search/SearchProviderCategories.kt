package com.example.search

import android.net.Uri
import com.example.veyrasearch.model.VeyraSearchCategory

/**
 * Search vertical categories shown in the horizontal category strip below the Search bar.
 * Only categories genuinely supported by the active search engine are ever displayed.
 */
enum class SearchResultCategory(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    NEWS("News"),
    SHOPPING("Shopping"),
    VIDEOS("Videos"),
    MAPS("Maps");

    fun toVeyraCategoryOrNull(): VeyraSearchCategory? = when (this) {
        ALL -> VeyraSearchCategory.WEB
        IMAGES -> VeyraSearchCategory.IMAGES
        NEWS -> VeyraSearchCategory.NEWS
        SHOPPING, VIDEOS, MAPS -> null
    }

    companion object {
        fun fromVeyraCategory(category: VeyraSearchCategory): SearchResultCategory = when (category) {
            VeyraSearchCategory.WEB -> ALL
            VeyraSearchCategory.IMAGES -> IMAGES
            VeyraSearchCategory.NEWS -> NEWS
        }
    }
}

sealed interface ProviderSearchUrlResult {
    data class Resolved(
        val url: String,
        val engine: SearchEngineType,
        val category: SearchResultCategory
    ) : ProviderSearchUrlResult

    data class InvalidConfiguration(
        val engine: SearchEngineType,
        val message: String
    ) : ProviderSearchUrlResult
}

/**
 * Resolves supported search categories and real provider URLs without ever silently
 * falling back to Google when another engine or a custom template is selected.
 */
object SearchProviderCategoryResolver {

    fun supportedCategories(engine: SearchEngineType): List<SearchResultCategory> = when (engine) {
        SearchEngineType.GOOGLE -> listOf(
            SearchResultCategory.ALL,
            SearchResultCategory.IMAGES,
            SearchResultCategory.NEWS,
            SearchResultCategory.SHOPPING,
            SearchResultCategory.VIDEOS,
            SearchResultCategory.MAPS
        )
        SearchEngineType.BING -> listOf(
            SearchResultCategory.ALL,
            SearchResultCategory.IMAGES,
            SearchResultCategory.NEWS,
            SearchResultCategory.SHOPPING,
            SearchResultCategory.VIDEOS,
            SearchResultCategory.MAPS
        )
        SearchEngineType.DUCKDUCKGO -> listOf(
            SearchResultCategory.ALL,
            SearchResultCategory.IMAGES,
            SearchResultCategory.NEWS,
            SearchResultCategory.VIDEOS,
            SearchResultCategory.MAPS
        )
        SearchEngineType.YANDEX -> listOf(
            SearchResultCategory.ALL,
            SearchResultCategory.IMAGES,
            SearchResultCategory.NEWS,
            SearchResultCategory.VIDEOS,
            SearchResultCategory.MAPS
        )
        SearchEngineType.BRAVE -> listOf(
            SearchResultCategory.ALL,
            SearchResultCategory.IMAGES,
            SearchResultCategory.NEWS,
            SearchResultCategory.VIDEOS
        )
        SearchEngineType.YAHOO -> listOf(
            SearchResultCategory.ALL,
            SearchResultCategory.IMAGES,
            SearchResultCategory.NEWS,
            SearchResultCategory.VIDEOS
        )
        SearchEngineType.VEYRA -> listOf(
            SearchResultCategory.ALL,
            SearchResultCategory.IMAGES,
            SearchResultCategory.NEWS
        )
        SearchEngineType.CUSTOM -> listOf(
            SearchResultCategory.ALL
        )
    }

    fun normalizeCategory(
        engine: SearchEngineType,
        requested: SearchResultCategory
    ): SearchResultCategory {
        val supported = supportedCategories(engine)
        return if (requested in supported) requested else supported.first()
    }

    fun buildCategorySearchUrl(
        rawQuery: String,
        engine: SearchEngineType,
        requestedCategory: SearchResultCategory = SearchResultCategory.ALL,
        customUrlTemplate: String = ""
    ): ProviderSearchUrlResult {
        val query = rawQuery
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(SearchManager.MAX_QUERY_LENGTH)

        val category = normalizeCategory(engine, requestedCategory)

        if (engine == SearchEngineType.CUSTOM) {
            return buildCustomSearchUrl(query, customUrlTemplate)
        }

        val url = when (engine) {
            SearchEngineType.GOOGLE -> buildGoogleUrl(query, category)
            SearchEngineType.BING -> buildBingUrl(query, category)
            SearchEngineType.DUCKDUCKGO -> buildDuckDuckGoUrl(query, category)
            SearchEngineType.YANDEX -> buildYandexUrl(query, category)
            SearchEngineType.BRAVE -> buildBraveUrl(query, category)
            SearchEngineType.YAHOO -> buildYahooUrl(query, category)
            SearchEngineType.VEYRA -> SearchManager.buildSearchUrl(query, SearchEngineType.VEYRA.config)
            SearchEngineType.CUSTOM -> error("Handled above")
        }

        return ProviderSearchUrlResult.Resolved(
            url = url,
            engine = engine,
            category = category
        )
    }

    private fun buildGoogleUrl(query: String, category: SearchResultCategory): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("www.google.com")
        return when (category) {
            SearchResultCategory.ALL -> builder
                .appendPath("search")
                .appendQueryParameter("q", query)
                .build().toString()
            SearchResultCategory.IMAGES -> builder
                .appendPath("search")
                .appendQueryParameter("tbm", "isch")
                .appendQueryParameter("q", query)
                .build().toString()
            SearchResultCategory.NEWS -> builder
                .appendPath("search")
                .appendQueryParameter("tbm", "nws")
                .appendQueryParameter("q", query)
                .build().toString()
            SearchResultCategory.SHOPPING -> builder
                .appendPath("search")
                .appendQueryParameter("tbm", "shop")
                .appendQueryParameter("q", query)
                .build().toString()
            SearchResultCategory.VIDEOS -> builder
                .appendPath("search")
                .appendQueryParameter("tbm", "vid")
                .appendQueryParameter("q", query)
                .build().toString()
            SearchResultCategory.MAPS -> builder
                .appendPath("maps")
                .appendPath("search")
                .appendQueryParameter("api", "1")
                .appendQueryParameter("query", query)
                .build().toString()
        }
    }

    private fun buildBingUrl(query: String, category: SearchResultCategory): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("www.bing.com")
        return when (category) {
            SearchResultCategory.ALL -> builder.appendPath("search").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.IMAGES -> builder.appendPath("images").appendPath("search").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.NEWS -> builder.appendPath("news").appendPath("search").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.SHOPPING -> builder.appendPath("shop").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.VIDEOS -> builder.appendPath("videos").appendPath("search").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.MAPS -> builder.appendPath("maps").appendQueryParameter("q", query).build().toString()
        }
    }

    private fun buildDuckDuckGoUrl(query: String, category: SearchResultCategory): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("duckduckgo.com")
            .path("/")
            .appendQueryParameter("q", query)
        when (category) {
            SearchResultCategory.IMAGES -> builder.appendQueryParameter("iax", "images").appendQueryParameter("ia", "images")
            SearchResultCategory.NEWS -> builder.appendQueryParameter("iar", "news").appendQueryParameter("ia", "news")
            SearchResultCategory.VIDEOS -> builder.appendQueryParameter("iax", "videos").appendQueryParameter("ia", "videos")
            SearchResultCategory.MAPS -> builder.appendQueryParameter("iaxm", "maps")
            else -> Unit
        }
        return builder.build().toString()
    }

    private fun buildYandexUrl(query: String, category: SearchResultCategory): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("yandex.com")
        return when (category) {
            SearchResultCategory.ALL -> builder.appendPath("search").appendQueryParameter("text", query).build().toString()
            SearchResultCategory.IMAGES -> builder.appendPath("images").appendPath("search").appendQueryParameter("text", query).build().toString()
            SearchResultCategory.NEWS -> builder.appendPath("news").appendPath("search").appendQueryParameter("text", query).build().toString()
            SearchResultCategory.VIDEOS -> builder.appendPath("video").appendPath("search").appendQueryParameter("text", query).build().toString()
            SearchResultCategory.MAPS -> builder.appendPath("maps").appendQueryParameter("text", query).build().toString()
            SearchResultCategory.SHOPPING -> builder.appendPath("search").appendQueryParameter("text", query).build().toString()
        }
    }

    private fun buildBraveUrl(query: String, category: SearchResultCategory): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("search.brave.com")
        return when (category) {
            SearchResultCategory.ALL -> builder.appendPath("search").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.IMAGES -> builder.appendPath("images").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.NEWS -> builder.appendPath("news").appendQueryParameter("q", query).build().toString()
            SearchResultCategory.VIDEOS -> builder.appendPath("videos").appendQueryParameter("q", query).build().toString()
            else -> builder.appendPath("search").appendQueryParameter("q", query).build().toString()
        }
    }

    private fun buildYahooUrl(query: String, category: SearchResultCategory): String {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("search.yahoo.com")
        return when (category) {
            SearchResultCategory.ALL -> builder.appendPath("search").appendQueryParameter("p", query).build().toString()
            SearchResultCategory.IMAGES -> builder.appendPath("search").appendPath("images").appendQueryParameter("p", query).build().toString()
            SearchResultCategory.NEWS -> builder.appendPath("news").appendPath("search").appendQueryParameter("p", query).build().toString()
            SearchResultCategory.VIDEOS -> builder.appendPath("search").appendPath("video").appendQueryParameter("p", query).build().toString()
            else -> builder.appendPath("search").appendQueryParameter("p", query).build().toString()
        }
    }

    private fun buildCustomSearchUrl(query: String, rawTemplate: String): ProviderSearchUrlResult {
        val trimmed = rawTemplate.trim()
        if (trimmed.isEmpty()) {
            return ProviderSearchUrlResult.InvalidConfiguration(
                engine = SearchEngineType.CUSTOM,
                message = "No Custom Search URL is configured. Set one in Settings → Basics → Search Engine."
            )
        }
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val parsed = runCatching { Uri.parse(withScheme.replace("%s", "QUERY_PLACEHOLDER")) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        val authority = parsed?.encodedAuthority
        if (parsed == null || (scheme != "http" && scheme != "https") || authority.isNullOrBlank()) {
            return ProviderSearchUrlResult.InvalidConfiguration(
                engine = SearchEngineType.CUSTOM,
                message = "Your Custom Search URL is invalid. Check it in Settings → Basics → Search Engine."
            )
        }
        val encodedQuery = Uri.encode(query)
        if (withScheme.contains("%s")) {
            return ProviderSearchUrlResult.Resolved(
                url = withScheme.replace("%s", encodedQuery),
                engine = SearchEngineType.CUSTOM,
                category = SearchResultCategory.ALL
            )
        }
        val paramName = parsed.queryParameterNames.firstOrNull() ?: "q"
        val rebuilt = parsed.buildUpon()
            .clearQuery()
            .apply {
                parsed.queryParameterNames.forEach { key ->
                    if (key == paramName) {
                        appendQueryParameter(key, query)
                    } else {
                        parsed.getQueryParameter(key)?.let { v -> appendQueryParameter(key, v) }
                    }
                }
                if (parsed.queryParameterNames.isEmpty()) {
                    appendQueryParameter(paramName, query)
                }
            }
            .build()
            .toString()
        return ProviderSearchUrlResult.Resolved(
            url = rebuilt,
            engine = SearchEngineType.CUSTOM,
            category = SearchResultCategory.ALL
        )
    }

    /**
     * Checks whether a URL loaded in GeckoView still belongs to the selected engine's search
     * results surface. When a user clicks an organic destination link on the results page,
     * this returns false so VEYRA transitions cleanly to full browser view.
     */
    fun isSearchResultsUrlForEngine(
        url: String,
        engine: SearchEngineType,
        customUrlTemplate: String = ""
    ): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        val uri = runCatching { Uri.parse(clean) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()
        if (host.isBlank()) return false

        return when (engine) {
            SearchEngineType.GOOGLE -> {
                val isGoogleHost = host == "google.com" || host.endsWith(".google.com")
                isGoogleHost && (path.startsWith("/search") || path.startsWith("/maps/search") || path.startsWith("/maps"))
            }
            SearchEngineType.BING -> {
                val isBingHost = host == "bing.com" || host.endsWith(".bing.com")
                isBingHost && (path.startsWith("/search") || path.startsWith("/images") || path.startsWith("/news") || path.startsWith("/shop") || path.startsWith("/videos") || path.startsWith("/maps"))
            }
            SearchEngineType.DUCKDUCKGO -> {
                host == "duckduckgo.com" || host.endsWith(".duckduckgo.com")
            }
            SearchEngineType.YANDEX -> {
                val isYandexHost = host == "yandex.com" || host.endsWith(".yandex.com") || host.endsWith(".yandex.ru")
                isYandexHost && (path.startsWith("/search") || path.startsWith("/images") || path.startsWith("/news") || path.startsWith("/video") || path.startsWith("/maps"))
            }
            SearchEngineType.BRAVE -> {
                host == "search.brave.com" && (path.startsWith("/search") || path.startsWith("/images") || path.startsWith("/news") || path.startsWith("/videos"))
            }
            SearchEngineType.YAHOO -> {
                host == "search.yahoo.com" || host.endsWith(".search.yahoo.com")
            }
            SearchEngineType.VEYRA -> {
                host == "veyra.auracommunityact.me"
            }
            SearchEngineType.CUSTOM -> {
                val trimmed = customUrlTemplate.trim()
                if (trimmed.isEmpty()) return false
                val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
                val customHost = runCatching { Uri.parse(withScheme.replace("%s", "q")).host?.lowercase() }.getOrNull()
                !customHost.isNullOrBlank() && host == customHost
            }
        }
    }
}
