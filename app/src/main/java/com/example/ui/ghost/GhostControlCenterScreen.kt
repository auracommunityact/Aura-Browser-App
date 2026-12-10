package com.example.ui.ghost

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.designsystem.VeyraTopBar
import com.example.ghost.GhostDownloadEntry
import com.example.ghost.GhostSecurityConfig
import com.example.ghost.GhostSelfDestructDuration
import com.example.ghost.GhostSessionSnapshot
import com.example.ghost.GhostShieldState
import com.example.privatestorage.PrivateStorageUsageSummary
import com.example.ui.theme.VeyraElectricCyan
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraPrivateAccent
import com.example.ui.theme.VeyraPrivateBackground
import com.example.ui.theme.VeyraPrivateBorder
import com.example.ui.theme.VeyraPrivateOnSurface
import com.example.ui.theme.VeyraPrivateOnSurfaceVariant
import com.example.ui.theme.VeyraPrivateSurface
import com.example.ui.theme.VeyraPrivateSurfaceHigh
import com.example.ui.theme.VeyraSuccessGreen

/**
 * Unified command center for **VEYRA GHOST MODE** covering Ghost Shield (real tracker blocking),
 * Self-Destruct Session timer, isolated Ghost Identities, Ghost Lock & Screen protection,
 * temporary encrypted Ghost Download Vault, Ghost Panic, and permanent VEYRA PRIVATE STORAGE access.
 */
@Composable
fun GhostControlCenterScreen(
    session: GhostSessionSnapshot,
    shield: GhostShieldState,
    securityConfig: GhostSecurityConfig,
    privateStorageUsage: PrivateStorageUsageSummary,
    onToggleGhostMode: (Boolean) -> Unit,
    onExecuteGhostPanic: () -> Unit,
    onLockGhostNow: () -> Unit,
    onSelectSelfDestruct: (GhostSelfDestructDuration) -> Unit,
    onCreateIsolatedIdentity: () -> Unit,
    onToggleGhostShield: (Boolean) -> Unit,
    onToggleSiteShield: () -> Unit,
    onRefreshFilterLists: () -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onToggleAutoLockBackground: (Boolean) -> Unit,
    onToggleFlagSecure: (Boolean) -> Unit,
    onToggleHideRecents: (Boolean) -> Unit,
    onSavePin: (String) -> Result<Unit>,
    onClearPin: () -> Unit,
    onOpenGhostDownload: (GhostDownloadEntry) -> Unit,
    onExportGhostDownload: (GhostDownloadEntry, Uri) -> Unit = { _, _ -> },
    onPromoteGhostDownloadToPrivateStorage: (GhostDownloadEntry) -> Unit,
    onDeleteGhostDownload: (String) -> Unit,
    onOpenPrivateStorage: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var showPinDialog by remember { mutableStateOf(false) }
    var pendingExportGhostEntry by remember { mutableStateOf<GhostDownloadEntry?>(null) }
    val exportGhostDownloadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val entry = pendingExportGhostEntry
        pendingExportGhostEntry = null
        if (uri != null && entry != null) {
            onExportGhostDownload(entry, uri)
        }
    }

    Scaffold(
        containerColor = VeyraPrivateBackground,
        topBar = {
            VeyraTopBar(
                title = "VEYRA Ghost Mode",
                subtitle = if (session.isActive) {
                    "Active • ${formatGhostCountdown(session.remainingSeconds, securityConfig.selfDestructDuration)}"
                } else {
                    "Isolated privacy engine"
                },
                onBack = onBack
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(VeyraPrivateBackground, VeyraPrivateSurface.copy(alpha = 0.7f), VeyraPrivateBackground)
                    )
                )
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. GHOST SESSION STATUS + GHOST PANIC
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = VeyraPrivateSurface,
                    border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = VeyraPrivateAccent.copy(alpha = 0.18f),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = VeyraPrivateAccent
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (session.isActive) "Ghost Session Active" else "Ghost Mode Ready",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = VeyraPrivateOnSurface
                                )
                                Text(
                                    text = if (session.isActive) {
                                        "${session.identities.size} isolated identit${if (session.identities.size == 1) "y" else "ies"} • ${session.tempDownloads.size} temp downloads"
                                    } else {
                                        "Zero history, isolated cookies, encrypted temp vault"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VeyraPrivateOnSurfaceVariant
                                )
                            }
                            Switch(
                                checked = session.isActive,
                                onCheckedChange = onToggleGhostMode,
                                modifier = Modifier.testTag("ghost_center_mode_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (session.isActive) {
                                OutlinedButton(
                                    onClick = onLockGhostNow,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("ghost_lock_now_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.6f))
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = VeyraPrivateAccent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Lock Now", color = VeyraPrivateAccent)
                                }
                            }
                            Button(
                                onClick = onExecuteGhostPanic,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("ghost_panic_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VeyraErrorRed,
                                    contentColor = VeyraPrivateBackground
                                )
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ghost Panic", fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(
                            text = "Ghost Panic destroys temporary Ghost tabs, cookies, downloads & session keys immediately. Permanent VEYRA Private Storage is NEVER touched.",
                            style = MaterialTheme.typography.labelSmall,
                            color = VeyraPrivateOnSurfaceVariant
                        )
                    }
                }
            }

            // 2. GHOST SHIELD — REAL TRACKER PROTECTION
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = VeyraPrivateSurface,
                    border = BorderStroke(1.dp, VeyraElectricCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = VeyraElectricCyan)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ghost Shield • Tracker Protection",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = VeyraPrivateOnSurface
                                )
                                Text(
                                    text = "${shield.filterListRuleCount} active rules • ${shield.filterListSourceLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VeyraPrivateOnSurfaceVariant
                                )
                            }
                            Switch(
                                checked = shield.enabled,
                                onCheckedChange = onToggleGhostShield,
                                modifier = Modifier.testTag("ghost_shield_master_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VeyraPrivateSurfaceHigh,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = shield.sessionTrackersBlocked.toString(),
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        color = VeyraElectricCyan,
                                        modifier = Modifier.testTag("ghost_shield_blocked_count")
                                    )
                                    Text(
                                        text = "Blocked this session",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VeyraPrivateOnSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VeyraPrivateSurfaceHigh,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = if (!shield.enabled) "Paused" else if (shield.isSiteShieldPaused) "Site Paused" else "Active",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (shield.enabled && !shield.isSiteShieldPaused) VeyraSuccessGreen else VeyraErrorRed
                                    )
                                    Text(
                                        text = shield.lastBlockedTrackerDomain?.let { "Last: $it" } ?: "Real-time status",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VeyraPrivateOnSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (shield.activeSiteHost.isNotBlank()) {
                                OutlinedButton(
                                    onClick = onToggleSiteShield,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ghost_shield_site_toggle"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, VeyraPrivateBorder)
                                ) {
                                    Text(
                                        text = if (shield.isSiteShieldPaused) "Resume ${shield.activeSiteHost}" else "Pause ${shield.activeSiteHost}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = VeyraPrivateOnSurface
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onRefreshFilterLists,
                                enabled = !shield.isUpdatingLists,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ghost_shield_refresh_lists"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, VeyraElectricCyan.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = VeyraElectricCyan, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (shield.isUpdatingLists) "Updating..." else "Update Lists",
                                    color = VeyraElectricCyan
                                )
                            }
                        }

                        Text(
                            text = shield.honestCoverageNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = VeyraPrivateOnSurfaceVariant
                        )
                    }
                }
            }

            // 3. SELF-DESTRUCT SESSION TIMER
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = VeyraPrivateSurface,
                    border = BorderStroke(1.dp, VeyraPrivateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Timer, contentDescription = null, tint = VeyraPrivateAccent)
                            Text(
                                text = "Self-Destruct Session Timer",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = VeyraPrivateOnSurface
                            )
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(GhostSelfDestructDuration.entries) { option ->
                                val selected = securityConfig.selfDestructDuration == option
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectSelfDestruct(option) },
                                    label = { Text(option.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = VeyraPrivateAccent.copy(alpha = 0.25f),
                                        selectedLabelColor = VeyraPrivateOnSurface,
                                        labelColor = VeyraPrivateOnSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("ghost_timer_${option.minutes}")
                                )
                            }
                        }
                        Text(
                            text = "Backed by WorkManager cleanup so expired temporary Ghost data is wiped even if the app is closed or backgrounded.",
                            style = MaterialTheme.typography.labelSmall,
                            color = VeyraPrivateOnSurfaceVariant
                        )
                    }
                }
            }

            // 4. GHOST IDENTITY — ISOLATED MULTI-ACCOUNT SESSIONS
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = VeyraPrivateSurface,
                    border = BorderStroke(1.dp, VeyraPrivateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ghost Identities (Container Isolation)",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = VeyraPrivateOnSurface
                                )
                                Text(
                                    text = "Each identity uses a separate GeckoView session contextId so you can sign into multiple accounts on the same site simultaneously.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VeyraPrivateOnSurfaceVariant
                                )
                            }
                        }
                        if (session.identities.isNotEmpty()) {
                            session.identities.forEach { id ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = VeyraPrivateSurfaceHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = id.displayName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = VeyraPrivateOnSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Isolated Context",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VeyraElectricCyan
                                        )
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = onCreateIsolatedIdentity,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ghost_new_identity_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VeyraElectricCyan.copy(alpha = 0.55f))
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, tint = VeyraElectricCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open New Isolated Ghost Identity Tab", color = VeyraElectricCyan)
                        }
                    }
                }
            }

            // 5. GHOST LOCK & DISPLAY PROTECTION
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = VeyraPrivateSurface,
                    border = BorderStroke(1.dp, VeyraPrivateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Ghost Lock & Display Protection",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = VeyraPrivateOnSurface
                        )
                        GhostToggleRow("Biometric Lock (BiometricPrompt)", securityConfig.biometricLockEnabled, "ghost_cfg_biometric", onToggleBiometricLock)
                        GhostToggleRow("Auto-Lock When App Enters Background", securityConfig.autoLockOnBackground, "ghost_cfg_bg_lock", onToggleAutoLockBackground)
                        GhostToggleRow("FLAG_SECURE Screenshot Protection", securityConfig.flagSecureEnabled, "ghost_cfg_flag_secure", onToggleFlagSecure)
                        GhostToggleRow("Hide From Android Recent Apps", securityConfig.hideFromRecents, "ghost_cfg_hide_recents", onToggleHideRecents)

                        OutlinedButton(
                            onClick = { showPinDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ghost_pin_manage_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.55f))
                        ) {
                            Icon(Icons.Default.Pin, contentDescription = null, tint = VeyraPrivateAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (securityConfig.pinConfigured) "Update or Remove VEYRA PIN" else "Set Optional VEYRA PIN",
                                color = VeyraPrivateAccent
                            )
                        }
                    }
                }
            }

            // 6. GHOST DOWNLOAD VAULT (TEMPORARY)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Download, contentDescription = null, tint = VeyraPrivateAccent)
                        Text(
                            text = "Ghost Download Vault (Temporary)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = VeyraPrivateOnSurface
                        )
                    }
                    Text(
                        text = "${session.tempDownloads.size} files",
                        style = MaterialTheme.typography.labelMedium,
                        color = VeyraPrivateOnSurfaceVariant
                    )
                }
            }

            if (session.tempDownloads.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VeyraPrivateSurface,
                        border = BorderStroke(1.dp, VeyraPrivateBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No temporary Ghost downloads in this session. Downloads made inside Ghost Mode are AES-256-GCM encrypted here and deleted when the session ends unless you save them permanently.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VeyraPrivateOnSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(session.tempDownloads, key = { it.id }) { entry ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VeyraPrivateSurface,
                        border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.fileName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = VeyraPrivateOnSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatStorageBytes(entry.plaintextSizeBytes)} • Temporary encrypted • ${entry.sourceHost.ifBlank { "Ghost" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VeyraPrivateOnSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { onOpenGhostDownload(entry) },
                                    modifier = Modifier.testTag("ghost_download_open_${entry.id}")
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = "Open encrypted download", tint = VeyraElectricCyan)
                                }
                                IconButton(
                                    onClick = {
                                        pendingExportGhostEntry = entry
                                        exportGhostDownloadLauncher.launch(entry.fileName)
                                    },
                                    modifier = Modifier.testTag("ghost_download_export_${entry.id}")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = "Export encrypted download", tint = VeyraPrivateAccent)
                                }
                                IconButton(onClick = { onDeleteGhostDownload(entry.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete temporary download", tint = VeyraErrorRed)
                                }
                            }
                            Button(
                                onClick = { onPromoteGhostDownloadToPrivateStorage(entry) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ghost_download_promote_${entry.id}"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VeyraElectricCyan.copy(alpha = 0.18f),
                                    contentColor = VeyraElectricCyan
                                )
                            ) {
                                Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save Permanently to VEYRA Private Storage")
                            }
                        }
                    }
                }
            }

            // 7. PERMANENT VEYRA PRIVATE STORAGE BRIDGE CARD
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = VeyraPrivateSurfaceHigh,
                    border = BorderStroke(1.dp, VeyraElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = VeyraElectricCyan)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "VEYRA PRIVATE STORAGE",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = VeyraPrivateOnSurface
                                )
                                Text(
                                    text = "${privateStorageUsage.totalFileCount} permanent encrypted files • ${formatStorageBytes(privateStorageUsage.totalUsedBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VeyraPrivateOnSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "Completely separate from temporary Ghost sessions. Permanently saved files remain encrypted across restarts, updates, and Ghost Panic, and integrate with the Android Files app.",
                            style = MaterialTheme.typography.labelSmall,
                            color = VeyraPrivateOnSurfaceVariant
                        )
                        Button(
                            onClick = onOpenPrivateStorage,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ghost_open_private_storage_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VeyraElectricCyan,
                                contentColor = VeyraPrivateBackground
                            )
                        ) {
                            Text("Open VEYRA Private Storage", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        GhostPinSetupDialog(
            hasExistingPin = securityConfig.pinConfigured,
            onSavePin = onSavePin,
            onClearPin = onClearPin,
            onDismiss = { showPinDialog = false }
        )
    }
}

@Composable
private fun GhostToggleRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = VeyraPrivateOnSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

internal fun formatGhostCountdown(remainingSeconds: Long, duration: GhostSelfDestructDuration): String {
    if (duration == GhostSelfDestructDuration.MANUAL) return "Manual expiry"
    val mins = remainingSeconds / 60L
    val secs = remainingSeconds % 60L
    return String.format("Auto-destruct in %02d:%02d", mins, secs)
}

internal fun formatStorageBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}
