package com.example.veyrasearch.ui.profile

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.auth.AuthUserProfile
import com.example.auth.AuthValidator
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverUiState
import com.example.ui.settings.SupportedDisplayLanguages

internal val SupportedProfileRegions = listOf(
    "Global",
    "India",
    "United States",
    "United Kingdom",
    "Canada",
    "Australia",
    "Germany",
    "France",
    "Japan",
    "Singapore",
    "United Arab Emirates"
)

@Composable
internal fun ProfileAvatarImage(
    imageUri: String?,
    initials: String,
    palette: MyProfilePalette,
    sizeDp: Int,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(palette.avatarFallbackBackground),
        contentAlignment = Alignment.Center
    ) {
        if (!imageUri.isNullOrBlank()) {
            AsyncImage(
                model = imageUri,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (initials.isNotBlank()) {
            Text(
                text = initials,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (sizeDp * 0.34f).sp
                ),
                color = palette.primaryText
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Person,
                contentDescription = contentDescription,
                tint = palette.secondaryText,
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
        }
    }
}

@Composable
internal fun AvatarPreviewDialog(
    previewUri: Uri,
    isSaving: Boolean,
    errorMessage: String?,
    palette: MyProfilePalette,
    onDismiss: () -> Unit,
    onConfirmSave: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = palette.surfaceElevated,
        title = {
            Text(
                text = "Update profile photo",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .clip(CircleShape)
                        .background(palette.avatarFallbackBackground)
                        .border(1.dp, palette.divider, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = previewUri,
                        contentDescription = "Selected profile photo preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Text(
                    text = "Saved privately on this device for your account. Remote cloud sync requires Firebase Storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.logoutIcon
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmSave,
                enabled = !isSaving,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.editButtonBackground,
                    contentColor = palette.editButtonText
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("my_profile_save_avatar_btn")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = palette.editButtonText
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(if (isSaving) "Saving..." else "Save Photo")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel", color = palette.secondaryText)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditProfileBottomSheet(
    user: AuthUserProfile,
    effectiveAvatarUri: String?,
    isSaving: Boolean,
    errorMessage: String?,
    palette: MyProfilePalette,
    onPickPhoto: () -> Unit,
    onSaveDisplayName: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var displayName by rememberSaveable(user.uid, user.displayName) { mutableStateOf(user.displayName) }
    var localError by remember { mutableStateOf<String?>(null) }

    val saveInteraction = remember { MutableInteractionSource() }
    val isSavePressed by saveInteraction.collectIsPressedAsState()

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        containerColor = palette.surfaceElevated,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(palette.divider)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("my_profile_edit_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Edit Profile",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primaryText
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ProfileAvatarImage(
                    imageUri = effectiveAvatarUri,
                    initials = user.initials,
                    palette = palette,
                    sizeDp = 64,
                    contentDescription = "Current profile photo"
                )
                OutlinedButton(
                    onClick = onPickPhoto,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, palette.divider),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("my_profile_edit_change_photo_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CameraAlt,
                        contentDescription = null,
                        tint = palette.primaryText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Change photo", color = palette.primaryText)
                }
            }

            val textFieldColors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.primaryText,
                unfocusedTextColor = palette.primaryText,
                disabledTextColor = palette.secondaryText,
                focusedBorderColor = palette.editButtonBackground,
                unfocusedBorderColor = palette.divider,
                disabledBorderColor = palette.divider,
                focusedLabelColor = palette.primaryText,
                unfocusedLabelColor = palette.secondaryText,
                disabledLabelColor = palette.secondaryText,
                cursorColor = palette.editButtonBackground
            )

            OutlinedTextField(
                value = displayName,
                onValueChange = {
                    displayName = it
                    localError = null
                },
                label = { Text("Display name") },
                singleLine = true,
                enabled = !isSaving,
                isError = localError != null,
                colors = textFieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("my_profile_edit_name_input")
            )

            // Email is intentionally read-only for authenticated accounts so credentials are never
            // silently altered without provider verification.
            OutlinedTextField(
                value = user.email,
                onValueChange = {},
                label = { Text("Email address") },
                readOnly = true,
                enabled = false,
                singleLine = true,
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Managed by sign-in provider",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                },
                supportingText = {
                    Text(
                        text = "Managed by your ${user.provider.displayLabel} sign-in provider. Email changes require provider verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                },
                colors = textFieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("my_profile_edit_email_readonly")
            )

            val shownError = localError ?: errorMessage
            if (!shownError.isNullOrBlank()) {
                Text(
                    text = shownError,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.logoutIcon,
                    modifier = Modifier.testTag("my_profile_edit_error")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel", color = palette.secondaryText)
                }
                Button(
                    onClick = {
                        val trimmed = displayName.trim()
                        val nameValidation = AuthValidator.validateFullName(trimmed)
                        if (nameValidation != null) {
                            localError = nameValidation
                            return@Button
                        }
                        if (user.email.isNotBlank()) {
                            val emailValidation = AuthValidator.validateEmail(user.email)
                            if (emailValidation != null) {
                                localError = emailValidation
                                return@Button
                            }
                        }
                        onSaveDisplayName(trimmed)
                    },
                    enabled = !isSaving,
                    interactionSource = saveInteraction,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSavePressed) palette.editButtonPressed else palette.editButtonBackground,
                        contentColor = palette.editButtonText
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("my_profile_edit_save_btn")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = palette.editButtonText
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isSaving) "Saving..." else "Save changes")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguagePickerBottomSheet(
    currentLanguage: String,
    palette: MyProfilePalette,
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp)
                .testTag("my_profile_language_sheet")
        ) {
            Text(
                text = "Language",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primaryText,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            )
            SupportedDisplayLanguages.forEach { language ->
                val selected = language.equals(currentLanguage, ignoreCase = true)
                ProfileSheetSelectionRow(
                    label = language,
                    selected = selected,
                    palette = palette,
                    onClick = {
                        onSelectLanguage(language)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocationRegionBottomSheet(
    currentRegion: String,
    palette: MyProfilePalette,
    onSelectRegion: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp)
                .testTag("my_profile_location_sheet")
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(
                    text = "Location & Region",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Select your preferred search region manually. No GPS permission is required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            SupportedProfileRegions.forEach { region ->
                val selected = region.equals(currentRegion, ignoreCase = true)
                ProfileSheetSelectionRow(
                    label = region,
                    selected = selected,
                    palette = palette,
                    onClick = {
                        onSelectRegion(region)
                        onDismiss()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FeedPreferencesBottomSheet(
    discoverUiState: DiscoverUiState,
    palette: MyProfilePalette,
    onToggleInterest: (DiscoverCategory, Boolean) -> Unit,
    onToggleLanguage: (DiscoverLanguage, Boolean) -> Unit,
    onResetPersonalization: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("my_profile_feed_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Feed Preference",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primaryText
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Topics",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.primaryText
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiscoverCategory.entries.forEach { category ->
                        val selected = category in discoverUiState.selectedInterests
                        FilterChip(
                            selected = selected,
                            onClick = { onToggleInterest(category, !selected) },
                            label = { Text(category.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.editButtonBackground.copy(alpha = 0.14f),
                                selectedLabelColor = palette.editButtonBackground,
                                labelColor = palette.primaryText
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = palette.divider,
                                selectedBorderColor = palette.editButtonBackground
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = palette.divider)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Feed languages",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.primaryText
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiscoverLanguage.entries.forEach { lang ->
                        val selected = lang in discoverUiState.selectedLanguages
                        FilterChip(
                            selected = selected,
                            onClick = { onToggleLanguage(lang, !selected) },
                            label = { Text("${lang.displayName} (${lang.nativeName})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.editButtonBackground.copy(alpha = 0.14f),
                                selectedLabelColor = palette.editButtonBackground,
                                labelColor = palette.primaryText
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = palette.divider,
                                selectedBorderColor = palette.editButtonBackground
                            ),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        onResetPersonalization()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Reset personalization", color = palette.secondaryText)
                }
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.editButtonBackground,
                        contentColor = palette.editButtonText
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
private fun ProfileSheetSelectionRow(
    label: String,
    selected: Boolean,
    palette: MyProfilePalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = palette.primaryText,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = "Selected",
                tint = palette.editButtonBackground,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun ConfirmProfileActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean = false,
    palette: MyProfilePalette,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primaryText
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondaryText
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isDestructive) palette.logoutIcon else palette.editButtonBackground,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("my_profile_confirm_dialog_btn")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel", color = palette.secondaryText)
            }
        }
    )
}
