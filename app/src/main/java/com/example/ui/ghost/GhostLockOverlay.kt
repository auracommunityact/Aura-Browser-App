package com.example.ui.ghost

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import com.example.ghost.AuthOutcome
import com.example.ghost.BiometricAvailability
import com.example.ghost.VeyraSecurityAuthManager
import com.example.ui.theme.VeyraElectricCyan
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraPrivateAccent
import com.example.ui.theme.VeyraPrivateBackground
import com.example.ui.theme.VeyraPrivateBorder
import com.example.ui.theme.VeyraPrivateOnSurface
import com.example.ui.theme.VeyraPrivateOnSurfaceVariant
import com.example.ui.theme.VeyraPrivateSurface

/**
 * Full-screen obsidian-violet security gate shared by **Ghost Lock** (preserving active private
 * webpages in memory without unloading them) and **VEYRA Private Storage**.
 */
@Composable
fun GhostSecurityLockOverlay(
    title: String,
    subtitle: String,
    authManager: VeyraSecurityAuthManager,
    biometricEnabled: Boolean,
    pinConfigured: Boolean,
    showGhostPanicAction: Boolean = false,
    secondaryActionLabel: String? = null,
    onAuthenticated: () -> Unit,
    onGhostPanic: (() -> Unit)? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val biometricAvailability = remember(authManager, biometricEnabled) {
        authManager.getBiometricAvailability()
    }
    val canLaunchBiometric = biometricEnabled &&
        activity != null &&
        (biometricAvailability == BiometricAvailability.AVAILABLE || authManager.canUseDeviceCredential())

    var pinInput by remember { mutableStateOf("") }
    var statusError by remember { mutableStateOf<String?>(null) }
    var autoPrompted by remember { mutableStateOf(false) }

    fun triggerBiometric() {
        val host = activity ?: run {
            statusError = "Biometric prompt unavailable in current context."
            return
        }
        statusError = null
        authManager.authenticateWithBiometric(
            activity = host,
            title = title,
            subtitle = subtitle
        ) { outcome ->
            when (outcome) {
                AuthOutcome.Success -> onAuthenticated()
                AuthOutcome.Cancelled -> statusError = "Authentication cancelled. Use biometrics or PIN to unlock."
                is AuthOutcome.Failed -> statusError = outcome.message
                is AuthOutcome.HardwareUnavailable -> statusError = outcome.message
            }
        }
    }

    fun submitPin() {
        when (val outcome = authManager.verifyPin(pinInput)) {
            AuthOutcome.Success -> {
                pinInput = ""
                statusError = null
                onAuthenticated()
            }
            is AuthOutcome.Failed -> {
                pinInput = ""
                statusError = outcome.message
            }
            is AuthOutcome.HardwareUnavailable -> statusError = outcome.message
            AuthOutcome.Cancelled -> Unit
        }
    }

    LaunchedEffect(canLaunchBiometric) {
        if (canLaunchBiometric && !autoPrompted) {
            autoPrompted = true
            triggerBiometric()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        VeyraPrivateBackground,
                        Color(0xFF0E1024),
                        VeyraPrivateBackground
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
            .testTag("ghost_security_lock_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            shape = RoundedCornerShape(28.dp),
            color = VeyraPrivateSurface,
            border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.42f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = VeyraPrivateAccent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, VeyraPrivateAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Protected lock icon",
                            tint = VeyraPrivateAccent,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = VeyraPrivateOnSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = VeyraPrivateOnSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (canLaunchBiometric) {
                    Button(
                        onClick = { triggerBiometric() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("ghost_lock_biometric_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VeyraPrivateAccent,
                            contentColor = VeyraPrivateBackground
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unlock with Biometrics", fontWeight = FontWeight.SemiBold)
                    }
                } else if (biometricEnabled && !pinConfigured) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VeyraElectricCyan.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, VeyraElectricCyan.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "Biometric hardware is not enrolled on this device. Set a VEYRA PIN in Ghost Control Center or enroll biometrics in Android Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VeyraPrivateOnSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Button(
                        onClick = onAuthenticated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ghost_lock_continue_no_hw_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VeyraElectricCyan,
                            contentColor = VeyraPrivateBackground
                        )
                    ) {
                        Text("Continue (No Device Lock Enrolled)", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (pinConfigured) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { raw ->
                            pinInput = raw.filter { it.isDigit() }.take(8)
                            statusError = null
                        },
                        label = { Text("VEYRA PIN", color = VeyraPrivateOnSurfaceVariant) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Pin,
                                contentDescription = null,
                                tint = VeyraElectricCyan
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitPin() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VeyraElectricCyan,
                            unfocusedBorderColor = VeyraPrivateBorder,
                            focusedTextColor = VeyraPrivateOnSurface,
                            unfocusedTextColor = VeyraPrivateOnSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ghost_lock_pin_input")
                    )

                    OutlinedButton(
                        onClick = { submitPin() },
                        enabled = pinInput.length >= 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ghost_lock_pin_submit"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VeyraElectricCyan.copy(alpha = 0.65f))
                    ) {
                        Text("Unlock with PIN", color = VeyraElectricCyan, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (!statusError.isNullOrBlank()) {
                    Text(
                        text = statusError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = VeyraErrorRed,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("ghost_lock_error_text")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showGhostPanicAction && onGhostPanic != null) {
                        OutlinedButton(
                            onClick = onGhostPanic,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ghost_lock_panic_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.65f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = VeyraErrorRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Ghost Panic", color = VeyraErrorRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ghost_lock_secondary_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VeyraPrivateBorder)
                        ) {
                            Text(secondaryActionLabel, color = VeyraPrivateOnSurface)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = VeyraPrivateOnSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Hidden from Android Recent Apps",
                        style = MaterialTheme.typography.labelSmall,
                        color = VeyraPrivateOnSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun GhostPinSetupDialog(
    hasExistingPin: Boolean,
    onSavePin: (String) -> Result<Unit>,
    onClearPin: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VeyraPrivateSurface,
        title = {
            Text(
                text = if (hasExistingPin) "Update VEYRA Security PIN" else "Set VEYRA Security PIN",
                color = VeyraPrivateOnSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Protects both Ghost Lock and VEYRA Private Storage using PBKDF2-HMAC-SHA256.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeyraPrivateOnSurfaceVariant
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8); errorText = null },
                    label = { Text("New PIN (4–8 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_setup_input")
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { confirmPin = it.filter(Char::isDigit).take(8); errorText = null },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_setup_confirm_input")
                )
                if (!errorText.isNullOrBlank()) {
                    Text(errorText.orEmpty(), color = VeyraErrorRed, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pin.length !in 4..8) {
                        errorText = "PIN must be 4 to 8 digits."
                    } else if (pin != confirmPin) {
                        errorText = "PIN entries do not match."
                    } else {
                        val res = onSavePin(pin)
                        res.onSuccess { onDismiss() }
                            .onFailure { errorText = it.message ?: "Unable to save PIN" }
                    }
                },
                modifier = Modifier.testTag("pin_setup_save_button")
            ) {
                Text("Save PIN")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasExistingPin) {
                    TextButton(
                        onClick = {
                            onClearPin()
                            onDismiss()
                        },
                        modifier = Modifier.testTag("pin_setup_clear_button")
                    ) {
                        Text("Remove PIN", color = VeyraErrorRed)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

/**
 * Prompts biometric authentication (with optional VEYRA PIN fallback) before performing
 * a sensitive security change such as turning off biometric lock.
 */
@Composable
fun SecurityReauthConfirmDialog(
    title: String,
    subtitle: String,
    authManager: VeyraSecurityAuthManager,
    biometricEnabled: Boolean,
    pinConfigured: Boolean,
    onConfirmed: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val biometricAvailability = remember(authManager, biometricEnabled) {
        authManager.getBiometricAvailability()
    }
    val canLaunchBiometric = biometricEnabled &&
        activity != null &&
        (biometricAvailability == BiometricAvailability.AVAILABLE || authManager.canUseDeviceCredential())

    var pinInput by remember { mutableStateOf("") }
    var statusError by remember { mutableStateOf<String?>(null) }

    fun triggerBiometric() {
        val host = activity ?: run {
            statusError = "Biometric prompt unavailable in current context."
            return
        }
        statusError = null
        authManager.authenticateWithBiometric(
            activity = host,
            title = title,
            subtitle = subtitle
        ) { outcome ->
            when (outcome) {
                AuthOutcome.Success -> onConfirmed()
                AuthOutcome.Cancelled -> statusError = "Confirmation cancelled."
                is AuthOutcome.Failed -> statusError = outcome.message
                is AuthOutcome.HardwareUnavailable -> statusError = outcome.message
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 400.dp)
                .testTag("security_reauth_confirm_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (canLaunchBiometric) {
                    Button(
                        onClick = { triggerBiometric() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reauth_confirm_biometric_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Verify with Biometrics")
                    }
                }
                if (pinConfigured) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { raw ->
                            pinInput = raw.filter(Char::isDigit).take(8)
                            statusError = null
                        },
                        label = { Text("VEYRA PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reauth_confirm_pin_input")
                    )
                }
                if (!statusError.isNullOrBlank()) {
                    Text(
                        text = statusError.orEmpty(),
                        color = VeyraErrorRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("reauth_confirm_error_text")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    if (pinConfigured) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                when (val outcome = authManager.verifyPin(pinInput)) {
                                    AuthOutcome.Success -> onConfirmed()
                                    is AuthOutcome.Failed -> {
                                        pinInput = ""
                                        statusError = outcome.message
                                    }
                                    is AuthOutcome.HardwareUnavailable -> statusError = outcome.message
                                    AuthOutcome.Cancelled -> Unit
                                }
                            },
                            enabled = pinInput.length >= 4,
                            modifier = Modifier.testTag("reauth_confirm_pin_button")
                        ) {
                            Text("Verify PIN")
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun android.content.Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is android.content.ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

