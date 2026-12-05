package com.example.ui.permissions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.permissions.PendingPermissionPrompt
import com.example.permissions.PermissionDecision
import com.example.permissions.WebsitePermissionType
import com.example.ui.components.SiteFaviconAvatar
import com.example.ui.theme.AuraDangerRed
import com.example.ui.theme.AuraIncognitoAccent
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue

fun WebsitePermissionType.iconVector(): ImageVector = when (this) {
    WebsitePermissionType.CAMERA -> Icons.Filled.CameraAlt
    WebsitePermissionType.MICROPHONE -> Icons.Filled.Mic
    WebsitePermissionType.LOCATION -> Icons.Filled.LocationOn
    WebsitePermissionType.NOTIFICATIONS -> Icons.Filled.Notifications
    WebsitePermissionType.CLIPBOARD -> Icons.Filled.ContentPaste
    WebsitePermissionType.PROTECTED_MEDIA -> Icons.Filled.VerifiedUser
    WebsitePermissionType.JAVASCRIPT -> Icons.Filled.Code
    WebsitePermissionType.IMAGES -> Icons.Filled.Image
    WebsitePermissionType.POPUPS -> Icons.Filled.OpenInNew
    WebsitePermissionType.AUTO_DOWNLOADS -> Icons.Filled.Download
}

/**
 * Custom Aura Browser Website Permission Dialog (Level B).
 * Clearly distinguishes website permission prompts from Android OS system dialogs.
 */
@Composable
fun WebsitePermissionDialog(
    prompt: PendingPermissionPrompt,
    onDecision: (PermissionDecision) -> Unit
) {
    val accent = if (prompt.isIncognito) AuraIncognitoAccent else AuraPrimaryBlue
    val joinedNames = prompt.permissionTypes.joinToString(" & ") { it.displayName }

    Dialog(
        onDismissRequest = { onDecision(PermissionDecision.BLOCK) },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("website_permission_dialog")
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header: Brand Pill + Incognito indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = AuraSecondaryBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.permission_dialog_header),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = AuraSecondaryBlue
                        )
                    }
                    if (prompt.isIncognito) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AuraIncognitoAccent.copy(alpha = 0.2f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = null,
                                    tint = AuraIncognitoAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Incognito",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AuraIncognitoAccent
                                )
                            }
                        }
                    }
                }

                // Website Identity (Favicon + Exact Hostname + Full Origin)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SiteFaviconAvatar(
                            url = prompt.origin,
                            title = prompt.hostname,
                            size = 40.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = prompt.hostname,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = prompt.origin,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Requested Permissions List
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = prompt.customMessage ?: "Wants to use your $joinedNames",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    prompt.permissionTypes.forEach { type ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = type.iconVector(),
                                    contentDescription = type.displayName,
                                    tint = if (prompt.isIncognito) AuraIncognitoAccent else AuraSecondaryBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = type.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = type.explanation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Helpful Two-Level Transparency Note
                if (prompt.requiresAndroidPermission || prompt.isIncognito) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.10f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = buildString {
                                if (prompt.requiresAndroidPermission) {
                                    append("Android will also ask you to grant app access after you approve here.")
                                }
                                if (prompt.isIncognito) {
                                    if (isNotEmpty()) append(" ")
                                    append("Incognito grants stay in memory only and clear when Incognito closes.")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Decision Buttons
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onDecision(PermissionDecision.ALLOW_THIS_VISIT) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("permission_allow_this_visit")
                    ) {
                        Text(stringResource(R.string.permission_allow_this_visit))
                    }

                    if (!prompt.isIncognito) {
                        OutlinedButton(
                            onClick = { onDecision(PermissionDecision.ALLOW_WHILE_USING) },
                            border = BorderStroke(1.dp, AuraSecondaryBlue.copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("permission_allow_while_using")
                        ) {
                            Text(
                                text = stringResource(R.string.permission_allow_while_using),
                                color = AuraSecondaryBlue
                            )
                        }
                    }

                    TextButton(
                        onClick = { onDecision(PermissionDecision.BLOCK) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("permission_block")
                    ) {
                        Text(
                            text = stringResource(R.string.permission_block),
                            color = AuraDangerRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
