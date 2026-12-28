package com.example.ai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.download.AiDownloadUiState
import com.example.ai.download.AiInstallStatus
import com.example.designsystem.VeyraPrimaryButton
import com.example.downloads.DownloadFormatter
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraSuccessGreen

@Suppress("UNUSED_PARAMETER")
@Composable
fun AiDownloadCenterScreen(
    uiState: AiDownloadUiState,
    onRefreshStatus: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetryFailed: () -> Unit,
    onDeleteFiles: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        onRefreshStatus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("ai_download_center_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            // Minimal Navigation Header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .defaultMinSize(minHeight = 60.dp)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("ai_dc_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc)
                            )
                        }
                        Text(
                            text = stringResource(R.string.ai_download_center_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        )
                        IconButton(
                            onClick = onRefreshStatus,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("ai_dc_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh storage status"
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            // Single Minimal Section: Download & Storage
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                DownloadAndStorageSection(
                    uiState = uiState,
                    onDownloadAndInstall = onDownloadAndInstall,
                    onPause = onPause,
                    onResume = onResume,
                    onRetryFailed = onRetryFailed,
                    onOpenAiAssistant = onOpenAiAssistant
                )
            }
        }
    }
}

@Composable
private fun DownloadAndStorageSection(
    uiState: AiDownloadUiState,
    onDownloadAndInstall: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetryFailed: () -> Unit,
    onOpenAiAssistant: () -> Unit
) {
    val storage = uiState.storageSummary
    val totalBytes = uiState.totalDownloadBytes.coerceAtLeast(0L)
    val downloadedBytes = uiState.totalDownloadedBytes.coerceIn(0L, totalBytes)
    val statusNotice = resolveStatusNotice(uiState)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (uiState.status == AiInstallStatus.AI_READY) {
                VeyraSuccessGreen.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_dc_download_storage_card")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Download & Storage",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // A. Overall Download Progress
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${DownloadFormatter.formatBytes(downloadedBytes)} / ${DownloadFormatter.formatBytes(totalBytes)}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("ai_dc_bytes_summary")
                    )
                    Text(
                        text = "${uiState.overallProgressPercent}%",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (uiState.status == AiInstallStatus.AI_READY) {
                            VeyraSuccessGreen
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.testTag("ai_dc_overall_percent")
                    )
                }

                when (uiState.status) {
                    AiInstallStatus.CHECKING_RELEASE,
                    AiInstallStatus.PREPARING_DOWNLOAD,
                    AiInstallStatus.INSTALLING -> {
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .testTag("ai_dc_overall_progress")
                        )
                    }
                    else -> {
                        LinearProgressIndicator(
                            progress = { uiState.overallProgressFraction },
                            color = when (uiState.status) {
                                AiInstallStatus.AI_READY -> VeyraSuccessGreen
                                AiInstallStatus.DOWNLOAD_FAILED,
                                AiInstallStatus.MODEL_CORRUPTED,
                                AiInstallStatus.INSUFFICIENT_STORAGE -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            },
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .testTag("ai_dc_overall_progress")
                        )
                    }
                }

                // Minimal non-technical state line (only shown when active, paused, completed, or failed)
                if (statusNotice != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (statusNotice.kind) {
                            StatusNoticeKind.SUCCESS -> Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = VeyraSuccessGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            StatusNoticeKind.ERROR -> Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            StatusNoticeKind.NEUTRAL -> Unit
                        }
                        Text(
                            text = statusNotice.message,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = when (statusNotice.kind) {
                                StatusNoticeKind.SUCCESS -> VeyraSuccessGreen
                                StatusNoticeKind.ERROR -> MaterialTheme.colorScheme.error
                                StatusNoticeKind.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.testTag("ai_dc_stage_detail")
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            // B. Storage Information (strictly the 3 required dynamic rows)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StorageMetricRow(
                    label = "Total Download Size",
                    value = DownloadFormatter.formatBytes(totalBytes),
                    testTag = "ai_dc_total_size"
                )
                StorageMetricRow(
                    label = "Available Device Storage",
                    value = DownloadFormatter.formatBytes(storage.availableDeviceBytes),
                    valueColor = if (storage.hasSufficientStorage) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    testTag = "ai_dc_available_storage"
                )
                StorageMetricRow(
                    label = "Required Free Space (incl. GGUF assembly)",
                    value = DownloadFormatter.formatBytes(storage.peakRequiredFreeBytes),
                    testTag = "ai_dc_required_storage"
                )
            }

            Spacer(Modifier.height(4.dp))

            // C. Single Primary Action Button
            PrimaryActionButton(
                uiState = uiState,
                onDownloadAndInstall = onDownloadAndInstall,
                onPause = onPause,
                onResume = onResume,
                onRetryFailed = onRetryFailed,
                onOpenAiAssistant = onOpenAiAssistant
            )
        }
    }
}

@Composable
private fun PrimaryActionButton(
    uiState: AiDownloadUiState,
    onDownloadAndInstall: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetryFailed: () -> Unit,
    onOpenAiAssistant: () -> Unit
) {
    when (uiState.status) {
        AiInstallStatus.AI_NOT_INSTALLED -> {
            VeyraPrimaryButton(
                text = stringResource(R.string.ai_download_install_cta),
                onClick = onDownloadAndInstall,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_primary_download_button")
            )
        }

        AiInstallStatus.CHECKING_RELEASE,
        AiInstallStatus.PREPARING_DOWNLOAD -> {
            OutlinedButton(
                onClick = onPause,
                enabled = uiState.canPause,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_pause_button")
            ) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Pause",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        AiInstallStatus.DOWNLOADING -> {
            OutlinedButton(
                onClick = onPause,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_pause_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Pause,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Pause Download (${uiState.overallProgressPercent}%)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        AiInstallStatus.PAUSED -> {
            Button(
                onClick = onResume,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_resume_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Resume Download",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        AiInstallStatus.VERIFYING_FILES -> {
            Button(
                onClick = {},
                enabled = false,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_status_action_button")
            ) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Verifying… ${uiState.verificationPercent}%",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        AiInstallStatus.RECONSTRUCTING_MODEL,
        AiInstallStatus.INSTALLING -> {
            val label = if (uiState.status == AiInstallStatus.RECONSTRUCTING_MODEL) {
                "Installing… ${uiState.reconstructionPercent}%"
            } else {
                "Installing…"
            }
            Button(
                onClick = {},
                enabled = false,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_status_action_button")
            ) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        AiInstallStatus.AI_READY -> {
            Button(
                onClick = onOpenAiAssistant,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_open_assistant_button")
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.ai_download_open_assistant_cta),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }

        AiInstallStatus.DOWNLOAD_FAILED,
        AiInstallStatus.MODEL_CORRUPTED,
        AiInstallStatus.INSUFFICIENT_STORAGE -> {
            Button(
                onClick = onRetryFailed,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 14.dp, horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("ai_dc_retry_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (uiState.status == AiInstallStatus.INSUFFICIENT_STORAGE) {
                        "Check Storage & Retry"
                    } else {
                        "Retry Download"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun StorageMetricRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = valueColor,
            maxLines = 1,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private enum class StatusNoticeKind {
    NEUTRAL,
    SUCCESS,
    ERROR
}

private data class StatusNotice(
    val message: String,
    val kind: StatusNoticeKind
)

private fun resolveStatusNotice(uiState: AiDownloadUiState): StatusNotice? {
    return when (uiState.status) {
        AiInstallStatus.AI_NOT_INSTALLED -> null
        AiInstallStatus.CHECKING_RELEASE,
        AiInstallStatus.PREPARING_DOWNLOAD -> StatusNotice("Preparing download…", StatusNoticeKind.NEUTRAL)
        AiInstallStatus.DOWNLOADING -> {
            val telemetry = buildString {
                val speed = DownloadFormatter.formatSpeed(uiState.speedBytesPerSec)
                val eta = DownloadFormatter.formatEta(uiState.etaSeconds)
                if (speed.isNotBlank()) append(speed)
                if (eta.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(eta)
                }
            }
            val msg = if (telemetry.isNotBlank()) "Downloading • $telemetry" else "Downloading…"
            StatusNotice(msg, StatusNoticeKind.NEUTRAL)
        }
        AiInstallStatus.PAUSED -> StatusNotice("Paused", StatusNoticeKind.NEUTRAL)
        AiInstallStatus.VERIFYING_FILES -> StatusNotice("Verifying… ${uiState.verificationPercent}%", StatusNoticeKind.NEUTRAL)
        AiInstallStatus.RECONSTRUCTING_MODEL -> StatusNotice("Installing… ${uiState.reconstructionPercent}%", StatusNoticeKind.NEUTRAL)
        AiInstallStatus.INSTALLING -> StatusNotice("Installing…", StatusNoticeKind.NEUTRAL)
        AiInstallStatus.AI_READY -> StatusNotice("Installation complete", StatusNoticeKind.SUCCESS)
        AiInstallStatus.DOWNLOAD_FAILED -> StatusNotice("Download failed. Tap Retry Download to try again.", StatusNoticeKind.ERROR)
        AiInstallStatus.MODEL_CORRUPTED -> StatusNotice("Download verification failed. Tap Retry Download to try again.", StatusNoticeKind.ERROR)
        AiInstallStatus.INSUFFICIENT_STORAGE -> StatusNotice("Not enough free storage available.", StatusNoticeKind.ERROR)
    }
}
