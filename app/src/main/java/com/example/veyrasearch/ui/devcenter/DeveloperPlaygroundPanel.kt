package com.example.veyrasearch.ui.devcenter

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.veyrasearch.ui.VeyraWrapRow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun DeveloperPlaygroundPanel(
    palette: DevCenterPalette,
    playgroundClient: DeveloperPlaygroundClient,
    onCopy: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var config by remember { mutableStateOf(PlaygroundRequestConfig()) }
    // Strictly in-memory API key; never saved to disk or history, cleared when leaving screen
    var apiKeyInMemory by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var responseState by remember { mutableStateOf(PlaygroundResponseState()) }
    var expandPrettyJson by remember { mutableStateOf(true) }
    var selectedCodeLang by remember { mutableStateOf(CodeLanguage.CURL) }
    val history = remember { mutableStateListOf<PlaygroundHistoryEntry>() }

    DisposableEffect(Unit) {
        onDispose {
            apiKeyInMemory = ""
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val content = if (expandPrettyJson) responseState.bodyPretty else responseState.bodyCompact
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write((content ?: "").toByteArray(Charsets.UTF_8))
                }
            }
        }
    }
    val saveXmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/xml")
    ) { uri ->
        if (uri != null) {
            val content = responseState.bodyPretty ?: responseState.bodyCompact.orEmpty()
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }
    val saveTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            val content = responseState.bodyPretty ?: responseState.bodyCompact.orEmpty()
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dev_center_playground_panel"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DevSectionHeading(
            palette = palette,
            title = "API Playground",
            subtitle = "Send live requests directly to $VEYRA_API_BASE_URL. API keys stay strictly in memory and are cleared when you leave."
        )

        // Request Builder Card
        DevDocCard(palette) {
            DevSubHeading(palette, "Request Builder")

            VeyraWrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                PlaygroundEndpoint.entries.forEach { ep ->
                    val selected = ep == config.endpoint
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) palette.primaryContainer else palette.background,
                        border = BorderStroke(1.dp, if (selected) palette.primary else palette.border),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { config = config.copy(endpoint = ep) }
                            .testTag("playground_endpoint_${ep.name.lowercase()}")
                    ) {
                        Text(
                            text = ep.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) palette.primary else palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                        )
                    }
                }
            }

            DevEndpointBadge(
                palette = palette,
                method = config.endpoint.method,
                path = config.buildSafeUrl(),
                isPublic = !config.endpoint.requiresApiKey
            )

            if (config.endpoint.requiresApiKey) {
                OutlinedTextField(
                    value = apiKeyInMemory,
                    onValueChange = { apiKeyInMemory = it },
                    label = { Text("API Key (in-memory only)") },
                    placeholder = { Text("veyra_live_<keyId>_<secret>") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showApiKey = !showApiKey },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Hide API key" else "Show API key"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playground_apikey_input")
                )

                Text(
                    text = "Authentication Header",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textSecondary
                )
                VeyraWrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                    AuthHeaderScheme.entries.forEach { scheme ->
                        val selected = scheme == config.authScheme
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) palette.primaryContainer else palette.background,
                            border = BorderStroke(1.dp, if (selected) palette.primary else palette.border),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { config = config.copy(authScheme = scheme) }
                        ) {
                            Text(
                                text = scheme.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) palette.primary else palette.textPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 15.dp)
                            )
                        }
                    }
                }
            }

            if (config.endpoint.supportsSearchParams || config.endpoint.supportsSuggestParams) {
                OutlinedTextField(
                    value = config.query,
                    onValueChange = { config = config.copy(query = it) },
                    label = { Text("Query (q)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playground_query_input")
                )
            }

            if (config.endpoint.supportsSearchParams) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = config.page,
                        onValueChange = { config = config.copy(page = it.filter(Char::isDigit).take(4)) },
                        label = { Text("Page") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = config.limit,
                        onValueChange = { config = config.copy(limit = it.filter(Char::isDigit).take(2)) },
                        label = { Text("Limit (1–20)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                PlaygroundChipSelector(
                    palette = palette,
                    label = "Category",
                    options = listOf("web", "images", "news"),
                    selected = config.category,
                    onSelect = { config = config.copy(category = it) }
                )
                PlaygroundChipSelector(
                    palette = palette,
                    label = "Sort",
                    options = listOf("relevance", "newest"),
                    selected = config.sort,
                    onSelect = { config = config.copy(sort = it) }
                )
                PlaygroundChipSelector(
                    palette = palette,
                    label = "Time Range",
                    options = listOf("any_time", "past_24_hours", "past_week", "past_month"),
                    selected = config.timeRange,
                    onSelect = { config = config.copy(timeRange = it) }
                )
            }

            // Custom Headers Editor
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Custom Headers (${config.customHeaders.size})",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                TextButton(
                    onClick = {
                        config = config.copy(
                            customHeaders = config.customHeaders + CustomHeaderPair(
                                id = UUID.randomUUID().toString(),
                                name = "",
                                value = ""
                            )
                        )
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Header")
                }
            }

            config.customHeaders.forEach { header ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = header.name,
                        onValueChange = { v ->
                            config = config.copy(
                                customHeaders = config.customHeaders.map { if (it.id == header.id) it.copy(name = v) else it }
                            )
                        },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = header.value,
                        onValueChange = { v ->
                            config = config.copy(
                                customHeaders = config.customHeaders.map { if (it.id == header.id) it.copy(value = v) else it }
                            )
                        },
                        label = { Text("Value") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            config = config.copy(customHeaders = config.customHeaders.filterNot { it.id == header.id })
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove header", tint = palette.error)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        val snapshotConfig = config
                        val secret = apiKeyInMemory
                        responseState = PlaygroundResponseState(isLoading = true)
                        scope.launch {
                            val result = playgroundClient.execute(snapshotConfig, secret)
                            responseState = result
                            val code = result.statusCode ?: 0
                            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                            history.add(
                                0,
                                PlaygroundHistoryEntry(
                                    id = UUID.randomUUID().toString(),
                                    method = snapshotConfig.endpoint.method,
                                    url = snapshotConfig.buildSafeUrl(),
                                    endpoint = snapshotConfig.endpoint,
                                    query = snapshotConfig.query,
                                    statusCode = code,
                                    latencyMs = result.latencyMs ?: 0L,
                                    timestampLabel = ts
                                )
                            )
                            if (history.size > 15) history.removeAt(history.lastIndex)
                        }
                    },
                    enabled = !responseState.isLoading,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("playground_send_btn")
                ) {
                    if (responseState.isLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send Request")
                }

                OutlinedButton(
                    onClick = {
                        config = PlaygroundRequestConfig(endpoint = config.endpoint)
                        responseState = PlaygroundResponseState()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset")
                }
            }
        }

        // Live Response Card
        if (responseState.isLoading || responseState.statusCode != null || responseState.errorSummary != null) {
            DevDocCard(palette, modifier = Modifier.testTag("playground_response_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DevSubHeading(palette, "Live Response")
                    responseState.statusCode?.let { code ->
                        val tone = when {
                            code in 200..299 -> palette.success
                            code == 429 -> palette.warning
                            else -> palette.error
                        }
                        DevStatusPill(palette, "$code ${responseState.statusMessage.orEmpty()}".trim(), tone)
                    }
                }

                if (responseState.isLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        Text("Sending live request...", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                    }
                } else {
                    VeyraWrapRow(horizontalSpacing = 8.dp, verticalSpacing = 6.dp) {
                        responseState.latencyMs?.let { DevStatusPill(palette, "${it}ms", palette.primary) }
                        responseState.sizeBytes?.let { DevStatusPill(palette, "$it B", palette.textSecondary) }
                        responseState.rateLimitHeaders.remainingMinute?.let { rem ->
                            DevStatusPill(palette, "Min rem: $rem/${responseState.rateLimitHeaders.limitMinute ?: "60"}", palette.primary)
                        }
                        responseState.rateLimitHeaders.remainingDay?.let { rem ->
                            DevStatusPill(palette, "Day rem: $rem/${responseState.rateLimitHeaders.limitDay ?: "1000"}", palette.primary)
                        }
                        responseState.rateLimitHeaders.retryAfterSec?.let {
                            DevStatusPill(palette, "Retry-After: ${it}s", palette.warning)
                        }
                    }

                    if (!responseState.errorSummary.isNullOrBlank()) {
                        DevCalloutCard(
                            palette = palette,
                            tone = DevCalloutTone.SECURITY,
                            title = "Request Failed",
                            body = responseState.errorSummary.orEmpty()
                        )
                    }

                    val body = if (expandPrettyJson) responseState.bodyPretty else responseState.bodyCompact
                    if (!body.isNullOrBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (responseState.isJson) {
                                TextButton(
                                    onClick = { expandPrettyJson = !expandPrettyJson },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text(if (expandPrettyJson) "Collapse JSON" else "Expand JSON")
                                }
                            }
                            TextButton(
                                onClick = { onCopy("API Response", body) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy")
                            }
                            TextButton(
                                onClick = {
                                    val isXml = !responseState.isJson && (
                                        responseState.contentType?.contains("xml", ignoreCase = true) == true ||
                                            config.endpoint.isXml
                                        )
                                    when {
                                        responseState.isJson -> saveJsonLauncher.launch("veyra-response.json")
                                        isXml -> saveXmlLauncher.launch("veyra-response.xml")
                                        else -> saveTextLauncher.launch("veyra-response.txt")
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Download")
                            }
                        }
                        DevCodeBlock(
                            palette = palette,
                            label = if (responseState.isJson) "Response Body (JSON)" else "Response Body",
                            code = body,
                            language = if (responseState.isJson) "json" else if (config.endpoint.isXml) "xml" else "text",
                            onCopy = onCopy
                        )
                    }
                }
            }
        }

        // Live Code Generator Card
        DevDocCard(palette) {
            DevSubHeading(palette, "Generated Code Snippet")
            VeyraWrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                CodeLanguage.entries.forEach { lang ->
                    val selected = lang == selectedCodeLang
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (selected) palette.primaryContainer else palette.background,
                        border = BorderStroke(1.dp, if (selected) palette.primary else palette.border),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { selectedCodeLang = lang }
                    ) {
                        Text(
                            text = lang.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) palette.primary else palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 15.dp)
                        )
                    }
                }
            }
            DevCodeBlock(
                palette = palette,
                label = "${selectedCodeLang.label} (Placeholder Secret)",
                code = PlaygroundCodeGenerator.generate(config, selectedCodeLang),
                language = selectedCodeLang.name.lowercase(),
                onCopy = onCopy
            )
        }

        // Session Request History (in-memory only, zero secrets)
        DevDocCard(palette) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DevSubHeading(palette, "Session Request History (${history.size})")
                if (history.isNotEmpty()) {
                    TextButton(
                        onClick = { history.clear() },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Clear")
                    }
                }
            }
            if (history.isEmpty()) {
                Text(
                    text = "Requests sent during this session appear here without storing any API keys.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            } else {
                history.forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val tone = if (entry.statusCode in 200..299) palette.success else palette.error
                        DevStatusPill(palette, "${entry.statusCode}", tone)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.url,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${entry.timestampLabel} • ${entry.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        IconButton(
                            onClick = { onCopy("Request URL", entry.url) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy request URL", modifier = Modifier.size(16.dp))
                        }
                    }
                    HorizontalDivider(color = palette.border)
                }
            }
        }
    }
}

@Composable
private fun PlaygroundChipSelector(
    palette: DevCenterPalette,
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = palette.textSecondary
        )
        VeyraWrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
            options.forEach { option ->
                val isSelected = option == selected
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) palette.primaryContainer else palette.background,
                    border = BorderStroke(1.dp, if (isSelected) palette.primary else palette.border),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onSelect(option) }
                ) {
                    Text(
                        text = option,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) palette.primary else palette.textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 15.dp)
                    )
                }
            }
        }
    }
}
