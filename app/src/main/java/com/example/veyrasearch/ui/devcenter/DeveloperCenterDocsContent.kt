package com.example.veyrasearch.ui.devcenter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.veyrasearch.model.DeveloperGatewayUiState
import com.example.veyrasearch.ui.VeyraWrapRow

@Composable
fun DeveloperDocSectionBody(
    section: DevCenterSection,
    palette: DevCenterPalette,
    gatewayState: DeveloperGatewayUiState,
    isAuthenticated: Boolean,
    onNavigateSection: (DevCenterSection) -> Unit,
    onCopy: (String, String) -> Unit
) {
    when (section) {
        DevCenterSection.OVERVIEW -> OverviewDoc(palette, onNavigateSection, onCopy)
        DevCenterSection.GETTING_STARTED -> GettingStartedDoc(palette, onNavigateSection, onCopy)
        DevCenterSection.AUTHENTICATION -> AuthenticationDoc(palette, onCopy)
        DevCenterSection.SEARCH_API -> SearchApiDoc(palette, onNavigateSection, onCopy)
        DevCenterSection.SUGGEST_API -> SuggestApiDoc(palette, onNavigateSection, onCopy)
        DevCenterSection.OPENSEARCH_XML -> OpenSearchXmlDoc(palette, onCopy)
        DevCenterSection.RATE_LIMITS -> RateLimitsDoc(palette, gatewayState, isAuthenticated)
        DevCenterSection.ERROR_CODES -> ErrorCodesDoc(palette, onCopy)
        DevCenterSection.CODE_EXAMPLES -> CodeExamplesDoc(palette, onCopy)
        DevCenterSection.SECURITY -> SecurityBestPracticesDoc(palette)
        DevCenterSection.CHANGELOG -> ChangelogDoc(palette)
        DevCenterSection.FAQ -> FaqDoc(palette)
        DevCenterSection.PLAYGROUND -> Unit
    }
}

@Composable
private fun OverviewDoc(
    palette: DevCenterPalette,
    onNavigateSection: (DevCenterSection) -> Unit,
    onCopy: (String, String) -> Unit
) {
    DevSectionHeading(
        palette = palette,
        title = "VEYRA Search API Overview",
        subtitle = "Programmatic access to the independent VEYRA Webmaster search index powered by AURA COMMUNITY ACT."
    )
    DevDocCard(palette) {
        DevSubHeading(palette, "Base URL & API Version")
        DevCodeBlock(
            palette = palette,
            label = "Base URL (Production)",
            code = VEYRA_API_BASE_URL,
            language = "text",
            onCopy = onCopy
        )
        Text(
            text = "All developer search endpoints sit directly on top of the live VEYRA Webmaster Cloudflare Worker and query the real indexed database with zero duplicate infrastructure.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Available Endpoints")
        EndpointSummaryRow(palette, "GET", "/v1/developer/search", "API Key", "Full-text search with pagination, sort & time filters.") {
            onNavigateSection(DevCenterSection.SEARCH_API)
        }
        EndpointSummaryRow(palette, "GET", "/v1/developer/search/suggest", "API Key", "Up to 6 deduplicated title/h1 autocomplete suggestions.") {
            onNavigateSection(DevCenterSection.SUGGEST_API)
        }
        EndpointSummaryRow(palette, "GET", "/v1/developer/opensearch.xml", "Public", "OpenSearch 1.1 XML descriptor for browsers.") {
            onNavigateSection(DevCenterSection.OPENSEARCH_XML)
        }
        EndpointSummaryRow(palette, "GET", "/v1/developer/docs", "Public", "Machine-readable live documentation contract.") {
            onNavigateSection(DevCenterSection.PLAYGROUND)
        }
    }
    DevCalloutCard(
        palette = palette,
        tone = DevCalloutTone.INFO,
        title = "Browser & CORS Behavior",
        body = "The live Cloudflare Worker does not emit Access-Control-Allow-Origin headers for browser XHR/Fetch. Native apps (Android OkHttp, server backends, cURL) work directly; web apps should proxy authenticated calls through their own backend so API keys are never exposed in client JavaScript."
    )
    Button(
        onClick = { onNavigateSection(DevCenterSection.PLAYGROUND) },
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag("dev_center_overview_try_playground")
    ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Launch API Playground")
    }
}

@Composable
private fun EndpointSummaryRow(
    palette: DevCenterPalette,
    method: String,
    path: String,
    auth: String,
    desc: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.background,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DevStatusPill(palette, method, palette.success)
                Text(
                    text = path,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = palette.textPrimary
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = auth,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (auth == "Public") palette.textSecondary else palette.primary
                )
            }
            Text(text = desc, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
    }
}

@Composable
private fun GettingStartedDoc(
    palette: DevCenterPalette,
    onNavigateSection: (DevCenterSection) -> Unit,
    onCopy: (String, String) -> Unit
) {
    DevSectionHeading(
        palette = palette,
        title = "Getting Started",
        subtitle = "Go from zero to your first authenticated VEYRA Search request in four steps."
    )
    DevDocCard(palette) {
        DevSubHeading(palette, "1. Create an API key")
        Text(
            text = "Open Profile → Developer Portal & API Key Management while signed in with Google. Provide a descriptive label (2–60 characters) and create a key. The server stores only the SHA-256 hash — copy the one-time secret immediately.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        DevSubHeading(palette, "2. Store your secret safely")
        Text(
            text = "Save the key in server environment variables (Node/Python backends) or encrypted runtime storage. Never commit keys to repositories, place them in URLs, expose them in browser JS, or hardcode permanent user API keys into distributed APK BuildConfig/source code.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        DevSubHeading(palette, "3. Make your first request")
        DevCodeBlock(
            palette = palette,
            label = "cURL Quickstart",
            code = PlaygroundCodeGenerator.generate(
                PlaygroundRequestConfig(endpoint = PlaygroundEndpoint.SEARCH, query = "privacy"),
                CodeLanguage.CURL
            ),
            language = "bash",
            onCopy = onCopy
        )
        DevSubHeading(palette, "4. Inspect rate headers & results")
        Text(
            text = "Check X-RateLimit-Remaining-Minute and X-RateLimit-Remaining-Day on every response. Try live requests directly inside the API Playground.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        Button(
            onClick = { onNavigateSection(DevCenterSection.PLAYGROUND) },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) {
            Text("Try it in API Playground")
        }
    }
}

@Composable
private fun AuthenticationDoc(
    palette: DevCenterPalette,
    onCopy: (String, String) -> Unit
) {
    DevSectionHeading(
        palette = palette,
        title = "Authentication",
        subtitle = "How VEYRA validates developer API keys and protects account management routes."
    )
    DevDocCard(palette) {
        DevSubHeading(palette, "API Key Format")
        DevCodeBlock(
            palette = palette,
            label = "Key Pattern (CSPRNG)",
            code = "veyra_live_<16-hex-keyId>_<32..64-base64url-secret>",
            language = "text",
            onCopy = onCopy
        )
        Text(
            text = "Plaintext secrets are displayed exactly once on creation or regeneration. The Worker verifies keys using SHA-256 hashing and constant-time hex comparison.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Supported Request Headers")
        DevParameterRow(palette, "X-API-Key", "header", "Recommended", "X-API-Key: veyra_live_<keyId>_<secret>")
        DevParameterRow(palette, "Authorization: ApiKey", "header", "Supported", "Authorization: ApiKey veyra_live_<keyId>_<secret>")
        DevParameterRow(palette, "Authorization: Bearer", "header", "Supported", "Authorization: Bearer veyra_live_<keyId>_<secret> (keys starting with veyra_live_)")
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Key Management Routes")
        Text(
            text = "Creating, listing, revoking, regenerating, and inspecting usage for API keys requires a verified Firebase Auth ID token in Authorization: Bearer <idToken>, strictly scoped to the owning account UID.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
    }
    DevCalloutCard(
        palette = palette,
        tone = DevCalloutTone.SECURITY,
        title = "Query-String Keys Are Strictly Rejected",
        body = "Passing api_key, apiKey, or key in the URL query string immediately returns HTTP 400 with code API_KEY_IN_QUERY_FORBIDDEN to prevent secrets from leaking in access logs or browser histories."
    )
}

@Composable
private fun SearchApiDoc(
    palette: DevCenterPalette,
    onNavigateSection: (DevCenterSection) -> Unit,
    onCopy: (String, String) -> Unit
) {
    DevSectionHeading(
        palette = palette,
        title = "Search API",
        subtitle = "Query the live VEYRA Webmaster index with ranking, pagination, sort, and time filters."
    )
    DevEndpointBadge(palette, "GET", "/v1/developer/search", isPublic = false)
    DevDocCard(palette) {
        DevSubHeading(palette, "Query Parameters")
        DevParameterRow(palette, "q", "string", "Required", "Search query (max 200 chars, up to 12 unique terms matched against title, h1, description, content, domain, and URL).")
        DevParameterRow(palette, "page", "integer", "Optional", "1-based page number (default 1, min 1).")
        DevParameterRow(palette, "limit", "integer", "Optional", "Results per page (default 10, clamped 1–20).")
        DevParameterRow(palette, "category", "string", "Optional", "web (default), images, or news. Note: images and news currently return empty arrays until dedicated indexes are provisioned.")
        DevParameterRow(palette, "sort", "string", "Optional", "relevance (default) or newest.")
        DevParameterRow(palette, "time", "string", "Optional", "any_time (default), past_24_hours, past_week, or past_month.")
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Response Schema")
        DevCodeBlock(
            palette = palette,
            label = "JSON Structure (Delegated from handlePublicSearch)",
            code = """{
  "ok": true,
  "apiVersion": "v1",
  "query": "privacy",
  "totalResults": 4,
  "page": 1,
  "totalPages": 1,
  "hasNextPage": false,
  "results": [
    {
      "id": "page_id",
      "title": "Page Title",
      "url": "https://example.org/page",
      "description": "Meta description text",
      "snippet": "Relevant matching excerpt...",
      "domain": "example.org",
      "canonicalUrl": "https://example.org/page",
      "wordCount": 320,
      "score": 14,
      "lastCrawledAt": "2026-12-20T12:00:00Z"
    }
  ]
}""",
            language = "json",
            onCopy = onCopy
        )
        Text(
            text = "Fields returned reflect the live Worker's handlePublicSearch output. Test with your key in the API Playground to inspect the exact live payload.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Code Example")
        DevCodeBlock(
            palette = palette,
            label = "cURL",
            code = PlaygroundCodeGenerator.generate(
                PlaygroundRequestConfig(endpoint = PlaygroundEndpoint.SEARCH, query = "privacy"),
                CodeLanguage.CURL
            ),
            language = "bash",
            onCopy = onCopy
        )
        Button(
            onClick = { onNavigateSection(DevCenterSection.PLAYGROUND) },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) {
            Text("Test Search API in Playground")
        }
    }
}

@Composable
private fun SuggestApiDoc(
    palette: DevCenterPalette,
    onNavigateSection: (DevCenterSection) -> Unit,
    onCopy: (String, String) -> Unit
) {
    DevSectionHeading(
        palette = palette,
        title = "Search Suggestions API",
        subtitle = "Fast prefix-prioritized autocomplete suggestions derived from indexed page titles and H1 headings."
    )
    DevEndpointBadge(palette, "GET", "/v1/developer/search/suggest", isPublic = false)
    DevDocCard(palette) {
        DevSubHeading(palette, "Query Parameters")
        DevParameterRow(palette, "q", "string", "Required", "Autocomplete prefix (max 100 chars, lowercased server-side).")
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Matching Behavior")
        Text(
            text = "Returns up to 6 deduplicated suggestions drawn from indexed title and h1 values, prioritizing prefix matches before substring matches.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        DevCodeBlock(
            palette = palette,
            label = "JSON Response Schema",
            code = """{
  "ok": true,
  "apiVersion": "v1",
  "query": "au",
  "suggestions": ["aura community act"]
}""",
            language = "json",
            onCopy = onCopy
        )
        DevCodeBlock(
            palette = palette,
            label = "cURL",
            code = PlaygroundCodeGenerator.generate(
                PlaygroundRequestConfig(endpoint = PlaygroundEndpoint.SUGGEST, query = "au"),
                CodeLanguage.CURL
            ),
            language = "bash",
            onCopy = onCopy
        )
        Button(
            onClick = { onNavigateSection(DevCenterSection.PLAYGROUND) },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) {
            Text("Try Suggestions in Playground")
        }
    }
}

@Composable
private fun OpenSearchXmlDoc(
    palette: DevCenterPalette,
    onCopy: (String, String) -> Unit
) {
    DevSectionHeading(
        palette = palette,
        title = "OpenSearch XML",
        subtitle = "Public OpenSearch 1.1 descriptor so browsers can integrate VEYRA Search safely without holding API secrets."
    )
    DevEndpointBadge(palette, "GET", "/v1/developer/opensearch.xml", isPublic = true)
    DevDocCard(palette) {
        DevSubHeading(palette, "Why It Points to Public Endpoints")
        Text(
            text = "Browser address bars cannot keep private API keys secret. Therefore opensearch.xml (cached with Cache-Control: public, max-age=3600) exposes templates targeting the public /v1/search and /v1/search/suggest routes.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        DevParameterRow(palette, "{searchTerms}", "UTF-8", "Template", "URL-encoded search query substituted by the browser.")
        DevParameterRow(palette, "{startPage?}", "integer", "Optional", "Optional 1-based page number.")
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Descriptor Preview")
        DevCodeBlock(
            palette = palette,
            label = "OpenSearch XML",
            code = """<?xml version="1.0" encoding="UTF-8"?>
<OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
  <ShortName>VEYRA Search</ShortName>
  <Description>Independent web search powered by VEYRA Search and AURA COMMUNITY ACT.</Description>
  <InputEncoding>UTF-8</InputEncoding>
  <Url type="application/json" template="$VEYRA_API_BASE_URL/v1/search?q={searchTerms}&amp;page={startPage?}" />
  <Url type="application/x-suggestions+json" template="$VEYRA_API_BASE_URL/v1/search/suggest?q={searchTerms}" />
</OpenSearchDescription>""",
            language = "xml",
            onCopy = onCopy
        )
    }
}

@Composable
private fun RateLimitsDoc(
    palette: DevCenterPalette,
    gatewayState: DeveloperGatewayUiState,
    isAuthenticated: Boolean
) {
    DevSectionHeading(
        palette = palette,
        title = "Rate Limits",
        subtitle = "Enforced server-side per API key using durable minute and daily usage buckets."
    )
    DevDocCard(palette) {
        DevSubHeading(palette, "Documented Defaults")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LimitStatTile(palette, "60 / min", "Per API key", modifier = Modifier.weight(1f))
            LimitStatTile(palette, "1,000 / day", "Per API key", modifier = Modifier.weight(1f))
            LimitStatTile(palette, "10 keys", "Max active / account", modifier = Modifier.weight(1f))
        }
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Your Live Account Usage")
        if (isAuthenticated && gatewayState.hasLoadedOnce) {
            val summary = gatewayState.usageSummary
            val dayCap = (summary.activeKeysCount.coerceAtLeast(1) * 1000).coerceAtLeast(1)
            val progress = (summary.requestsToday.toFloat() / dayCap.toFloat()).coerceIn(0f, 1f)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LimitStatTile(palette, "${summary.requestsThisMinute}", "This minute", modifier = Modifier.weight(1f))
                LimitStatTile(palette, "${summary.requestsToday}", "Today", modifier = Modifier.weight(1f))
                LimitStatTile(palette, "${summary.totalRequests}", "Total", modifier = Modifier.weight(1f))
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = palette.primary,
                trackColor = palette.border
            )
            Text(
                text = "Active keys: ${summary.activeKeysCount} • Reported directly from server usage summary.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        } else {
            Text(
                text = "Sign in and refresh the Developer Portal on the Profile tab to view live server-reported usage. No placeholder counters are shown here.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        }
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Response Headers")
        DevParameterRow(palette, "X-RateLimit-Limit-Minute", "integer", "Header", "Configured minute cap for the calling key (default 60).")
        DevParameterRow(palette, "X-RateLimit-Remaining-Minute", "integer", "Header", "Remaining requests in the current UTC minute window.")
        DevParameterRow(palette, "X-RateLimit-Limit-Day", "integer", "Header", "Configured daily quota for the calling key (default 1000).")
        DevParameterRow(palette, "X-RateLimit-Remaining-Day", "integer", "Header", "Remaining requests in the current UTC day.")
        DevParameterRow(palette, "X-RateLimit-Reset", "epoch sec", "Header", "Unix epoch timestamp when the current minute bucket resets.")
        DevParameterRow(palette, "Retry-After", "seconds", "On 429", "Seconds to wait before retrying when rate limited.")
    }
}

@Composable
private fun LimitStatTile(
    palette: DevCenterPalette,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.background,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
        }
    }
}

@Composable
private fun ErrorCodesDoc(
    palette: DevCenterPalette,
    onCopy: (String, String) -> Unit
) {
    DevSectionHeading(
        palette = palette,
        title = "Error Codes",
        subtitle = "Exact HTTP statuses and error codes returned by backend/developer-gateway.js."
    )
    DevDocCard(palette) {
        DevSubHeading(palette, "Standard Error Envelope")
        DevCodeBlock(
            palette = palette,
            label = "JSON Error Shape",
            code = """{
  "ok": false,
  "code": "INVALID_API_KEY",
  "error": "API key is invalid or not recognized."
}""",
            language = "json",
            onCopy = onCopy
        )
    }
    DevDocCard(palette) {
        DevSubHeading(palette, "Status & Code Reference")
        ErrorCodeRow(palette, "400", "API_KEY_IN_QUERY_FORBIDDEN", "Move the key from URL query params into X-API-Key header.")
        ErrorCodeRow(palette, "400", "INVALID_JSON / INVALID_LABEL / INVALID_KEY_ID", "Check JSON syntax, label length (2–60), or 16-hex keyId format.")
        ErrorCodeRow(palette, "401", "API_KEY_REQUIRED", "Provide X-API-Key, Authorization: ApiKey, or Authorization: Bearer.")
        ErrorCodeRow(palette, "401", "INVALID_API_KEY / AUTH_REQUIRED", "Key hash did not match or Firebase ID token is invalid/missing.")
        ErrorCodeRow(palette, "403", "KEY_REVOKED / FORBIDDEN / PERMISSION_DENIED", "Key has been revoked, caller lacks ownership/role, or Firestore denied access.")
        ErrorCodeRow(palette, "404", "KEY_NOT_FOUND", "No API key exists for the given keyId.")
        ErrorCodeRow(palette, "409", "KEY_REVOKED", "Cannot regenerate a key that has already been revoked.")
        ErrorCodeRow(palette, "429", "RATE_LIMIT_EXCEEDED", "Wait Retry-After seconds before retrying (60/min cap).")
        ErrorCodeRow(palette, "429", "QUOTA_EXCEEDED", "Daily 1,000 request cap reached; resets at UTC midnight.")
        ErrorCodeRow(palette, "429", "KEY_LIMIT_REACHED", "Max 10 active keys per account; revoke an unused key first.")
        ErrorCodeRow(palette, "500", "GATEWAY_AUTH_ERROR / SEARCH_FAILED / SUGGEST_FAILED / USAGE_FETCH_FAILED", "Unexpected backend error; retry with exponential backoff.")
    }
}

@Composable
private fun ErrorCodeRow(
    palette: DevCenterPalette,
    http: String,
    code: String,
    guidance: String
) {
    val tone = when {
        http.startsWith("5") -> palette.error
        http == "429" -> palette.warning
        http == "401" || http == "403" -> palette.error
        else -> palette.primary
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DevStatusPill(palette, http, tone)
            Text(
                text = code,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                ),
                color = palette.textPrimary
            )
        }
        Text(text = guidance, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        HorizontalDivider(color = palette.border, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun CodeExamplesDoc(
    palette: DevCenterPalette,
    onCopy: (String, String) -> Unit
) {
    var selectedLang by rememberSaveable { mutableStateOf(CodeLanguage.CURL) }
    val sampleConfig = PlaygroundRequestConfig(endpoint = PlaygroundEndpoint.SEARCH, query = "aura")
    DevSectionHeading(
        palette = palette,
        title = "SDK & Code Examples",
        subtitle = "Copy-ready integration snippets across cURL, JavaScript, Python, and Android Kotlin."
    )
    DevDocCard(palette) {
        VeyraWrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
            CodeLanguage.entries.forEach { lang ->
                val selected = lang == selectedLang
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selected) palette.primaryContainer else palette.background,
                    border = BorderStroke(1.dp, if (selected) palette.primary else palette.border),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { selectedLang = lang }
                ) {
                    Text(
                        text = lang.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (selected) palette.primary else palette.textPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                    )
                }
            }
        }
        DevCodeBlock(
            palette = palette,
            label = "${selectedLang.label} — Search API",
            code = PlaygroundCodeGenerator.generate(sampleConfig, selectedLang),
            language = selectedLang.name.lowercase(),
            onCopy = onCopy
        )
    }
    DevCalloutCard(
        palette = palette,
        tone = DevCalloutTone.SECURITY,
        title = "Android Key Security (No Permanent Keys in APKs)",
        body = "BuildConfig.VEYRA_API_KEY is shown strictly as a placeholder for private local/CI builds. Because APK bytecode can be decompiled, never ship permanent API keys inside distributed APKs—proxy authenticated requests through your backend server instead."
    )
}

@Composable
private fun SecurityBestPracticesDoc(palette: DevCenterPalette) {
    DevSectionHeading(
        palette = palette,
        title = "Security Best Practices",
        subtitle = "Keep developer credentials and user queries protected in production."
    )
    DevDocCard(palette) {
        BulletItem(palette, "Header-only secrets", "Always send API keys in X-API-Key or Authorization headers. Query strings are rejected with HTTP 400.")
        BulletItem(palette, "SHA-256 server storage", "Only salted/hashed digests live in Firestore. Rotate keys immediately if you suspect exposure.")
        BulletItem(palette, "Key revocation & regeneration", "Revoke compromised keys from the Profile Developer Portal; regenerated keys invalidate the previous secret instantly.")
        BulletItem(palette, "Browser CORS & proxy rule", "Because the Worker omits Access-Control-Allow-Origin headers, web apps should route authenticated calls through a backend proxy rather than placing secrets in browser JS.")
        BulletItem(palette, "Privacy-safe logs", "Server access logs record endpoint, HTTP status, latency, result count, and queryLength — never raw secrets or raw user search terms.")
    }
}

@Composable
private fun ChangelogDoc(palette: DevCenterPalette) {
    DevSectionHeading(
        palette = palette,
        title = "Changelog",
        subtitle = "Key milestones in the VEYRA Search API & Developer Gateway."
    )
    DevDocCard(palette) {
        DevStatusPill(palette, "v1.0 • Developer Gateway", palette.primary)
        Text(
            text = "Added CSPRNG API key lifecycle (create, list, revoke, regenerate), SHA-256 hash verification, per-key minute (60/min) and daily (1,000/day) rate limiting, /v1/developer/search, /v1/developer/search/suggest, /v1/developer/opensearch.xml, and /v1/developer/docs.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
    }
    DevDocCard(palette) {
        DevStatusPill(palette, "Index Core • Webmaster API", palette.success)
        Text(
            text = "Connected VEYRA Search directly to the operational Cloudflare Worker index database with keyword ranking, pagination, duplicate canonical URL handling, and automated VEYRABot crawl scheduling.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
    }
}

@Composable
private fun FaqDoc(palette: DevCenterPalette) {
    DevSectionHeading(
        palette = palette,
        title = "Frequently Asked Questions",
        subtitle = "Common questions from developers integrating VEYRA Search."
    )
    DevDocCard(palette) {
        FaqItem(palette, "Can I view an existing API key secret again?", "No. Plaintext secrets are displayed exactly once when created or regenerated. If lost, regenerate or create a new key.")
        FaqItem(palette, "Why do images and news categories return empty lists?", "The current Webmaster index holds web pages only; category=images and category=news return empty arrays until dedicated indexes are added.")
        FaqItem(palette, "Why did a direct browser fetch fail with CORS?", "The live Worker does not send CORS headers for browser origins. Call authenticated endpoints from a server backend or native app (OkHttp, Python, cURL).")
        FaqItem(palette, "How many active API keys can one account hold?", "Up to 10 active API keys per account. Revoke unused keys to free slots.")
    }
}

@Composable
private fun BulletItem(palette: DevCenterPalette, title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = "• $title", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.textPrimary)
        Text(text = detail, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
    }
}

@Composable
private fun FaqItem(palette: DevCenterPalette, q: String, a: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text = q, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = palette.textPrimary)
        Text(text = a, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        HorizontalDivider(color = palette.border, modifier = Modifier.padding(top = 6.dp))
    }
}
