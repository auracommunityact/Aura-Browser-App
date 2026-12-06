package com.example.ui.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.search.SearchUrlResolver
import com.example.tabs.ActivePopupWindow
import com.example.tabs.PendingGoogleOAuthPrompt
import com.example.tabs.PendingJsDialog
import com.example.ui.theme.AuraPrimaryBlue
import com.example.ui.theme.AuraSecondaryBlue
import com.example.ui.theme.AuraSecureGreen
import com.example.ui.theme.AuraWarningAmber

/**
 * Displays a transparent Aura Browser dialog when a website attempts Google OAuth or YouTube Google Sign-In,
 * explaining Google's embedded WebView restriction and separate Chrome Custom Tabs cookie store.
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
 * Full-height overlay hosting a live child popup WebView (created via WebChromeClient.onCreateWindow)
 * so popup-based logins, SSO, and OTP windows preserve window.opener and window.postMessage.
 */
@Composable
fun PopupWebViewOverlay(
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
            .testTag("popup_webview_overlay")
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

                        val isHttps = SearchUrlResolver.isSecureUrl(popup.url)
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
                    FrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { container ->
                    val wv = popup.webView
                    val needsAttach = container.childCount != 1 || container.getChildAt(0) !== wv
                    if (needsAttach) {
                        container.removeAllViews()
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        container.addView(
                            wv,
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("popup_webview_container")
            )
        }
    }
}

/**
 * Material 3 dialog for WebView JavaScript alert(), confirm(), and prompt() calls during login,
 * signup, OTP verification, and password reset flows.
 */
@Composable
fun JsWebDialog(
    dialog: PendingJsDialog,
    onConfirm: (promptValue: String?) -> Unit,
    onCancel: () -> Unit
) {
    var inputText by remember(dialog.id) {
        mutableStateOf(if (dialog is PendingJsDialog.Prompt) dialog.defaultValue else "")
    }

    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = dialog.originHost,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = dialog.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (dialog is PendingJsDialog.Prompt) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("js_prompt_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(if (dialog is PendingJsDialog.Prompt) inputText else null)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AuraPrimaryBlue),
                modifier = Modifier.testTag("js_dialog_ok_button")
            ) {
                Text(stringResource(R.string.js_dialog_ok))
            }
        },
        dismissButton = if (dialog !is PendingJsDialog.Alert) {
            {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("js_dialog_cancel_button")
                ) {
                    Text(stringResource(R.string.js_dialog_cancel))
                }
            }
        } else {
            null
        }
    )
}
