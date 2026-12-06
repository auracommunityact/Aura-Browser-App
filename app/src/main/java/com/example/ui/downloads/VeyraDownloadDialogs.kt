package com.example.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.database.DownloadEntity
import com.example.designsystem.VeyraPrimaryButton
import com.example.downloads.ApkInspectionResult
import com.example.downloads.DownloadFileCategory
import com.example.downloads.DownloadFormatter
import com.example.downloads.DownloadProgressSnapshot
import com.example.downloads.DownloadStatus
import com.example.downloads.PendingDownloadConfirmation
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraErrorRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DownloadDetailsDialog(
    item: DownloadEntity,
    liveSnapshot: DownloadProgressSnapshot?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onInstallApk: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val status = liveSnapshot?.status ?: item.status
    val downloaded = liveSnapshot?.downloadedBytes ?: item.downloadedBytes
    val total = liveSnapshot?.totalBytes ?: item.totalBytes
    val speed = liveSnapshot?.speedBytesPerSec ?: item.speedBytesPerSec
    val eta = liveSnapshot?.etaSeconds ?: item.etaSeconds
    val segments = liveSnapshot?.segmentsCount ?: item.segmentsCount
    val error = liveSnapshot?.errorMessage?.takeIf { it.isNotBlank() } ?: item.errorMessage.orEmpty()
    val isPackage = DownloadFileCategory.isInstallablePackage(item.fileName, item.mimeType)
    val dateFmt = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.downloads_details_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                DetailRow("Status", DownloadStatus.displayLabel(status))
                DetailRow("Size", DownloadFormatter.formatSizeSummary(downloaded, total, status))
                if (DownloadStatus.isActive(status)) {
                    if (speed > 0L) DetailRow("Speed", DownloadFormatter.formatSpeed(speed))
                    if (eta > 0L) DetailRow("Remaining", DownloadFormatter.formatEta(eta))
                    if (segments > 1) DetailRow("Connections", "$segments validated Range segments")
                }
                DetailRow("Type", item.mimeType.ifBlank { "Unknown" })
                DetailRow("Source", item.sourceHost.ifBlank { DownloadFormatter.extractHost(item.url) })
                DetailRow("Started", dateFmt.format(Date(item.createdAt)))
                val completedTs = item.completedAt
                if (completedTs != null && completedTs > 0L) {
                    DetailRow("Completed", dateFmt.format(Date(completedTs)))
                }
                if (item.localPath.isNotBlank()) {
                    DetailRow("Saved Location", item.localPath)
                }
                DetailRow("URL", item.url, mono = true)

                if (error.isNotBlank()) {
                    Surface(
                        color = VeyraErrorRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = VeyraErrorRed,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                DownloadStatus.isCompleted(status) && isPackage -> {
                    VeyraPrimaryButton(
                        text = "Install",
                        onClick = {
                            onDismiss()
                            onInstallApk()
                        },
                        modifier = Modifier.testTag("download_details_install_button")
                    )
                }
                DownloadStatus.isCompleted(status) -> {
                    VeyraPrimaryButton(
                        text = "Open",
                        onClick = {
                            onDismiss()
                            onOpen()
                        },
                        modifier = Modifier.testTag("download_details_open_button")
                    )
                }
                DownloadStatus.isActive(status) -> {
                    VeyraPrimaryButton(
                        text = "Pause",
                        onClick = onPause,
                        modifier = Modifier.testTag("download_details_pause_button")
                    )
                }
                DownloadStatus.isPaused(status) -> {
                    VeyraPrimaryButton(
                        text = "Resume",
                        onClick = onResume,
                        modifier = Modifier.testTag("download_details_resume_button")
                    )
                }
                DownloadStatus.isFailed(status) || DownloadStatus.isCancelled(status) -> {
                    VeyraPrimaryButton(
                        text = "Retry",
                        onClick = {
                            onDismiss()
                            onRetry()
                        },
                        modifier = Modifier.testTag("download_details_retry_button")
                    )
                }
                else -> {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (DownloadStatus.isCompleted(status)) {
                    TextButton(onClick = {
                        onDismiss()
                        onShare()
                    }) { Text("Share") }
                }
                if (DownloadStatus.isActive(status) || DownloadStatus.isQueued(status)) {
                    TextButton(onClick = {
                        onDismiss()
                        onCancel()
                    }) { Text("Cancel") }
                } else {
                    TextButton(onClick = {
                        onDismiss()
                        onDelete()
                    }) { Text("Delete", color = VeyraErrorRed) }
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
fun ApkSecurityInstallDialog(
    inspection: ApkInspectionResult,
    isLaunchingInstaller: Boolean,
    onOpenUnknownSourcesSettings: () -> Unit,
    onConfirmInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Android,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.apk_security_warning_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = inspection.appLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        DetailRow("Package", inspection.packageName, mono = true)
                        DetailRow("Version", "${inspection.versionName} (${inspection.versionCode})")
                        DetailRow(
                            "Format",
                            if (inspection.splitApkCount > 1) {
                                "${inspection.format.label} • ${inspection.splitApkCount} splits"
                            } else {
                                inspection.format.label
                            }
                        )
                        DetailRow("File Size", DownloadFormatter.formatBytes(inspection.fileSizeBytes))
                        DetailRow("Source", inspection.sourceHost.ifBlank { "Downloaded file" })
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.apk_security_warning_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (!inspection.canRequestPackageInstalls) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.apk_unknown_sources_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!inspection.canRequestPackageInstalls) {
                VeyraPrimaryButton(
                    text = stringResource(R.string.apk_open_unknown_sources_settings),
                    onClick = onOpenUnknownSourcesSettings,
                    modifier = Modifier.testTag("apk_open_settings_button")
                )
            } else {
                VeyraPrimaryButton(
                    text = if (isLaunchingInstaller) "Preparing…" else stringResource(R.string.apk_install_now),
                    enabled = !isLaunchingInstaller,
                    onClick = onConfirmInstall,
                    modifier = Modifier.testTag("apk_confirm_install_button")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PendingDownloadConfirmationDialog(
    confirmation: PendingDownloadConfirmation,
    onConfirmProceed: () -> Unit,
    onChooseCustomLocation: () -> Unit,
    onOpenExisting: (DownloadEntity) -> Unit,
    onDismiss: () -> Unit
) {
    when (confirmation) {
        is PendingDownloadConfirmation.DuplicateWarning -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("File Already Downloaded") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "\"${confirmation.resolvedFileName}\" was already downloaded earlier.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "You can open the existing file or download a fresh copy.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Download Again",
                        onClick = onConfirmProceed,
                        modifier = Modifier.testTag("duplicate_download_again_button")
                    )
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (DownloadStatus.isCompleted(confirmation.existingDownload.status)) {
                            TextButton(onClick = { onOpenExisting(confirmation.existingDownload) }) {
                                Text("Open Existing")
                            }
                        }
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                    }
                }
            )
        }

        is PendingDownloadConfirmation.LargeFileWarning -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("Large File Download") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "\"${confirmation.resolvedFileName}\" is ${DownloadFormatter.formatBytes(confirmation.sizeBytes)}, which exceeds your ${confirmation.thresholdMb} MB warning threshold.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (confirmation.onMobileData) {
                            Text(
                                text = "You are currently on a metered mobile network.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Start Download",
                        onClick = onConfirmProceed,
                        modifier = Modifier.testTag("large_file_confirm_button")
                    )
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            )
        }

        is PendingDownloadConfirmation.AskWhereToSave -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("Save Download") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = confirmation.resolvedFileName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Save to your default Downloads/VEYRA folder or choose a custom destination.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    VeyraPrimaryButton(
                        text = "Choose Location",
                        onClick = onChooseCustomLocation,
                        modifier = Modifier.testTag("save_as_choose_location_button")
                    )
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onConfirmProceed) { Text("Default Folder") }
                        TextButton(onClick = onDismiss) { Text("Cancel") }
                    }
                }
            )
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    mono: Boolean = false
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }
}
