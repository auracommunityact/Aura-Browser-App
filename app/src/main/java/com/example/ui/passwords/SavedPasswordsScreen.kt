package com.example.ui.passwords

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.designsystem.VeyraIconButton
import com.example.designsystem.VeyraTopBar
import com.example.ghost.GhostSecurityConfig
import com.example.ghost.VeyraSecurityAuthManager
import com.example.passwords.PasswordGenerator
import com.example.passwords.SavedPasswordEntry
import com.example.passwords.SensitiveClipboardHelper
import com.example.ui.ghost.GhostPinSetupDialog
import com.example.ui.ghost.GhostSecurityLockOverlay
import com.example.ui.ghost.SecurityReauthConfirmDialog
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraErrorRed

/**
 * Biometric-protected on-device Saved Passwords Vault.
 *
 * Security behavior:
 * - Gated by [GhostSecurityLockOverlay] (`BiometricPrompt` + optional VEYRA PIN fallback)
 *   whenever [GhostSecurityConfig.savedPasswordsLockEnabled] is on and a lock method exists.
 * - Passwords are masked by default and only revealed per-item when explicitly tapped.
 * - Disabling biometric lock requires confirming identity first.
 * - Copied passwords use Android 13+ `EXTRA_IS_SENSITIVE` and auto-clear after 30 seconds.
 * - Never prints plaintext passwords in toast messages or logs.
 */
@Composable
fun SavedPasswordsScreen(
    authManager: VeyraSecurityAuthManager,
    securityConfig: GhostSecurityConfig,
    isUnlocked: Boolean,
    entries: List<SavedPasswordEntry>,
    onUnlocked: () -> Unit,
    onLockNow: () -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit,
    onSaveEntry: (SavedPasswordEntry) -> Result<SavedPasswordEntry>,
    onDeleteEntry: (String) -> Result<Unit>,
    onSavePin: (String) -> Result<Unit>,
    onClearPin: () -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val requiresLock = remember(securityConfig, authManager) {
        authManager.isSavedPasswordsLockRequired()
    }

    if (requiresLock && !isUnlocked) {
        BackHandler(onBack = onBack)
        GhostSecurityLockOverlay(
            title = stringResource(R.string.saved_passwords_lock_title),
            subtitle = stringResource(R.string.saved_passwords_lock_subtitle),
            authManager = authManager,
            biometricEnabled = securityConfig.savedPasswordsLockEnabled,
            pinConfigured = securityConfig.pinConfigured,
            showGhostPanicAction = false,
            secondaryActionLabel = stringResource(R.string.saved_passwords_back_action),
            onAuthenticated = onUnlocked,
            onSecondaryAction = onBack
        )
        return
    }

    BackHandler(onBack = onBack)

    var searchQuery by remember { mutableStateOf("") }
    var revealedEntryIds by remember { mutableStateOf(setOf<String>()) }
    var editingEntry by remember { mutableStateOf<SavedPasswordEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDeleteEntry by remember { mutableStateOf<SavedPasswordEntry?>(null) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showDisableLockReauth by remember { mutableStateOf(false) }

    val filteredEntries = remember(entries, searchQuery) {
        val needle = searchQuery.trim().lowercase()
        if (needle.isEmpty()) entries
        else entries.filter { entry ->
            entry.siteTitle.lowercase().contains(needle) ||
                entry.siteUrl.lowercase().contains(needle) ||
                entry.displayHost.lowercase().contains(needle) ||
                entry.username.lowercase().contains(needle)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("saved_passwords_screen"),
        topBar = {
            VeyraTopBar(
                title = stringResource(R.string.saved_passwords_title),
                subtitle = stringResource(R.string.saved_passwords_subtitle),
                onBack = onBack,
                actions = {
                    if (requiresLock) {
                        VeyraIconButton(
                            icon = Icons.Default.Lock,
                            contentDescription = stringResource(R.string.saved_passwords_lock_now_desc),
                            onClick = {
                                revealedEntryIds = emptySet()
                                onLockNow()
                            },
                            testTag = "saved_passwords_lock_now_button"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.testTag("saved_passwords_add_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.saved_passwords_add_desc)
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Protection status & biometric lock control card
                item(key = "protection_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Fingerprint,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.saved_passwords_bio_lock_title),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (securityConfig.savedPasswordsLockEnabled) {
                                            stringResource(R.string.saved_passwords_bio_lock_on_subtitle)
                                        } else {
                                            stringResource(R.string.saved_passwords_bio_lock_off_subtitle)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = securityConfig.savedPasswordsLockEnabled,
                                    onCheckedChange = { enable ->
                                        if (!enable && authManager.isSavedPasswordsLockRequired()) {
                                            showDisableLockReauth = true
                                        } else {
                                            onToggleBiometricLock(enable)
                                        }
                                    },
                                    modifier = Modifier.testTag("saved_passwords_bio_lock_toggle")
                                )
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Shield,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.saved_passwords_encryption_note),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { showPinDialog = true },
                                    modifier = Modifier.testTag("saved_passwords_manage_pin_button")
                                ) {
                                    Text(
                                        text = if (securityConfig.pinConfigured) {
                                            stringResource(R.string.saved_passwords_update_pin)
                                        } else {
                                            stringResource(R.string.saved_passwords_set_pin)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Search bar (shown whenever at least one login exists)
                if (entries.isNotEmpty()) {
                    item(key = "search_bar") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(R.string.saved_passwords_search_hint)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saved_passwords_search_input")
                        )
                    }
                }

                if (filteredEntries.isEmpty()) {
                    item(key = "empty_state") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saved_passwords_empty_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = if (searchQuery.isBlank()) {
                                        stringResource(R.string.saved_passwords_empty_title)
                                    } else {
                                        stringResource(R.string.saved_passwords_no_matches_title)
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = if (searchQuery.isBlank()) {
                                        stringResource(R.string.saved_passwords_empty_body)
                                    } else {
                                        stringResource(R.string.saved_passwords_no_matches_body)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                if (searchQuery.isBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Button(
                                        onClick = { showAddDialog = true },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("saved_passwords_empty_add_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.saved_passwords_add_action))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(filteredEntries, key = { it.id }) { entry ->
                        val isRevealed = entry.id in revealedEntryIds
                        SavedPasswordCard(
                            entry = entry,
                            isRevealed = isRevealed,
                            onToggleReveal = {
                                revealedEntryIds = if (isRevealed) {
                                    revealedEntryIds - entry.id
                                } else {
                                    revealedEntryIds + entry.id
                                }
                            },
                            onCopyUsername = {
                                SensitiveClipboardHelper.copySensitive(
                                    context = context,
                                    label = "VEYRA Username",
                                    value = entry.username,
                                    autoClear = false
                                )
                                onShowMessage(context.getString(R.string.saved_passwords_username_copied))
                            },
                            onCopyPassword = {
                                SensitiveClipboardHelper.copySensitive(
                                    context = context,
                                    label = "VEYRA Password",
                                    value = entry.password,
                                    autoClear = true
                                )
                                onShowMessage(context.getString(R.string.saved_passwords_password_copied))
                            },
                            onEdit = { editingEntry = entry },
                            onDelete = { pendingDeleteEntry = entry }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog || editingEntry != null) {
        SavedPasswordEditorDialog(
            initialEntry = editingEntry,
            onSave = { entry ->
                val result = onSaveEntry(entry)
                result.onSuccess {
                    showAddDialog = false
                    editingEntry = null
                    onShowMessage(context.getString(R.string.saved_passwords_saved_toast))
                }
                result
            },
            onDismiss = {
                showAddDialog = false
                editingEntry = null
            }
        )
    }

    pendingDeleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            title = { Text(stringResource(R.string.saved_passwords_delete_title)) },
            text = {
                Text(stringResource(R.string.saved_passwords_delete_body, entry.displayHost))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteEntry(entry.id).onSuccess {
                            revealedEntryIds = revealedEntryIds - entry.id
                            onShowMessage(context.getString(R.string.saved_passwords_deleted_toast))
                        }.onFailure { err ->
                            onShowMessage(err.message ?: "Unable to delete saved login.")
                        }
                        pendingDeleteEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VeyraErrorRed),
                    modifier = Modifier.testTag("saved_passwords_confirm_delete_button")
                ) {
                    Text(stringResource(R.string.saved_passwords_delete_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntry = null }) {
                    Text(stringResource(R.string.js_dialog_cancel))
                }
            }
        )
    }

    if (showPinDialog) {
        GhostPinSetupDialog(
            hasExistingPin = securityConfig.pinConfigured,
            onSavePin = onSavePin,
            onClearPin = onClearPin,
            onDismiss = { showPinDialog = false }
        )
    }

    if (showDisableLockReauth) {
        SecurityReauthConfirmDialog(
            title = stringResource(R.string.biometric_disable_confirm_title),
            subtitle = stringResource(R.string.saved_passwords_disable_lock_subtitle),
            authManager = authManager,
            biometricEnabled = securityConfig.biometricLockEnabled,
            pinConfigured = securityConfig.pinConfigured,
            onConfirmed = {
                showDisableLockReauth = false
                onToggleBiometricLock(false)
            },
            onDismiss = { showDisableLockReauth = false }
        )
    }
}

@Composable
private fun SavedPasswordCard(
    entry: SavedPasswordEntry,
    isRevealed: Boolean,
    onToggleReveal: () -> Unit,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_password_card_${entry.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.siteTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entry.displayHost,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("saved_password_edit_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.saved_passwords_edit_desc),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("saved_password_delete_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.saved_passwords_delete_desc),
                        tint = VeyraErrorRed,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Username row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.saved_passwords_username_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = entry.username,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onCopyUsername,
                    modifier = Modifier.testTag("saved_password_copy_user_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = stringResource(R.string.saved_passwords_copy_username_desc),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Password row (masked by default)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.saved_passwords_password_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (isRevealed) entry.password else "••••••••••••",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("saved_password_value_${entry.id}")
                    )
                }
                IconButton(
                    onClick = onToggleReveal,
                    modifier = Modifier.testTag("saved_password_reveal_${entry.id}")
                ) {
                    Icon(
                        imageVector = if (isRevealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = if (isRevealed) {
                            stringResource(R.string.saved_passwords_hide_desc)
                        } else {
                            stringResource(R.string.saved_passwords_reveal_desc)
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onCopyPassword,
                    modifier = Modifier.testTag("saved_password_copy_pass_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = stringResource(R.string.saved_passwords_copy_password_desc),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (entry.notes.isNotBlank()) {
                Text(
                    text = entry.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SavedPasswordEditorDialog(
    initialEntry: SavedPasswordEntry?,
    onSave: (SavedPasswordEntry) -> Result<SavedPasswordEntry>,
    onDismiss: () -> Unit
) {
    var siteTitle by remember(initialEntry) { mutableStateOf(initialEntry?.siteTitle.orEmpty()) }
    var siteUrl by remember(initialEntry) { mutableStateOf(initialEntry?.siteUrl.orEmpty()) }
    var username by remember(initialEntry) { mutableStateOf(initialEntry?.username.orEmpty()) }
    var password by remember(initialEntry) { mutableStateOf(initialEntry?.password.orEmpty()) }
    var notes by remember(initialEntry) { mutableStateOf(initialEntry?.notes.orEmpty()) }
    var showPassword by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initialEntry == null) {
                    stringResource(R.string.saved_passwords_add_title)
                } else {
                    stringResource(R.string.saved_passwords_edit_title)
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = siteTitle,
                    onValueChange = { siteTitle = it; errorText = null },
                    label = { Text(stringResource(R.string.saved_passwords_site_name_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_editor_title_input")
                )
                OutlinedTextField(
                    value = siteUrl,
                    onValueChange = { siteUrl = it; errorText = null },
                    label = { Text(stringResource(R.string.saved_passwords_site_url_label)) },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_editor_url_input")
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; errorText = null },
                    label = { Text(stringResource(R.string.saved_passwords_username_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_editor_username_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorText = null },
                    label = { Text(stringResource(R.string.saved_passwords_password_label)) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_editor_password_input")
                )
                OutlinedButton(
                    onClick = {
                        password = PasswordGenerator.generate()
                        showPassword = true
                        errorText = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("password_editor_generate_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.saved_passwords_generate_action))
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.saved_passwords_notes_label)) },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_editor_notes_input")
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText.orEmpty(),
                        color = VeyraErrorRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("password_editor_error_text")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val candidate = if (initialEntry != null) {
                        initialEntry.copy(
                            siteTitle = siteTitle,
                            siteUrl = siteUrl,
                            username = username,
                            password = password,
                            notes = notes
                        )
                    } else {
                        SavedPasswordEntry(
                            siteTitle = siteTitle,
                            siteUrl = siteUrl,
                            username = username,
                            password = password,
                            notes = notes
                        )
                    }
                    onSave(candidate).onFailure { err ->
                        errorText = err.message ?: "Unable to save password."
                    }
                },
                modifier = Modifier.testTag("password_editor_save_button")
            ) {
                Text(stringResource(R.string.saved_passwords_save_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.js_dialog_cancel))
            }
        }
    )
}
