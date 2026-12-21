package com.example.veyrasearch.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.auth.AuthSessionState
import com.example.auth.SavedDeviceAccount
import com.example.veyrasearch.model.DeveloperAccountProfile
import com.example.veyrasearch.model.DeveloperServiceEntry
import com.example.veyrasearch.model.VeyraAccountInfo
import com.example.veyrasearch.model.VeyraUserRole
import com.example.veyrasearch.ui.VeyraWrapRow

@Composable
fun ProfileCardSurface(
    palette: ProfilePalette,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
fun ProfileGroupLabel(
    palette: ProfilePalette,
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = palette.textSecondary,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 4.dp)
    )
}

@Composable
fun ProfilePill(
    text: String,
    bgColor: Color,
    fgColor: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = bgColor,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fgColor, modifier = Modifier.size(13.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun RealProfileAvatar(
    photoUrl: String?,
    displayName: String,
    palette: ProfilePalette,
    size: Dp = 64.dp,
    modifier: Modifier = Modifier
) {
    val initials = displayName
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "V" }

    val safeUrl = photoUrl?.takeIf { it.startsWith("https://") }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.primaryContainer)
            .border(1.5.dp, palette.primary.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (safeUrl != null) {
            SubcomposeAsyncImage(
                model = safeUrl,
                contentDescription = "$displayName profile photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                },
                error = {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                }
            )
        } else {
            Text(
                text = initials,
                style = if (size >= 56.dp) {
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                },
                color = palette.primary
            )
        }
    }
}

@Composable
fun ProfileHeader(
    palette: ProfilePalette,
    authSessionState: AuthSessionState,
    serverAccount: VeyraAccountInfo?,
    isAuthBusy: Boolean,
    authError: String?,
    onContinueWithGoogle: () -> Unit,
    onOpenEmailLogin: () -> Unit,
    onOpenSignup: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    ProfileCardSurface(
        palette = palette,
        modifier = modifier.testTag("veyra_profile_auth_card")
    ) {
        when (authSessionState) {
            is AuthSessionState.Authenticated -> {
                val user = authSessionState.user
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    RealProfileAvatar(
                        photoUrl = user.photoUrl,
                        displayName = user.displayName,
                        palette = palette,
                        size = 68.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = user.displayName.ifBlank { "VEYRA Member" },
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = user.email,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        VeyraWrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                            ProfilePill(
                                text = if (user.isEmailVerified) "Verified" else "Unverified",
                                bgColor = if (user.isEmailVerified) palette.successContainer else palette.warningContainer,
                                fgColor = if (user.isEmailVerified) palette.success else palette.warning,
                                icon = Icons.Default.CheckCircle
                            )
                            val roleLabel = serverAccount?.role?.displayLabel ?: VeyraUserRole.NORMAL_USER.displayLabel
                            ProfilePill(
                                text = roleLabel,
                                bgColor = palette.primaryContainer,
                                fgColor = palette.primary,
                                icon = if (serverAccount?.canAccessAdmin == true) Icons.Default.VerifiedUser else Icons.Default.Badge
                            )
                            ProfilePill(
                                text = user.provider.name.replace("_", " "),
                                bgColor = palette.cardSubtle,
                                fgColor = palette.textSecondary
                            )
                        }
                    }
                }

                VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                    Button(
                        onClick = onOpenAccountSettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = palette.onPrimary
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Manage your VEYRA Account")
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.error),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out")
                    }
                }
            }

            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(palette.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sign in to VEYRA Account",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Access your synced profile, Webmaster Console, Developer Center, and API keys.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                }

                if (!authError.isNullOrBlank()) {
                    Text(
                        text = authError,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.error
                    )
                }

                if (authSessionState is AuthSessionState.Loading || isAuthBusy) {
                    CircularProgressIndicator(
                        color = palette.primary,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.2.dp
                    )
                }

                VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
                    Button(
                        onClick = onContinueWithGoogle,
                        enabled = !isAuthBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = palette.onPrimary
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_profile_google_signin_btn")
                    ) {
                        Text("Continue with Google")
                    }
                    OutlinedButton(
                        onClick = onOpenEmailLogin,
                        enabled = !isAuthBusy,
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_profile_signin_btn")
                    ) {
                        Text("Sign In")
                    }
                    OutlinedButton(
                        onClick = onOpenSignup,
                        enabled = !isAuthBusy,
                        border = BorderStroke(1.dp, palette.border),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_profile_signup_btn")
                    ) {
                        Text("Create Account")
                    }
                }
            }
        }
    }
}

@Composable
fun AccountSwitcher(
    palette: ProfilePalette,
    activeUid: String?,
    accounts: List<SavedDeviceAccount>,
    onAddAccount: () -> Unit,
    onSwitchAccount: (SavedDeviceAccount) -> Unit,
    onRemoveAccountFromDevice: (String) -> Unit,
    onSignOutActive: () -> Unit,
    modifier: Modifier = Modifier
) {
    ProfileCardSurface(
        palette = palette,
        modifier = modifier.testTag("veyra_profile_accounts_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.SwitchAccount, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                Text(
                    text = "Your Accounts",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
            }
            ProfilePill(
                text = "${accounts.size} on device",
                bgColor = palette.cardSubtle,
                fgColor = palette.textSecondary
            )
        }
        Text(
            text = "Each account stays strictly isolated. Switching accounts always re-authenticates before accessing backend data. Removing an account only clears it from this device.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )

        if (accounts.isEmpty()) {
            Text(
                text = "No accounts saved on this device yet.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        } else {
            accounts.forEach { acc ->
                val isActive = acc.uid == activeUid
                AccountCard(
                    palette = palette,
                    account = acc,
                    isActive = isActive,
                    onSwitch = { onSwitchAccount(acc) },
                    onRemoveFromDevice = { onRemoveAccountFromDevice(acc.uid) }
                )
            }
        }

        VeyraWrapRow(horizontalSpacing = 10.dp, verticalSpacing = 8.dp) {
            OutlinedButton(
                onClick = onAddAccount,
                border = BorderStroke(1.dp, palette.border),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("veyra_add_another_account_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Add Another Account")
            }
            if (activeUid != null) {
                TextButton(
                    onClick = onSignOutActive,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Sign out active account", color = palette.error)
                }
            }
        }
    }
}

@Composable
fun AccountCard(
    palette: ProfilePalette,
    account: SavedDeviceAccount,
    isActive: Boolean,
    onSwitch: () -> Unit,
    onRemoveFromDevice: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActive) palette.primaryContainer.copy(alpha = 0.65f) else palette.cardSubtle,
        border = BorderStroke(1.dp, if (isActive) palette.primary.copy(alpha = 0.45f) else palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RealProfileAvatar(
                photoUrl = account.photoUrl,
                displayName = account.displayName,
                palette = palette,
                size = 40.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = account.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isActive) {
                        ProfilePill(
                            text = "Active",
                            bgColor = palette.successContainer,
                            fgColor = palette.success
                        )
                    }
                }
                Text(
                    text = account.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isActive) {
                TextButton(
                    onClick = onSwitch,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Switch", color = palette.primary)
                }
            }
            IconButton(
                onClick = onRemoveFromDevice,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove ${account.email} from this device",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun DeveloperServiceCard(
    palette: ProfilePalette,
    service: DeveloperServiceEntry,
    statusDetail: String,
    primaryButtonLabel: String? = null,
    onPrimaryClick: (() -> Unit)? = null,
    secondaryActions: List<Pair<String, () -> Unit>> = emptyList(),
    modifier: Modifier = Modifier
) {
    val icon: ImageVector = when (service.category.uppercase()) {
        "WEBMASTER" -> Icons.Default.Public
        else -> Icons.Default.Code
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.cardSubtle,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(icon, contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = service.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary
                    )
                    Text(
                        text = service.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                ProfilePill(
                    text = if (service.available) "Active" else service.status,
                    bgColor = if (service.available) palette.successContainer else palette.warningContainer,
                    fgColor = if (service.available) palette.success else palette.warning
                )
            }
            Text(
                text = statusDetail,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
            if ((primaryButtonLabel != null && onPrimaryClick != null) || secondaryActions.isNotEmpty()) {
                VeyraWrapRow(horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
                    if (primaryButtonLabel != null && onPrimaryClick != null) {
                        Button(
                            onClick = onPrimaryClick,
                            enabled = service.available,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = palette.onPrimary
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(primaryButtonLabel)
                        }
                    }
                    secondaryActions.forEach { (label, action) ->
                        OutlinedButton(
                            onClick = action,
                            enabled = service.available,
                            border = BorderStroke(1.dp, palette.border),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeveloperAccountCard(
    palette: ProfilePalette,
    isAuthenticated: Boolean,
    isMutating: Boolean,
    developerAccount: DeveloperAccountProfile?,
    defaultName: String,
    onCreateDeveloperAccount: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var devNameInput by rememberSaveable(defaultName) { mutableStateOf(defaultName) }

    ProfileCardSurface(
        palette = palette,
        modifier = modifier.testTag("veyra_developer_account_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Developer Account",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary
            )
            if (developerAccount != null) {
                ProfilePill(
                    text = developerAccount.status,
                    bgColor = if (developerAccount.status == "ACTIVE") palette.successContainer else palette.errorContainer,
                    fgColor = if (developerAccount.status == "ACTIVE") palette.success else palette.error
                )
            }
        }

        if (!isAuthenticated) {
            Text(
                text = "Sign in to register a separate VEYRA Developer Account for APIs and integrations.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        } else if (developerAccount != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.cardSubtle,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = developerAccount.developerName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Developer ID: ${developerAccount.developerId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Text(
                        text = "Email: ${developerAccount.developerEmail} • Verification: ${developerAccount.verificationStatus}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Text(
                        text = "Active API Keys: ${developerAccount.activeApiKeysCount} • Registered Apps: ${developerAccount.registeredAppsCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.primary
                    )
                }
            }
        } else {
            Text(
                text = "Create a dedicated developer entity linked to your authenticated VEYRA account. Normal accounts stay completely separate.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
            OutlinedTextField(
                value = devNameInput,
                onValueChange = { devNameInput = it },
                label = { Text("Developer or Organization Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("veyra_dev_account_name_input")
            )
            Button(
                onClick = { onCreateDeveloperAccount(devNameInput) },
                enabled = !isMutating && devNameInput.trim().length >= 2,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = palette.onPrimary
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("veyra_create_developer_account_btn")
            ) {
                Text(if (isMutating) "Registering..." else "Create Developer Account")
            }
        }
    }
}
