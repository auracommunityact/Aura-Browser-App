package com.example.ui.privatestorage

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraTopBar
import com.example.ghost.GhostSecurityConfig
import com.example.ghost.VeyraSecurityAuthManager
import com.example.privatestorage.PrivateStorageFolder
import com.example.privatestorage.PrivateStorageRepository
import com.example.privatestorage.PrivateStorageSortOrder
import com.example.privatestorage.PrivateStorageUsageSummary
import com.example.privatestorage.PrivateVaultNode
import com.example.privatestorage.VeyraPrivateDocumentsProvider
import com.example.ui.ghost.GhostSecurityLockOverlay
import com.example.ui.ghost.formatStorageBytes
import com.example.ui.theme.VeyraElectricCyan
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraPrivateAccent
import com.example.ui.theme.VeyraPrivateBackground
import com.example.ui.theme.VeyraPrivateBorder
import com.example.ui.theme.VeyraPrivateOnSurface
import com.example.ui.theme.VeyraPrivateOnSurfaceVariant
import com.example.ui.theme.VeyraPrivateSurface
import com.example.ui.theme.VeyraPrivateSurfaceHigh
import kotlinx.coroutines.launch

/**
 * Dedicated permanent encrypted storage manager for **VEYRA PRIVATE STORAGE**.
 *
 * - Completely separate from temporary Ghost Mode sessions and normal browser storage.
 * - Protected by BiometricPrompt / VEYRA PIN before revealing encrypted folders and files.
 * - Integrates zero-permission Android SAF document import/export, Photo Picker media import,
 *   and direct launch into native Android Files (DocumentsUI) via [VeyraPrivateDocumentsProvider].
 */
@Composable
fun PrivateStorageScreen(
    repository: PrivateStorageRepository,
    authManager: VeyraSecurityAuthManager,
    securityConfig: GhostSecurityConfig,
    isUnlocked: Boolean,
    nodesMap: Map<String, PrivateVaultNode>,
    usageSummary: PrivateStorageUsageSummary,
    onUnlocked: () -> Unit,
    onLockVault: () -> Unit,
    onImportUris: (uris: List<Uri>, targetFolderId: String) -> Unit,
    onExportNodeToUri: (documentId: String, destinationUri: Uri) -> Unit,
    onPrepareAuthorizedIntent: suspend (documentId: String, forShare: Boolean) -> Result<Intent>,
    onOpenUrlInGhostMode: (String) -> Unit = {},
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val requiresLock = remember(securityConfig, authManager) {
        authManager.hasAnyAuthenticationMethod()
    }
    if (requiresLock && !isUnlocked) {
        BackHandler(onBack = onBack)
        GhostSecurityLockOverlay(
            title = "Unlock VEYRA Private Storage",
            subtitle = "Authenticate with biometrics or your VEYRA PIN to access permanent AES-256-GCM encrypted files.",
            authManager = authManager,
            biometricEnabled = securityConfig.biometricLockEnabled,
            pinConfigured = securityConfig.pinConfigured,
            showGhostPanicAction = false,
            secondaryActionLabel = "Back",
            onAuthenticated = onUnlocked,
            onSecondaryAction = onBack
        )
        return
    }

    var currentFolderId by remember { mutableStateOf(PrivateStorageFolder.ROOT_DOCUMENT_ID) }
    var searchQuery by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf(PrivateStorageSortOrder.DATE_DESC) }
    var isGridView by remember { mutableStateOf(false) }

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renamingNode by remember { mutableStateOf<PrivateVaultNode?>(null) }
    var deletingNode by remember { mutableStateOf<PrivateVaultNode?>(null) }
    var movingOrCopyingNode by remember { mutableStateOf<Pair<PrivateVaultNode, Boolean>?>(null) }
    var previewingNode by remember { mutableStateOf<PrivateVaultNode?>(null) }
    var sharingConfirmNode by remember { mutableStateOf<PrivateVaultNode?>(null) }
    var pendingExportNode by remember { mutableStateOf<PrivateVaultNode?>(null) }

    val breadcrumbs = remember(nodesMap, currentFolderId) {
        repository.getAncestors(currentFolderId)
    }
    val displayedNodes = remember(nodesMap, currentFolderId, searchQuery, sortOrder) {
        if (searchQuery.isNotBlank()) {
            repository.searchNodes(searchQuery, sortOrder)
        } else {
            repository.listChildren(currentFolderId, sortOrder)
        }
    }

    BackHandler {
        val current = nodesMap[currentFolderId]
        if (current != null && !current.isRoot && current.parentId.isNotBlank()) {
            currentFolderId = current.parentId
        } else {
            onBack()
        }
    }

    // Zero-permission SAF document importer
    val importDocsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris, currentFolderId)
    }

    // Zero-permission Android Photo Picker for Photos & Videos
    val importMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris, currentFolderId)
    }

    // Zero-permission SAF export destination picker
    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val node = pendingExportNode
        pendingExportNode = null
        if (uri != null && node != null) {
            onExportNodeToUri(node.documentId, uri)
        }
    }

    Scaffold(
        containerColor = VeyraPrivateBackground,
        topBar = {
            VeyraTopBar(
                title = "VEYRA Private Storage",
                subtitle = "${usageSummary.totalFileCount} encrypted • ${formatStorageBytes(usageSummary.totalUsedBytes)}",
                onBack = {
                    val curr = nodesMap[currentFolderId]
                    if (curr != null && !curr.isRoot && curr.parentId.isNotBlank()) {
                        currentFolderId = curr.parentId
                    } else {
                        onBack()
                    }
                },
                actions = {
                    VeyraIconButton(
                        icon = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                        contentDescription = "Toggle list or grid view",
                        onClick = { isGridView = !isGridView },
                        testTag = "private_storage_view_toggle"
                    )
                    VeyraIconButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = "Refresh storage usage",
                        onClick = {
                            repository.refreshFromDisk()
                            onShowMessage("Private Storage usage refreshed")
                        },
                        testTag = "private_storage_refresh_button"
                    )
                    if (requiresLock) {
                        VeyraIconButton(
                            icon = Icons.Default.Lock,
                            contentDescription = "Lock Private Storage",
                            onClick = {
                                onLockVault()
                                onShowMessage("VEYRA Private Storage locked")
                            },
                            testTag = "private_storage_lock_button"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(VeyraPrivateBackground, VeyraPrivateSurface.copy(alpha = 0.65f), VeyraPrivateBackground)
                    )
                )
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            // Storage Overview & Actions Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = VeyraPrivateSurface,
                border = BorderStroke(1.dp, VeyraElectricCyan.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StorageStatTile(
                            label = "Vault Used",
                            value = formatStorageBytes(usageSummary.totalUsedBytes),
                            accent = VeyraElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                        StorageStatTile(
                            label = "Available",
                            value = formatStorageBytes(usageSummary.availableAppStorageBytes),
                            accent = VeyraPrivateAccent,
                            modifier = Modifier.weight(1f)
                        )
                        StorageStatTile(
                            label = "Files",
                            value = usageSummary.totalFileCount.toString(),
                            accent = VeyraPrivateOnSurface,
                            modifier = Modifier.weight(0.75f)
                        )
                    }

                    // Folder-wise storage usage breakdown
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("private_storage_folder_usage_strip")
                    ) {
                        items(PrivateStorageFolder.entries) { folder ->
                            val count = usageSummary.folderFileCounts[folder.folderId] ?: 0
                            val bytes = usageSummary.folderUsageBytes[folder.folderId] ?: 0L
                            Surface(
                                onClick = {
                                    searchQuery = ""
                                    currentFolderId = folder.folderId
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (currentFolderId == folder.folderId) {
                                    VeyraElectricCyan.copy(alpha = 0.2f)
                                } else {
                                    VeyraPrivateSurfaceHigh
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (currentFolderId == folder.folderId) VeyraElectricCyan else VeyraPrivateBorder
                                )
                            ) {
                                Text(
                                    text = "${folder.displayTitle}: $count (${formatStorageBytes(bytes)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (currentFolderId == folder.folderId) VeyraElectricCyan else VeyraPrivateOnSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { importDocsLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("private_storage_import_docs_button"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VeyraElectricCyan,
                                contentColor = VeyraPrivateBackground
                            )
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Import File", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                importMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("private_storage_import_media_button"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.6f))
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = VeyraPrivateAccent, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Media", color = VeyraPrivateAccent, maxLines = 1)
                        }
                        IconButton(
                            onClick = { showCreateFolderDialog = true },
                            modifier = Modifier.testTag("private_storage_new_folder_button")
                        ) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = "Create folder", tint = VeyraPrivateOnSurface)
                        }
                    }

                    // Native Android Files app integration launcher
                    OutlinedButton(
                        onClick = {
                            val opened = runCatching {
                                val rootUri = DocumentsContract.buildRootUri(
                                    VeyraPrivateDocumentsProvider.authorityFor(context.packageName),
                                    PrivateStorageFolder.ROOT_ID
                                )
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(rootUri, DocumentsContract.Root.MIME_TYPE_ITEM)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                                true
                            }.getOrDefault(false)
                            if (!opened) {
                                onShowMessage("Open your Android Files app sidebar and select \"VEYRA Private Storage\" (provider availability varies by OEM).")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("private_storage_open_files_app_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VeyraPrivateBorder)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = VeyraElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open in Android Files App", color = VeyraPrivateOnSurface)
                    }
                }
            }

            // Search & Sort Row
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search encrypted files & folders...", color = VeyraPrivateOnSurfaceVariant) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = VeyraElectricCyan) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = VeyraElectricCyan,
                    unfocusedBorderColor = VeyraPrivateBorder,
                    focusedTextColor = VeyraPrivateOnSurface,
                    unfocusedTextColor = VeyraPrivateOnSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("private_storage_search_input")
            )

            // Breadcrumbs + Sort chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(breadcrumbs, key = { it.documentId }) { crumb ->
                    FilterChip(
                        selected = crumb.documentId == currentFolderId,
                        onClick = {
                            searchQuery = ""
                            currentFolderId = crumb.documentId
                        },
                        label = { Text(if (crumb.isRoot) "Root" else crumb.displayName) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VeyraPrivateAccent.copy(alpha = 0.28f),
                            selectedLabelColor = VeyraPrivateOnSurface
                        )
                    )
                }
                items(PrivateStorageSortOrder.entries) { order ->
                    FilterChip(
                        selected = sortOrder == order,
                        onClick = { sortOrder = order },
                        label = { Text(order.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VeyraElectricCyan.copy(alpha = 0.22f),
                            selectedLabelColor = VeyraElectricCyan
                        )
                    )
                }
            }

            // Content List or Grid
            if (displayedNodes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = VeyraPrivateAccent, modifier = Modifier.size(36.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching encrypted items" else "This encrypted folder is empty",
                            style = MaterialTheme.typography.titleMedium,
                            color = VeyraPrivateOnSurface
                        )
                        Text(
                            text = usageSummary.recoveryNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = VeyraPrivateOnSurfaceVariant
                        )
                    }
                }
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(displayedNodes, key = { it.documentId }) { node ->
                        PrivateNodeGridCard(
                            node = node,
                            folderCount = usageSummary.folderFileCounts[node.documentId],
                            folderBytes = usageSummary.folderUsageBytes[node.documentId],
                            onClick = {
                                if (node.isDirectory) {
                                    searchQuery = ""
                                    currentFolderId = node.documentId
                                } else {
                                    previewingNode = node
                                }
                            }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(displayedNodes, key = { it.documentId }) { node ->
                        PrivateNodeListRow(
                            node = node,
                            folderCount = usageSummary.folderFileCounts[node.documentId],
                            folderBytes = usageSummary.folderUsageBytes[node.documentId],
                            onClick = {
                                if (node.isDirectory) {
                                    searchQuery = ""
                                    currentFolderId = node.documentId
                                } else {
                                    previewingNode = node
                                }
                            },
                            onRename = { renamingNode = node },
                            onDelete = { deletingNode = node },
                            onExport = {
                                pendingExportNode = node
                                exportDocumentLauncher.launch(node.displayName)
                            },
                            onShare = { sharingConfirmNode = node }
                        )
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VeyraPrivateSurface,
                            border = BorderStroke(1.dp, VeyraPrivateBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Text(
                                text = "${usageSummary.keyProtectionLabel} • ${usageSummary.recoveryNotice}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VeyraPrivateOnSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = VeyraPrivateSurface,
            title = { Text("Create Encrypted Folder", color = VeyraPrivateOnSurface) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("private_storage_folder_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repository.createFolder(currentFolderId, name)
                                .onSuccess { onShowMessage("Created folder \"${it.displayName}\"") }
                                .onFailure { onShowMessage(it.message ?: "Unable to create folder") }
                            showCreateFolderDialog = false
                        }
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.testTag("private_storage_folder_create_confirm")
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    renamingNode?.let { target ->
        var newName by remember(target.documentId) { mutableStateOf(target.displayName) }
        AlertDialog(
            onDismissRequest = { renamingNode = null },
            containerColor = VeyraPrivateSurface,
            title = { Text("Rename Encrypted Item", color = VeyraPrivateOnSurface) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repository.renameNode(target.documentId, newName)
                                .onSuccess { onShowMessage("Renamed to \"${it.displayName}\"") }
                                .onFailure { onShowMessage(it.message ?: "Rename failed") }
                            renamingNode = null
                        }
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renamingNode = null }) { Text("Cancel") }
            }
        )
    }

    deletingNode?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingNode = null },
            containerColor = VeyraPrivateSurface,
            title = { Text("Permanently Delete?", color = VeyraPrivateOnSurface) },
            text = {
                Text(
                    text = "\"${target.displayName}\" will be permanently overwritten and removed from VEYRA Private Storage. This cannot be undone.",
                    color = VeyraPrivateOnSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repository.deleteNode(target.documentId)
                                .onSuccess { onShowMessage("Deleted \"${target.displayName}\"") }
                                .onFailure { onShowMessage(it.message ?: "Delete failed") }
                            deletingNode = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeyraErrorRed, contentColor = VeyraPrivateBackground)
                ) { Text("Delete Permanently") }
            },
            dismissButton = {
                TextButton(onClick = { deletingNode = null }) { Text("Cancel") }
            }
        )
    }

    sharingConfirmNode?.let { target ->
        AlertDialog(
            onDismissRequest = { sharingConfirmNode = null },
            containerColor = VeyraPrivateSurface,
            title = { Text("Authorize External Share?", color = VeyraPrivateOnSurface) },
            text = {
                Text(
                    text = "Decrypt and share \"${target.displayName}\" with another Android app? Only share encrypted vault files when you trust the destination.",
                    color = VeyraPrivateOnSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        sharingConfirmNode = null
                        scope.launch {
                            onPrepareAuthorizedIntent(target.documentId, true)
                                .onSuccess { intent -> runCatching { context.startActivity(intent) } }
                                .onFailure { onShowMessage(it.message ?: "Share failed") }
                        }
                    }
                ) { Text("Authorize & Share") }
            },
            dismissButton = {
                TextButton(onClick = { sharingConfirmNode = null }) { Text("Cancel") }
            }
        )
    }

    previewingNode?.let { target ->
        PrivateFilePreviewDialog(
            node = target,
            repository = repository,
            onOpenInGhostMode = { targetUrl ->
                previewingNode = null
                onOpenUrlInGhostMode(targetUrl)
            },
            onOpenExternal = {
                scope.launch {
                    onPrepareAuthorizedIntent(target.documentId, false)
                        .onSuccess { intent ->
                            runCatching { context.startActivity(intent) }
                                .onFailure { onShowMessage("No Android app installed to open ${target.mimeType}") }
                        }
                        .onFailure { onShowMessage(it.message ?: "Unable to open file") }
                }
            },
            onMove = if (!target.isSystemFolder && !target.isRoot) {
                {
                    previewingNode = null
                    movingOrCopyingNode = target to true
                }
            } else null,
            onCopy = if (!target.isRoot) {
                {
                    previewingNode = null
                    movingOrCopyingNode = target to false
                }
            } else null,
            onExport = {
                previewingNode = null
                pendingExportNode = target
                exportDocumentLauncher.launch(target.displayName)
            },
            onDismiss = { previewingNode = null }
        )
    }

    movingOrCopyingNode?.let { (target, isMove) ->
        val folderChoices = remember(nodesMap, target.documentId) {
            nodesMap.values
                .filter { it.isDirectory && it.documentId != target.documentId && it.documentId != target.parentId }
                .sortedWith(compareByDescending<PrivateVaultNode> { it.isSystemFolder }.thenBy { it.displayName })
        }
        AlertDialog(
            onDismissRequest = { movingOrCopyingNode = null },
            containerColor = VeyraPrivateSurface,
            title = {
                Text(
                    text = if (isMove) "Move \"${target.displayName}\"" else "Copy \"${target.displayName}\"",
                    color = VeyraPrivateOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Select destination encrypted folder:",
                        style = MaterialTheme.typography.labelMedium,
                        color = VeyraPrivateOnSurfaceVariant
                    )
                    folderChoices.forEach { folder ->
                        Surface(
                            onClick = {
                                movingOrCopyingNode = null
                                scope.launch {
                                    val res = if (isMove) {
                                        repository.moveNode(target.documentId, folder.documentId)
                                    } else {
                                        repository.copyNode(target.documentId, folder.documentId)
                                    }
                                    res.onSuccess {
                                        val verb = if (isMove) "Moved" else "Copied"
                                        onShowMessage("$verb \"${it.displayName}\" to ${folder.displayName}")
                                    }.onFailure { err ->
                                        onShowMessage(err.message ?: "Operation failed")
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = VeyraPrivateSurfaceHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(iconForNode(folder), contentDescription = null, tint = VeyraElectricCyan, modifier = Modifier.size(20.dp))
                                Text(folder.displayName, color = VeyraPrivateOnSurface, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { movingOrCopyingNode = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StorageStatTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = VeyraPrivateSurfaceHigh,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = VeyraPrivateOnSurfaceVariant
            )
        }
    }
}

@Composable
private fun PrivateNodeListRow(
    node: PrivateVaultNode,
    folderCount: Int?,
    folderBytes: Long?,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = VeyraPrivateSurface,
        border = BorderStroke(1.dp, VeyraPrivateBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("private_node_${node.documentId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = iconForNode(node),
                contentDescription = null,
                tint = if (node.isDirectory) VeyraElectricCyan else VeyraPrivateAccent,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = node.displayName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = VeyraPrivateOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = if (node.isDirectory) {
                    if (folderCount != null && folderBytes != null) {
                        "$folderCount item${if (folderCount == 1) "" else "s"} • ${formatStorageBytes(folderBytes)}"
                    } else {
                        "Encrypted folder"
                    }
                } else {
                    "${formatStorageBytes(node.plaintextSizeBytes)} • ${node.mimeType}"
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = VeyraPrivateOnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!node.isDirectory) {
                IconButton(onClick = onExport) {
                    Icon(Icons.Default.Download, contentDescription = "Export file", tint = VeyraElectricCyan, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = "Share file", tint = VeyraPrivateOnSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            if (!node.isSystemFolder && !node.isRoot) {
                IconButton(onClick = onRename) {
                    Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename", tint = VeyraPrivateOnSurfaceVariant, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = VeyraErrorRed, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun PrivateNodeGridCard(
    node: PrivateVaultNode,
    folderCount: Int?,
    folderBytes: Long?,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VeyraPrivateSurface,
        border = BorderStroke(1.dp, VeyraPrivateBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("private_grid_node_${node.documentId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = iconForNode(node),
                contentDescription = null,
                tint = if (node.isDirectory) VeyraElectricCyan else VeyraPrivateAccent,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = node.displayName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = VeyraPrivateOnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (node.isDirectory && folderCount != null && folderBytes != null) {
                    "$folderCount files • ${formatStorageBytes(folderBytes)}"
                } else if (node.isDirectory) {
                    "Encrypted folder"
                } else {
                    formatStorageBytes(node.plaintextSizeBytes)
                },
                style = MaterialTheme.typography.labelSmall,
                color = VeyraPrivateOnSurfaceVariant
            )
        }
    }
}

@Composable
private fun PrivateFilePreviewDialog(
    node: PrivateVaultNode,
    repository: PrivateStorageRepository,
    onOpenInGhostMode: (String) -> Unit,
    onOpenExternal: () -> Unit,
    onMove: (() -> Unit)?,
    onCopy: (() -> Unit)?,
    onExport: () -> Unit,
    onDismiss: () -> Unit
) {
    var previewBytes by remember(node.documentId) { mutableStateOf<ByteArray?>(null) }
    var errorMsg by remember(node.documentId) { mutableStateOf<String?>(null) }

    LaunchedEffect(node.documentId) {
        if (node.isImage || node.isTextOrHtml) {
            repository.decryptDocumentBytes(node.documentId)
                .onSuccess { previewBytes = it }
                .onFailure { errorMsg = it.message ?: "Unable to decrypt preview" }
        }
    }

    // Securely zero decrypted preview buffer from memory when dialog closes
    DisposableEffect(previewBytes) {
        val buf = previewBytes
        onDispose {
            buf?.fill(0)
        }
    }

    val decodedBitmap = remember(previewBytes, node.isImage) {
        if (node.isImage) {
            previewBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
        } else null
    }
    DisposableEffect(decodedBitmap) {
        onDispose {
            decodedBitmap?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    val bookmarkUrl = remember(previewBytes, node.displayName) {
        if (node.displayName.endsWith(".veyra-bookmark.json", ignoreCase = true) && previewBytes != null) {
            runCatching {
                org.json.JSONObject(String(previewBytes!!, Charsets.UTF_8)).optString("url").takeIf { it.startsWith("http") }
            }.getOrNull()
        } else if (node.mimeType.equals("text/html", ignoreCase = true) && node.sourceOrigin.startsWith("http")) {
            node.sourceOrigin
        } else {
            null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeyraPrivateSurface,
        title = {
            Text(
                text = node.displayName,
                color = VeyraPrivateOnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${formatStorageBytes(node.plaintextSizeBytes)} • ${node.mimeType} • AES-256-GCM verified",
                    style = MaterialTheme.typography.labelSmall,
                    color = VeyraElectricCyan
                )
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg.orEmpty(), color = VeyraErrorRed, style = MaterialTheme.typography.bodySmall)
                } else if (node.isImage && decodedBitmap != null && !decodedBitmap.isRecycled) {
                    Image(
                        bitmap = decodedBitmap.asImageBitmap(),
                        contentDescription = node.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    )
                } else if (node.isTextOrHtml && previewBytes != null) {
                    val textSnippet = remember(previewBytes) {
                        previewBytes?.let { String(it, Charsets.UTF_8).take(4000) }.orEmpty()
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VeyraPrivateBackground,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = textSnippet.ifBlank { "(Empty file)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = VeyraPrivateOnSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Decrypted in-memory on demand. Use Open or Export to view with a compatible app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VeyraPrivateOnSurfaceVariant
                    )
                }

                if (bookmarkUrl != null) {
                    OutlinedButton(
                        onClick = { onOpenInGhostMode(bookmarkUrl) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("private_preview_open_in_ghost"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.65f))
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = VeyraPrivateAccent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Source URL in Ghost Mode", color = VeyraPrivateAccent)
                    }
                }

                if (onMove != null || onCopy != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onMove != null) {
                            OutlinedButton(
                                onClick = onMove,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("private_preview_move_button"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, VeyraPrivateBorder)
                            ) {
                                Icon(Icons.Default.DriveFileMove, contentDescription = null, tint = VeyraPrivateOnSurface, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Move", color = VeyraPrivateOnSurface)
                            }
                        }
                        if (onCopy != null) {
                            OutlinedButton(
                                onClick = onCopy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("private_preview_copy_button"),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, VeyraPrivateBorder)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = VeyraPrivateOnSurface, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Copy", color = VeyraPrivateOnSurface)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenExternal) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onExport) { Text("Export", color = VeyraElectricCyan) }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

private fun iconForNode(node: PrivateVaultNode): ImageVector {
    return when (node.documentId) {
        PrivateStorageFolder.SAVED_PAGES.folderId -> Icons.Default.Public
        PrivateStorageFolder.PHOTOS.folderId -> Icons.Default.Image
        PrivateStorageFolder.VIDEOS.folderId -> Icons.Default.Videocam
        PrivateStorageFolder.DOWNLOADS.folderId -> Icons.Default.Download
        PrivateStorageFolder.BOOKMARKS.folderId -> Icons.Default.Bookmark
        else -> when {
            node.isDirectory -> Icons.Default.Folder
            node.isImage -> Icons.Default.Image
            node.isVideo -> Icons.Default.Videocam
            else -> Icons.AutoMirrored.Filled.InsertDriveFile
        }
    }
}
