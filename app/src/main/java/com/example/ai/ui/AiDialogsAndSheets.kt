package com.example.ai.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiAttachmentOptionsSheet(
    hasActiveWebTab: Boolean,
    activeTabTitle: String?,
    hasVisionProjectorInstalled: Boolean,
    onAttachActiveWebpage: () -> Unit,
    onPickLocalDocument: () -> Unit,
    onPickPhoto: () -> Unit = {},
    onPickVideo: () -> Unit = {},
    onOpenDownloadCenter: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("ai_attachment_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = "Attach Media or Context",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
            Text(
                text = "Attached webpages, documents, photos, and video frames are processed locally on your device by Gemma 4.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 1. Active Webpage Context
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = hasActiveWebTab) {
                        onDismiss()
                        onAttachActiveWebpage()
                    }
                    .testTag("ai_attach_webpage_option")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = if (hasActiveWebTab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Attach Active Webpage",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (hasActiveWebTab) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (hasActiveWebTab) {
                                activeTabTitle?.ifBlank { "Current browser tab" } ?: "Current browser tab"
                            } else {
                                "Open a webpage in a browser tab first"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Local Text / Code / Document File
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        onPickLocalDocument()
                    }
                    .testTag("ai_attach_local_file_option")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Attach Local Text or Code File",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = ".txt, .md, .json, .csv, .kt, .py, .html — read privately via Android SAF",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Gemma 4 Vision Photo Picker (Single or Multi-select JPEG, PNG, WEBP)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (hasVisionProjectorInstalled) {
                        VeyraSuccessGreen.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        onPickPhoto()
                    }
                    .testTag("ai_attach_photo_option")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = if (hasVisionProjectorInstalled) VeyraSuccessGreen else MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Attach Photos (Single or Multi)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (hasVisionProjectorInstalled) {
                                "Select up to 4 JPEG, PNG, or WEBP photos via Android Photo Picker."
                            } else {
                                "Attach photos now; install Vision (mmproj) in Download Center to analyze."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!hasVisionProjectorInstalled) {
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenDownloadCenter()
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Install")
                        }
                    }
                }
            }

            // 4. Gemma 4 Vision Video Frame Extractor (MP4, MOV, WebM)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (hasVisionProjectorInstalled) {
                        VeyraSuccessGreen.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        onPickVideo()
                    }
                    .testTag("ai_attach_video_option")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = null,
                        tint = if (hasVisionProjectorInstalled) VeyraSuccessGreen else MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Attach Video (MP4, MOV, WebM)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (hasVisionProjectorInstalled) {
                                "Extracts key frames & timestamps locally for Gemma 4 Vision analysis."
                            } else {
                                "Extracts video frames; requires Vision (mmproj) in Download Center."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun AiPrivacyInfoDialog(
    onClearAllChats: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = VeyraSuccessGreen
            )
        },
        title = { Text("AI Chat Storage: Local Only") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "• Encrypted on-device using SQLCipher AES-256 + Android Keystore hardware-backed key wrapping.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "• Strictly separated from browser tabs, bookmarks, and browsing history in an isolated vault.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "• Excluded from Android Cloud Backup and device-to-device transfers.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "• Prompts, answers, and webpage snapshots run 100% offline via Gemma 4 E2B and are never uploaded.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!confirmClear) {
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = VeyraErrorRed),
                        border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ai_privacy_dialog_clear_all")
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear All Local AI Chats")
                    }
                } else {
                    Button(
                        onClick = {
                            onClearAllChats()
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VeyraErrorRed, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ai_privacy_dialog_confirm_clear")
                    ) {
                        Text("Confirm Permanent Delete")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Done")
            }
        },
        modifier = Modifier.testTag("ai_privacy_info_dialog")
    )
}

enum class WebpageTextAiMode {
    EXPLAIN,
    TRANSLATE
}

@Composable
fun WebpageTextAiDialog(
    mode: WebpageTextAiMode,
    initialText: String,
    pageTitle: String?,
    onDismiss: () -> Unit,
    onConfirmExplain: (String) -> Unit,
    onConfirmTranslate: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var textValue by remember(initialText, mode) { mutableStateOf(initialText) }
    var targetLanguage by remember(mode) { mutableStateOf("Hindi") }
    val presetLanguages = remember {
        listOf("Hindi", "English", "Spanish", "French", "German", "Japanese", "Arabic", "Tamil", "Bengali")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (mode == WebpageTextAiMode.TRANSLATE) {
                    Icons.Default.Translate
                } else {
                    Icons.Default.AutoAwesome
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (mode == WebpageTextAiMode.TRANSLATE) {
                    "Translate Text Locally"
                } else {
                    "Explain Text Locally"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!pageTitle.isNullOrBlank()) {
                    Text(
                        text = "Page: ${pageTitle.take(60)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    label = { Text("Selected or pasted text") },
                    placeholder = { Text("Highlight text on the page or paste it here…") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_text_action_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isNotEmpty()) {
                                textValue = clip
                            }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Paste")
                    }
                }
                if (mode == WebpageTextAiMode.TRANSLATE) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Target language",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presetLanguages.forEach { lang ->
                            FilterChip(
                                selected = targetLanguage.equals(lang, ignoreCase = true),
                                onClick = { targetLanguage = lang },
                                label = { Text(lang) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = targetLanguage,
                        onValueChange = { targetLanguage = it },
                        label = { Text("Or enter language") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_translate_language_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = textValue.trim()
                    if (clean.isNotEmpty()) {
                        if (mode == WebpageTextAiMode.TRANSLATE) {
                            onConfirmTranslate(clean, targetLanguage.trim().ifBlank { "English" })
                        } else {
                            onConfirmExplain(clean)
                        }
                    }
                },
                enabled = textValue.isNotBlank(),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ai_text_action_confirm")
            ) {
                Text(if (mode == WebpageTextAiMode.TRANSLATE) "Translate Offline" else "Explain Offline")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
