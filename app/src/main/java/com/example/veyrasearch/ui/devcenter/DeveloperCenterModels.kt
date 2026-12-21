package com.example.veyrasearch.ui.devcenter

import androidx.compose.runtime.Immutable
import java.net.URLEncoder

const val VEYRA_API_BASE_URL = "https://veyra-webmaster-api.auralearning.workers.dev"

enum class DevCenterSection(
    val title: String,
    val group: String,
    val onThisPage: List<String>,
    val searchKeywords: String
) {
    OVERVIEW(
        title = "Overview",
        group = "Get Started",
        onThisPage = listOf("Base URL & API version", "Available endpoints", "Core architecture", "Quick links"),
        searchKeywords = "overview introduction base url v1 architecture endpoints aura"
    ),
    GETTING_STARTED(
        title = "Getting Started",
        group = "Get Started",
        onThisPage = listOf("1. Create an API key", "2. Store your secret safely", "3. Make your first request", "4. Parse the response"),
        searchKeywords = "quickstart getting started first request setup onboarding key"
    ),
    AUTHENTICATION(
        title = "Authentication",
        group = "Get Started",
        onThisPage = listOf("API key format", "Supported headers", "Key management auth", "Rejected patterns"),
        searchKeywords = "auth authentication x-api-key authorization bearer apikey query forbidden"
    ),
    SEARCH_API(
        title = "Search API",
        group = "API Reference",
        onThisPage = listOf("Endpoint", "Query parameters", "Response schema", "Rate limit headers", "Code examples"),
        searchKeywords = "search api /v1/developer/search query page limit category sort time snippet canonical"
    ),
    SUGGEST_API(
        title = "Search Suggestions API",
        group = "API Reference",
        onThisPage = listOf("Endpoint", "Query parameters", "Response schema", "Matching behavior", "Code examples"),
        searchKeywords = "suggest autocomplete suggestions /v1/developer/search/suggest prefix"
    ),
    OPENSEARCH_XML(
        title = "OpenSearch XML",
        group = "API Reference",
        onThisPage = listOf("Descriptor endpoint", "Search URL template", "URL encoding rules", "XML descriptor"),
        searchKeywords = "opensearch xml browser integration searchTerms startPage encoding"
    ),
    PLAYGROUND(
        title = "API Playground",
        group = "Interactive Tools",
        onThisPage = listOf("Request Builder", "Live Response", "Code Generator", "Session History"),
        searchKeywords = "playground test interactive live request builder curl response json"
    ),
    RATE_LIMITS(
        title = "Rate Limits",
        group = "Operations",
        onThisPage = listOf("Documented limits", "Your account usage", "Response headers", "Handling HTTP 429"),
        searchKeywords = "rate limits quota 60 minute 1000 day retry-after 429"
    ),
    ERROR_CODES(
        title = "Error Codes",
        group = "Operations",
        onThisPage = listOf("Error response format", "Authentication errors", "Quota & rate limits", "Server errors"),
        searchKeywords = "errors codes 400 401 403 404 409 429 500 revoked invalid missing"
    ),
    CODE_EXAMPLES(
        title = "SDK & Code Examples",
        group = "Guides",
        onThisPage = listOf("cURL", "JavaScript (Fetch)", "Python (Requests)", "Android Kotlin (OkHttp)"),
        searchKeywords = "sdk examples curl javascript python kotlin android okhttp buildconfig"
    ),
    SECURITY(
        title = "Security Best Practices",
        group = "Guides",
        onThisPage = listOf("Never expose secrets", "Key rotation & revocation", "CORS & browser apps", "Privacy logging"),
        searchKeywords = "security secret hash rotation revocation cors proxy privacy"
    ),
    CHANGELOG(
        title = "Changelog",
        group = "Resources",
        onThisPage = listOf("Developer Gateway v1", "Webmaster Search Index"),
        searchKeywords = "changelog releases updates v1 history"
    ),
    FAQ(
        title = "FAQ",
        group = "Resources",
        onThisPage = listOf("API keys & limits", "Browser & CORS", "Search coverage"),
        searchKeywords = "faq questions help cors billing images news keys"
    )
}

enum class PlaygroundEndpoint(
    val path: String,
    val method: String,
    val label: String,
    val requiresApiKey: Boolean,
    val supportsSearchParams: Boolean,
    val supportsSuggestParams: Boolean,
    val isXml: Boolean = false
) {
    SEARCH(
        path = "/v1/developer/search",
        method = "GET",
        label = "Search API",
        requiresApiKey = true,
        supportsSearchParams = true,
        supportsSuggestParams = false
    ),
    SUGGEST(
        path = "/v1/developer/search/suggest",
        method = "GET",
        label = "Search Suggestions",
        requiresApiKey = true,
        supportsSearchParams = false,
        supportsSuggestParams = true
    ),
    OPENSEARCH(
        path = "/v1/developer/opensearch.xml",
        method = "GET",
        label = "OpenSearch XML",
        requiresApiKey = false,
        supportsSearchParams = false,
        supportsSuggestParams = false,
        isXml = true
    ),
    DOCS(
        path = "/v1/developer/docs",
        method = "GET",
        label = "Live Docs JSON",
        requiresApiKey = false,
        supportsSearchParams = false,
        supportsSuggestParams = false
    )
}

enum class AuthHeaderScheme(val label: String, val headerName: String) {
    X_API_KEY("X-API-Key", "X-API-Key"),
    AUTHORIZATION_API_KEY("Authorization: ApiKey", "Authorization"),
    AUTHORIZATION_BEARER("Authorization: Bearer", "Authorization");

    fun formatHeaderValue(secret: String): String = when (this) {
        X_API_KEY -> secret
        AUTHORIZATION_API_KEY -> "ApiKey $secret"
        AUTHORIZATION_BEARER -> "Bearer $secret"
    }
}

enum class CodeLanguage(val label: String) {
    CURL("cURL"),
    JAVASCRIPT("JavaScript"),
    PYTHON("Python"),
    KOTLIN("Kotlin OkHttp")
}

@Immutable
data class CustomHeaderPair(
    val id: String,
    val name: String,
    val value: String
)

@Immutable
data class PlaygroundRequestConfig(
    val baseUrl: String = VEYRA_API_BASE_URL,
    val endpoint: PlaygroundEndpoint = PlaygroundEndpoint.SEARCH,
    val authScheme: AuthHeaderScheme = AuthHeaderScheme.X_API_KEY,
    val query: String = "privacy",
    val page: String = "1",
    val limit: String = "10",
    val category: String = "web",
    val sort: String = "relevance",
    val timeRange: String = "any_time",
    val customHeaders: List<CustomHeaderPair> = emptyList()
) {
    fun buildQueryParams(): List<Pair<String, String>> = buildList {
        when {
            endpoint.supportsSearchParams -> {
                if (query.isNotBlank()) add("q" to query.trim().take(200))
                if (page.isNotBlank() && page.trim() != "1") add("page" to page.trim())
                if (limit.isNotBlank() && limit.trim() != "10") add("limit" to limit.trim())
                if (category.isNotBlank() && category != "web") add("category" to category)
                if (sort.isNotBlank() && sort != "relevance") add("sort" to sort)
                if (timeRange.isNotBlank() && timeRange != "any_time") add("time" to timeRange)
            }
            endpoint.supportsSuggestParams -> {
                if (query.isNotBlank()) add("q" to query.trim().take(100))
            }
        }
    }

    fun buildSafeUrl(): String {
        val params = buildQueryParams()
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (params.isEmpty()) return "$cleanBase${endpoint.path}"
        val encoded = params.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$cleanBase${endpoint.path}?$encoded"
    }

    fun sanitizedCustomHeaders(): List<Pair<String, String>> = customHeaders
        .map { it.name.trim() to it.value.trim() }
        .filter { (k, v) ->
            k.isNotEmpty() && v.isNotEmpty() &&
                !k.equals("X-API-Key", ignoreCase = true) &&
                !k.equals("Authorization", ignoreCase = true) &&
                !k.equals("Host", ignoreCase = true)
        }
}

@Immutable
data class PlaygroundRateLimitHeaders(
    val limitMinute: String? = null,
    val remainingMinute: String? = null,
    val limitDay: String? = null,
    val remainingDay: String? = null,
    val resetEpochSec: String? = null,
    val retryAfterSec: String? = null
)

@Immutable
data class PlaygroundResponseState(
    val isLoading: Boolean = false,
    val statusCode: Int? = null,
    val statusMessage: String? = null,
    val latencyMs: Long? = null,
    val sizeBytes: Int? = null,
    val contentType: String? = null,
    val bodyPretty: String? = null,
    val bodyCompact: String? = null,
    val isJson: Boolean = false,
    val isError: Boolean = false,
    val errorSummary: String? = null,
    val rateLimitHeaders: PlaygroundRateLimitHeaders = PlaygroundRateLimitHeaders()
)

@Immutable
data class PlaygroundHistoryEntry(
    val id: String,
    val method: String,
    val url: String,
    val endpoint: PlaygroundEndpoint,
    val query: String,
    val statusCode: Int,
    val latencyMs: Long,
    val timestampLabel: String
    // Strictly NEVER stores API keys or auth secrets
)

object PlaygroundCodeGenerator {
    private const val PLACEHOLDER_SECRET = "veyra_live_<keyId>_<secret>"

    fun generate(config: PlaygroundRequestConfig, language: CodeLanguage): String {
        val url = config.buildSafeUrl()
        val extraHeaders = config.sanitizedCustomHeaders()
        return when (language) {
            CodeLanguage.CURL -> buildCurl(config, url, extraHeaders)
            CodeLanguage.JAVASCRIPT -> buildJavaScript(config, url, extraHeaders)
            CodeLanguage.PYTHON -> buildPython(config, url, extraHeaders)
            CodeLanguage.KOTLIN -> buildKotlin(config, url, extraHeaders)
        }
    }

    private fun buildCurl(
        config: PlaygroundRequestConfig,
        url: String,
        extraHeaders: List<Pair<String, String>>
    ): String = buildString {
        append("curl -sS -X ${config.endpoint.method}")
        if (config.endpoint.requiresApiKey) {
            val headerVal = config.authScheme.formatHeaderValue(PLACEHOLDER_SECRET)
            append(" \\\n  -H \"${config.authScheme.headerName}: $headerVal\"")
        }
        extraHeaders.forEach { (k, v) ->
            append(" \\\n  -H \"$k: $v\"")
        }
        append(" \\\n  \"$url\"")
    }

    private fun buildJavaScript(
        config: PlaygroundRequestConfig,
        url: String,
        extraHeaders: List<Pair<String, String>>
    ): String = buildString {
        appendLine("const response = await fetch(\"$url\", {")
        appendLine("  method: \"${config.endpoint.method}\",")
        if (config.endpoint.requiresApiKey || extraHeaders.isNotEmpty()) {
            appendLine("  headers: {")
            if (config.endpoint.requiresApiKey) {
                val valueExpr = when (config.authScheme) {
                    AuthHeaderScheme.X_API_KEY -> "process.env.VEYRA_API_KEY"
                    AuthHeaderScheme.AUTHORIZATION_API_KEY -> "`ApiKey \${process.env.VEYRA_API_KEY}`"
                    AuthHeaderScheme.AUTHORIZATION_BEARER -> "`Bearer \${process.env.VEYRA_API_KEY}`"
                }
                appendLine("    \"${config.authScheme.headerName}\": $valueExpr,")
            }
            extraHeaders.forEach { (k, v) ->
                appendLine("    \"$k\": \"${v.replace("\"", "\\\"")}\",")
            }
            appendLine("  },")
        }
        appendLine("});")
        appendLine("if (!response.ok) throw new Error(`HTTP \${response.status}`);")
        if (config.endpoint.isXml) {
            append("const xml = await response.text();\nconsole.log(xml);")
        } else {
            append("const data = await response.json();\nconsole.log(data);")
        }
    }

    private fun buildPython(
        config: PlaygroundRequestConfig,
        url: String,
        extraHeaders: List<Pair<String, String>>
    ): String = buildString {
        appendLine("import os")
        appendLine("import requests")
        appendLine()
        appendLine("url = \"$url\"")
        if (config.endpoint.requiresApiKey || extraHeaders.isNotEmpty()) {
            appendLine("headers = {")
            if (config.endpoint.requiresApiKey) {
                val pyExpr = when (config.authScheme) {
                    AuthHeaderScheme.X_API_KEY -> "os.environ[\"VEYRA_API_KEY\"]"
                    AuthHeaderScheme.AUTHORIZATION_API_KEY -> "f\"ApiKey {os.environ['VEYRA_API_KEY']}\""
                    AuthHeaderScheme.AUTHORIZATION_BEARER -> "f\"Bearer {os.environ['VEYRA_API_KEY']}\""
                }
                appendLine("    \"${config.authScheme.headerName}\": $pyExpr,")
            }
            extraHeaders.forEach { (k, v) ->
                appendLine("    \"$k\": \"${v.replace("\"", "\\\"")}\",")
            }
            appendLine("}")
            appendLine("response = requests.get(url, headers=headers, timeout=15)")
        } else {
            appendLine("response = requests.get(url, timeout=15)")
        }
        appendLine("response.raise_for_status()")
        if (config.endpoint.isXml) {
            append("print(response.text)")
        } else {
            append("print(response.json())")
        }
    }

    private fun buildKotlin(
        config: PlaygroundRequestConfig,
        url: String,
        extraHeaders: List<Pair<String, String>>
    ): String = buildString {
        appendLine("val client = OkHttpClient()")
        appendLine("val request = Request.Builder()")
        appendLine("    .url(\"$url\")")
        if (config.endpoint.requiresApiKey) {
            val ktExpr = when (config.authScheme) {
                AuthHeaderScheme.X_API_KEY -> "BuildConfig.VEYRA_API_KEY"
                AuthHeaderScheme.AUTHORIZATION_API_KEY -> "\"ApiKey \${BuildConfig.VEYRA_API_KEY}\""
                AuthHeaderScheme.AUTHORIZATION_BEARER -> "\"Bearer \${BuildConfig.VEYRA_API_KEY}\""
            }
            appendLine("    .header(\"${config.authScheme.headerName}\", $ktExpr)")
        }
        extraHeaders.forEach { (k, v) ->
            appendLine("    .header(\"$k\", \"${v.replace("\"", "\\\"")}\")")
        }
        appendLine("    .get()")
        appendLine("    .build()")
        appendLine()
        appendLine("client.newCall(request).execute().use { response ->")
        appendLine("    val body = response.body?.string().orEmpty()")
        append("    check(response.isSuccessful) { \"HTTP \${response.code}: \$body\" }\n}")
    }
}
