package com.example.ui.browser

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.GeckoViewAuthConfigurator
import com.example.search.SearchUrlResolver
import com.example.tabs.ActivePopupWindow
import com.example.tabs.PendingGeckoPrompt
import com.example.tabs.PendingGoogleOAuthPrompt
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber
import org.mozilla.geckoview.GeckoView

/**
 * Optional Chrome Custom Tab handoff dialog if ever triggered manually.
 */
@Composable
fun GoogleOAuthPromptDialog(
    prompt: PendingGoogleOAuthPrompt,
    onOpenWebsiteInCustomTab: () -> Unit,
    onOpenAuthUrlInCustomTab: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(AuraPrimaryBlue.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = AuraSecondaryBlue,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        title = {
            Text(
                text = if (prompt.isYouTube) {
                    "YouTube Google Sign-In"
                } else {
                    stringResource(R.string.google_oauth_title)
                },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (prompt.siteDisplayHost.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = AuraSecureGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = prompt.siteDisplayHost,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.google_oauth_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AuraPrimaryBlue.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, AuraSecondaryBlue.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = AuraSecondaryBlue,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.google_oauth_cookie_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onOpenWebsiteInCustomTab,
                        colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("google_oauth_open_site_custom_tab")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.google_oauth_open_site_custom_tab))
                    }

                    if (prompt.preferredSiteUrl != prompt.oauthUrl) {
                        OutlinedButton(
                            onClick = onOpenAuthUrlInCustomTab,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("google_oauth_open_auth_custom_tab")
                        ) {
                            Text(stringResource(R.string.google_oauth_open_auth_custom_tab))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("google_oauth_cancel_button")
            ) {
                Text(stringResource(R.string.js_dialog_cancel))
            }
        }
    )
}

/**
 * Full-height overlay hosting a live child popup [org.mozilla.geckoview.GeckoSession]
 * created via `NavigationDelegate.onNewSession`.
 * Preserves `window.opener` and `window.postMessage` for Google Sign-In, OAuth, SSO, and OTP popups.
 */
@Composable
fun PopupGeckoOverlay(
    popup: ActivePopupWindow,
    onNavigateBack: () -> Boolean,
    onClose: () -> Unit
) {
    BackHandler(enabled = true) {
        onNavigateBack()
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("popup_geckoview_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { onNavigateBack() },
                            modifier = Modifier.testTag("popup_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        val isHttps = popup.isSecure || SearchUrlResolver.isSecureUrl(popup.url)
                        Icon(
                            imageVector = if (isHttps) Icons.Filled.Lock else Icons.Filled.LockOpen,
                            contentDescription = null,
                            tint = if (isHttps) AuraSecureGreen else AuraWarningAmber,
                            modifier = Modifier.size(16.dp)
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = popup.title.ifBlank { stringResource(R.string.popup_window_title) },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (popup.url.isNotBlank()) {
                                Text(
                                    text = SearchUrlResolver.extractHost(popup.url),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("popup_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close_popup_desc),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (popup.isLoading && popup.progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { popup.progress / 100f },
                            color = AuraSecondaryBlue,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                        )
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.8.dp)
                    }
                }
            }

            AndroidView(
                factory = { ctx ->
                    GeckoView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        GeckoViewAuthConfigurator.configureForAuthAndAutofill(this, ctx)
                    }
                },
                update = { geckoView ->
                    GeckoViewAuthConfigurator.configureForAuthAndAutofill(geckoView, geckoView.context)
                    if (geckoView.session !== popup.session) {
                        if (geckoView.session != null) {
                            geckoView.releaseSession()
                        }
                        geckoView.setSession(popup.session)
                    }
                },
                onRelease = { geckoView ->
                    GeckoViewAuthConfigurator.clearActivityContextDelegate(geckoView)
                    if (geckoView.session != null) {
                        geckoView.releaseSession()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("popup_geckoview_container")
            )
        }
    }
}

/**
 * Material 3 dialog suite for GeckoView [org.mozilla.geckoview.GeckoSession.PromptDelegate]:
 * - Alert (`window.alert`)
 * - Confirm (`window.confirm`, `onPopupPrompt`, `onBeforeUnloadPrompt`, `onRepostConfirmPrompt`)
 * - TextInput (`window.prompt`)
 * - Choice (HTML `<select>` single & multi-select dropdowns)
 * - BasicAuth (HTTP Basic/Digest authentication)
 */
@Composable
fun GeckoPromptDialog(
    prompt: PendingGeckoPrompt,
    onPromptResolved: (String) -> Unit
) {
    when (prompt) {
        is PendingGeckoPrompt.Alert -> {
            AlertDialog(
                onDismissRequest = {
                    prompt.dismiss()
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    Text(
                        text = prompt.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            prompt.dismiss()
                            onPromptResolved(prompt.id)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                        modifier = Modifier.testTag("gecko_prompt_ok_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_ok))
                    }
                }
            )
        }

        is PendingGeckoPrompt.Confirm -> {
            AlertDialog(
                onDismissRequest = {
                    prompt.onResult(false)
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    Text(
                        text = prompt.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            prompt.onResult(true)
                            onPromptResolved(prompt.id)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                        modifier = Modifier.testTag("gecko_prompt_ok_button")
                    ) {
                        Text(prompt.positiveLabel)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            prompt.onResult(false)
                            onPromptResolved(prompt.id)
                        },
                        modifier = Modifier.testTag("gecko_prompt_cancel_button")
                    ) {
                        Text(prompt.negativeLabel)
                    }
                }
            )
        }

        is PendingGeckoPrompt.TextInput -> {
            var inputText by remember(prompt.id) { mutableStateOf(prompt.defaultValue) }
            AlertDialog(
                onDismissRequest = {
                    prompt.onResult(null)
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (prompt.message.isNotBlank()) {
                            Text(
                                text = prompt.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gecko_prompt_text_input")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            prompt.onResult(inputText)
                            onPromptResolved(prompt.id)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                        modifier = Modifier.testTag("gecko_prompt_ok_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_ok))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            prompt.onResult(null)
                            onPromptResolved(prompt.id)
                        },
                        modifier = Modifier.testTag("gecko_prompt_cancel_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                }
            )
        }

        is PendingGeckoPrompt.Choice -> {
            var selectedIds by remember(prompt.id) {
                mutableStateOf(prompt.options.filter { it.selected }.map { it.id }.toSet())
            }
            AlertDialog(
                onDismissRequest = {
                    prompt.dismiss()
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                text = {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(prompt.options, key = { it.id }) { option ->
                            if (option.isSeparator) {
                                if (option.label.isNotBlank()) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = AuraSecondaryBlue,
                                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                    )
                                } else {
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                }
                            } else {
                                val isSelected = option.id in selectedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !option.disabled) {
                                            if (prompt.isMultiple) {
                                                selectedIds = if (isSelected) {
                                                    selectedIds - option.id
                                                } else {
                                                    selectedIds + option.id
                                                }
                                            } else {
                                                prompt.onConfirmIds(listOf(option.id))
                                                onPromptResolved(prompt.id)
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (prompt.isMultiple) {
                                        Checkbox(
                                            checked = isSelected,
                                            enabled = !option.disabled,
                                            onCheckedChange = null
                                        )
                                    } else {
                                        RadioButton(
                                            selected = isSelected,
                                            enabled = !option.disabled,
                                            onClick = null
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (option.disabled) {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    if (prompt.isMultiple) {
                        Button(
                            onClick = {
                                prompt.onConfirmIds(selectedIds.toList())
                                onPromptResolved(prompt.id)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                            modifier = Modifier.testTag("gecko_prompt_ok_button")
                        ) {
                            Text(stringResource(R.string.js_dialog_ok))
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            prompt.dismiss()
                            onPromptResolved(prompt.id)
                        },
                        modifier = Modifier.testTag("gecko_prompt_cancel_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                }
            )
        }

        is PendingGeckoPrompt.BasicAuth -> {
            var username by remember(prompt.id) { mutableStateOf(prompt.initialUsername) }
            var password by remember(prompt.id) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = {
                    prompt.dismiss()
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = prompt.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!prompt.passwordOnly) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Username") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gecko_auth_username_input")
                            )
                        }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gecko_auth_password_input")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            prompt.onConfirmCredentials(username, password)
                            onPromptResolved(prompt.id)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                        modifier = Modifier.testTag("gecko_prompt_ok_button")
                    ) {
                        Text("Sign In")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            prompt.dismiss()
                            onPromptResolved(prompt.id)
                        },
                        modifier = Modifier.testTag("gecko_prompt_cancel_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                }
            )
        }

        is PendingGeckoPrompt.FedCmProviderSelector -> {
            AlertDialog(
                onDismissRequest = {
                    prompt.dismiss()
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title.ifBlank { stringResource(R.string.fedcm_provider_title) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = prompt.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(prompt.providers, key = { it.id }) { provider ->
                                Surface(
                                    onClick = {
                                        prompt.onSelectProvider(provider.id)
                                        onPromptResolved(prompt.id)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fedcm_provider_${provider.id}")
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                        Text(
                                            text = provider.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (provider.domain.isNotBlank()) {
                                            Text(
                                                text = provider.domain,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = {
                            prompt.dismiss()
                            onPromptResolved(prompt.id)
                        },
                        modifier = Modifier.testTag("gecko_prompt_cancel_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                }
            )
        }

        is PendingGeckoPrompt.FedCmAccountSelector -> {
            AlertDialog(
                onDismissRequest = {
                    prompt.dismiss()
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title.ifBlank { stringResource(R.string.fedcm_account_title) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = prompt.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(prompt.accounts, key = { it.id }) { acct ->
                                Surface(
                                    onClick = {
                                        prompt.onSelectAccount(acct.id)
                                        onPromptResolved(prompt.id)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fedcm_account_${acct.id}")
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                        Text(
                                            text = acct.name.ifBlank { acct.email },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (acct.email.isNotBlank() && acct.name.isNotBlank()) {
                                            Text(
                                                text = acct.email,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = {
                            prompt.dismiss()
                            onPromptResolved(prompt.id)
                        },
                        modifier = Modifier.testTag("gecko_prompt_cancel_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                }
            )
        }

        is PendingGeckoPrompt.FedCmPrivacyPolicy -> {
            AlertDialog(
                onDismissRequest = {
                    prompt.onDecision(false)
                    onPromptResolved(prompt.id)
                },
                containerColor = MaterialTheme.colorScheme.surface,
                title = {
                    Text(
                        text = prompt.title.ifBlank { stringResource(R.string.fedcm_privacy_title) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = prompt.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!prompt.privacyPolicyUrl.isNullOrBlank()) {
                            Text(
                                text = "Privacy Policy: ${prompt.privacyPolicyUrl}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!prompt.termsOfServiceUrl.isNullOrBlank()) {
                            Text(
                                text = "Terms of Service: ${prompt.termsOfServiceUrl}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            prompt.onDecision(true)
                            onPromptResolved(prompt.id)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                        modifier = Modifier.testTag("gecko_prompt_ok_button")
                    ) {
                        Text("Continue")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            prompt.onDecision(false)
                            onPromptResolved(prompt.id)
                        },
                        modifier = Modifier.testTag("gecko_prompt_cancel_button")
                    ) {
                        Text(stringResource(R.string.js_dialog_cancel))
                    }
                }
            )
        }
    }
}
