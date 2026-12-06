package com.example.downloads

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface ApkInstallEvent {
    data class Success(val packageName: String, val fileName: String) : ApkInstallEvent
    data class Cancelled(val fileName: String) : ApkInstallEvent
    data class Failed(val fileName: String, val reason: String) : ApkInstallEvent
}

/**
 * Receives official Android [PackageInstaller] session commit callbacks.
 *
 * - On `STATUS_PENDING_USER_ACTION`: launches Android's official system confirmation UI
 *   (NEVER bypasses user consent or performs silent installs).
 * - On `STATUS_SUCCESS`, `STATUS_FAILURE_ABORTED`, or error codes: emits structured [ApkInstallEvent]
 *   so VEYRA Browser can show clear feedback in the UI.
 */
class ApkInstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val fileName = intent.getStringExtra(EXTRA_FILE_NAME).orEmpty().ifBlank { "Package" }
        val pkgName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
            ?: intent.getStringExtra(EXTRA_EXPECTED_PACKAGE).orEmpty()
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }.onFailure {
                        emitEvent(
                            ApkInstallEvent.Failed(
                                fileName = fileName,
                                reason = "Could not open Android package installer confirmation dialog."
                            )
                        )
                    }
                } else {
                    emitEvent(
                        ApkInstallEvent.Failed(
                            fileName = fileName,
                            reason = "Android installer confirmation intent was missing."
                        )
                    )
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                emitEvent(ApkInstallEvent.Success(packageName = pkgName, fileName = fileName))
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                emitEvent(ApkInstallEvent.Cancelled(fileName = fileName))
            }

            else -> {
                emitEvent(
                    ApkInstallEvent.Failed(
                        fileName = fileName,
                        reason = mapInstallStatusError(status, message)
                    )
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_COMMIT = "com.veyra.aurastudio.action.APK_INSTALL_COMMIT"
        const val EXTRA_FILE_NAME = "extra_apk_file_name"
        const val EXTRA_EXPECTED_PACKAGE = "extra_expected_package"

        private val _events = MutableSharedFlow<ApkInstallEvent>(extraBufferCapacity = 8)
        val events: SharedFlow<ApkInstallEvent> = _events.asSharedFlow()

        internal fun emitEvent(event: ApkInstallEvent) {
            _events.tryEmit(event)
        }

        internal fun mapInstallStatusError(status: Int, rawMessage: String): String {
            return when (status) {
                PackageInstaller.STATUS_FAILURE_BLOCKED ->
                    "Installation was blocked by Android security or device policy."
                PackageInstaller.STATUS_FAILURE_CONFLICT ->
                    "Package conflicts with an existing app (different signature or incompatible update)."
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                    "This package is not compatible with your Android device or CPU architecture."
                PackageInstaller.STATUS_FAILURE_INVALID ->
                    "The package file is invalid, corrupted, or incomplete."
                PackageInstaller.STATUS_FAILURE_STORAGE ->
                    "Not enough storage space to install this app."
                else -> rawMessage.takeIf { it.isNotBlank() }
                    ?: "Android Package Installer could not complete installation."
            }
        }
    }
}
