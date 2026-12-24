package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.admin.AdminAppUpdateRecord
import com.example.admin.AdminUiState
import com.example.admin.AdminUpdateDraftInput
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber

@Composable
fun AdminUpdatesScreen(
    uiState: AdminUiState,
    onClearMessages: () -> Unit,
    onSaveDraft: (AdminUpdateDraftInput, () -> Unit) -> Unit,
    onPublish: (String) -> Unit,
    onUnpublish: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val data = uiState.updatesData

    var versionName by rememberSaveable { mutableStateOf("") }
    var versionCode by rememberSaveable { mutableStateOf("") }
    var releaseNotes by rememberSaveable { mutableStateOf("") }
    var apkUrl by rememberSaveable { mutableStateOf("") }
    var sha256 by rememberSaveable { mutableStateOf("") }
    var minSupported by rememberSaveable { mutableStateOf("") }
    var forceUpdate by rememberSaveable { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    var pendingPublish by remember { mutableStateOf<AdminAppUpdateRecord?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("admin_updates_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AdminFeedbackBanners(
                errorMessage = localError ?: uiState.errorMessage,
                statusMessage = uiState.statusBannerMessage,
                onDismiss = {
                    localError = null
                    onClearMessages()
                }
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "New Release Draft",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "Current app baseline: v${data?.currentAppVersionName ?: "1.0.0"} (${data?.currentAppVersionCode ?: 1}). Saving always creates a draft and never auto-publishes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = versionName,
                            onValueChange = { versionName = it },
                            label = { Text("Version (1.1.0)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_update_version_name_input")
                        )
                        OutlinedTextField(
                            value = versionCode,
                            onValueChange = { versionCode = it.filter(Char::isDigit) },
                            label = { Text("Code (2)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_update_version_code_input")
                        )
                    }
                    OutlinedTextField(
                        value = apkUrl,
                        onValueChange = { apkUrl = it },
                        label = { Text("HTTPS APK Download URL") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_update_apk_url_input")
                    )
                    OutlinedTextField(
                        value = releaseNotes,
                        onValueChange = { releaseNotes = it },
                        label = { Text("Release Notes") },
                        minLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_update_notes_input")
                    )
                    OutlinedTextField(
                        value = sha256,
                        onValueChange = { sha256 = it },
                        label = { Text("SHA-256 Checksum (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = minSupported,
                        onValueChange = { minSupported = it.filter(Char::isDigit) },
                        label = { Text("Min Supported Version Code (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Force Update", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Require users below minimum version to update",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = forceUpdate,
                            onCheckedChange = { forceUpdate = it }
                        )
                    }
                    Button(
                        onClick = {
                            val codeInt = versionCode.toIntOrNull()
                            when {
                                !versionName.trim().matches(Regex("^\\d+\\.\\d+\\.\\d+(-[a-zA-Z0-9.-]+)?$")) ->
                                    localError = "Use semver format for version name (e.g., 1.1.0)."
                                codeInt == null || codeInt < 1 ->
                                    localError = "Enter a valid positive integer version code."
                                !apkUrl.trim().startsWith("https://") ->
                                    localError = "APK download URL must start with https://."
                                releaseNotes.isBlank() ->
                                    localError = "Release notes are required."
                                else -> {
                                    localError = null
                                    onSaveDraft(
                                        AdminUpdateDraftInput(
                                            versionName = versionName.trim(),
                                            versionCode = codeInt,
                                            releaseNotes = releaseNotes.trim(),
                                            apkDownloadUrl = apkUrl.trim(),
                                            sha256Checksum = sha256.trim().takeIf { it.isNotBlank() },
                                            forceUpdate = forceUpdate,
                                            minSupportedVersionCode = minSupported.toIntOrNull()
                                        )
                                    ) {
                                        versionName = ""
                                        versionCode = ""
                                        releaseNotes = ""
                                        apkUrl = ""
                                        sha256 = ""
                                        minSupported = ""
                                        forceUpdate = false
                                    }
                                }
                            }
                        },
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("admin_update_save_draft_button")
                    ) {
                        Text("Save Draft")
                    }
                }
            }

            if (uiState.isLoading && data == null) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (data == null || data.updates.isEmpty()) {
                AdminEmptyStateCard(
                    icon = Icons.Default.SystemUpdate,
                    title = "No update releases yet",
                    body = "Create a draft above. Drafts stay private until you explicitly publish them."
                )
            } else {
                Text(
                    text = "Releases (${data.updates.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                data.updates.forEach { upd ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "v${upd.versionName} (${upd.versionCode})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                val badgeColor = when (upd.status.uppercase()) {
                                    "PUBLISHED" -> VeyraSuccessGreen
                                    "DRAFT" -> VeyraWarningAmber
                                    else -> colorScheme.onSurfaceVariant
                                }
                                AdminStatusBadge(
                                    text = upd.status,
                                    containerColor = badgeColor.copy(alpha = 0.14f),
                                    contentColor = badgeColor
                                )
                            }
                            Text(
                                text = upd.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = upd.apkDownloadUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary
                            )
                            if (upd.status.equals("DRAFT", ignoreCase = true) ||
                                upd.status.equals("UNPUBLISHED", ignoreCase = true)
                            ) {
                                Button(
                                    onClick = { pendingPublish = upd },
                                    enabled = !uiState.isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("admin_update_publish_${upd.id}")
                                ) {
                                    Text("Publish Release")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onUnpublish(upd.id) },
                                    enabled = !uiState.isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Unpublish")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    pendingPublish?.let { release ->
        AlertDialog(
            onDismissRequest = { pendingPublish = null },
            title = { Text("Publish v${release.versionName}?") },
            text = {
                Text(
                    "Confirm publishing release v${release.versionName} (${release.versionCode}) from ${release.apkDownloadUrl}. This action is logged."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingPublish = null
                        onPublish(release.id)
                    },
                    modifier = Modifier.testTag("admin_update_confirm_publish")
                ) {
                    Text("Confirm Publish")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPublish = null }) { Text("Cancel") }
            }
        )
    }
}
