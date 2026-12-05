package com.example.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

class AndroidPermissionChecker(private val context: Context) {

    fun checkStatus(): AndroidPermissionStatus {
        val camera = isGranted(Manifest.permission.CAMERA)
        val mic = isGranted(Manifest.permission.RECORD_AUDIO)
        val fineLoc = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarseLoc = isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)
        val notifRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val notifications = if (notifRequired) {
            isGranted(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        return AndroidPermissionStatus(
            cameraGranted = camera,
            microphoneGranted = mic,
            preciseLocationGranted = fineLoc,
            approximateLocationGranted = coarseLoc,
            notificationsGranted = notifications,
            notificationsRuntimeRequired = notifRequired
        )
    }

    fun isGranted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun missingPermissionsFor(types: Collection<WebsitePermissionType>): List<String> {
        val status = checkStatus()
        val missing = LinkedHashSet<String>()
        types.forEach { type ->
            when (type) {
                WebsitePermissionType.CAMERA -> if (!status.cameraGranted) {
                    missing.add(Manifest.permission.CAMERA)
                }
                WebsitePermissionType.MICROPHONE -> if (!status.microphoneGranted) {
                    missing.add(Manifest.permission.RECORD_AUDIO)
                }
                WebsitePermissionType.LOCATION -> if (!status.anyLocationGranted) {
                    missing.add(Manifest.permission.ACCESS_COARSE_LOCATION)
                    missing.add(Manifest.permission.ACCESS_FINE_LOCATION)
                }
                WebsitePermissionType.NOTIFICATIONS -> if (status.notificationsRuntimeRequired && !status.notificationsGranted) {
                    missing.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                else -> Unit
            }
        }
        return missing.toList()
    }

    fun openAppSettings(): Boolean {
        return try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
