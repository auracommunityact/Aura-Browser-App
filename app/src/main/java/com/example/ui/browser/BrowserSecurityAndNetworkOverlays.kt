package com.example.ui.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalWifiConnectedNoInternet4
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.network.ConnectionStatus
import com.example.network.NetworkSnapshot
import com.example.security.WebErrorCategory
import com.example.tabs.WebErrorState
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.text.DateFormat
import java.util.Date

/**
 * Full-screen security interstitial displayed whenever Mozilla GeckoView or VEYRA Safe Browsing
 * blocks an invalid/untrusted SSL/TLS certificate or a phishing/malware URL.
 *
 * Security invariant: Blocks silent bypass by default and presents "Go Back to Safety"
 * as the primary prominent action.
 */
@Composable
fun VeyraSecurityInterstitialOverlay(
    errorState: WebErrorState,
    onGoBackToSafety: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showTechnicalDetails by remember(errorState.failingUrl, errorState.errorCode) {
        mutableStateOf(false)
    }
    val isSafeBrowsing = errorState.category == WebErrorCategory.SAFE_BROWSING_THREAT
    val accentRed = VeyraErrorRed

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("security_interstitial_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(accentRed.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.GppBad,
                    contentDescription = "Security Warning",
                    tint = accentRed,
                    modifier = Modifier.size(40.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accentRed.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, accentRed.copy(alpha = 0.45f))
            ) {
                Text(
                    text = if (isSafeBrowsing) {
                        errorState.threatType ?: "Safe Browsing Protection"
                    } else {
                        "SSL / TLS Certificate Error"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accentRed,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            Text(
                text = errorState.title.ifBlank {
                    if (isSafeBrowsing) "Dangerous Site Ahead" else "Your Connection Is Not Private"
                },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = errorState.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (errorState.failingUrl.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorState.failingUrl,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Primary Action: Go Back to Safety (no silent bypass)
            Button(
                onClick = onGoBackToSafety,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .testTag("security_interstitial_go_back_safety")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Go Back to Safety",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }

            TextButton(
                onClick = { showTechnicalDetails = !showTechnicalDetails },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("security_interstitial_technical_toggle")
            ) {
                Text(
                    text = if (showTechnicalDetails) "Hide Technical Details" else "View Technical Details",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (showTechnicalDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = showTechnicalDetails) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("security_interstitial_technical_details")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Diagnostic Details",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = errorState.technicalDetails.ifBlank {
                                "Error code: ${errorState.errorCode} (${errorState.category.name})"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        errorState.certificate?.let { cert ->
                            val df = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
                            Text(
                                text = "Subject: ${cert.subjectCommonName}\n" +
                                    "Issuer: ${cert.issuerCommonName}\n" +
                                    "Valid: ${df.format(Date(cert.validFromMs))} – ${df.format(Date(cert.validUntilMs))}\n" +
                                    "SHA-256: ${cert.sha256Fingerprint.take(47)}...",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Silent bypass is disabled to protect your credentials and session integrity.",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentRed
                        )
                    }
                }
            }
        }
    }
}

/**
 * Actionable Offline / Captive Portal / Unstable Network error surface.
 * Reflects the real [NetworkSnapshot] verified by [com.example.network.RealConnectivityMonitor]
 * and informs the user that VEYRA will auto-reload once verified internet returns.
 */
@Composable
fun VeyraNetworkErrorOverlay(
    errorState: WebErrorState,
    networkSnapshot: NetworkSnapshot,
    onRetry: () -> Unit,
    onOpenCaptivePortal: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isOffline = networkSnapshot.status == ConnectionStatus.OFFLINE ||
        errorState.category == WebErrorCategory.OFFLINE
    val isCaptiveOrUnstable = networkSnapshot.status == ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE ||
        errorState.category == WebErrorCategory.CAPTIVE_PORTAL_OR_UNSTABLE

    val badgeColor = when (networkSnapshot.status) {
        ConnectionStatus.VERIFIED_ONLINE -> VeyraSuccessGreen
        ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE -> VeyraWarningAmber
        ConnectionStatus.OFFLINE -> VeyraErrorRed
    }

    val icon = when {
        isOffline -> Icons.Default.WifiOff
        isCaptiveOrUnstable -> Icons.Default.SignalWifiConnectedNoInternet4
        else -> Icons.Default.SignalWifiConnectedNoInternet4
    }

    val headline = when {
        isOffline -> "No Internet Connection"
        networkSnapshot.isCaptivePortal -> "Wi-Fi Sign-In Required"
        isCaptiveOrUnstable -> "Unstable Network Connection"
        else -> errorState.title.ifBlank { "Page Could Not Be Loaded" }
    }

    val bodyText = when {
        isOffline -> "Your device is currently offline. VEYRA will automatically reload this page as soon as verified internet returns."
        networkSnapshot.isCaptivePortal -> "You are connected to ${networkSnapshot.transport.label}, but this network requires you to sign in before accessing the internet."
        isCaptiveOrUnstable -> "${errorState.description}\nConnection probe could not confirm stable internet reachability (${networkSnapshot.detailReason.ifBlank { "unstable uplink" }})."
        else -> errorState.description
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.98f))
            .testTag("network_error_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .padding(20.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(badgeColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = networkSnapshot.status.label,
                        tint = badgeColor,
                        modifier = Modifier.size(30.dp)
                    )
                }

                // Real 3-state connection pill
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f)),
                    modifier = Modifier.testTag("network_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (networkSnapshot.isVerifying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.8.dp,
                                color = badgeColor
                            )
                        }
                        Text(
                            text = "${networkSnapshot.status.label} • ${networkSnapshot.transport.label}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = badgeColor
                        )
                    }
                }

                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (errorState.failingUrl.isNotBlank()) {
                    Text(
                        text = errorState.failingUrl,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.height(4.dp))

                if (networkSnapshot.isCaptivePortal || isCaptiveOrUnstable) {
                    Button(
                        onClick = onOpenCaptivePortal,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VeyraWarningAmber,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("network_error_captive_portal_button")
                    ) {
                        Icon(Icons.Default.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Sign in to Wi-Fi Network", fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onGoHome,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("network_error_home_button")
                    ) {
                        Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Home")
                    }
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("network_error_retry_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Now")
                    }
                }
            }
        }
    }
}
