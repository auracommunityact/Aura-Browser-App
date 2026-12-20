package com.example.passwords

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import java.security.SecureRandom
import java.util.UUID

/**
 * Single login credential stored inside the encrypted on-device Saved Passwords vault.
 *
 * Security invariants:
 * - Never written in plaintext to disk, Room, SharedPreferences, DataStore, or logs.
 * - Never synced to cloud or included in Ghost temporary session directories.
 */
data class SavedPasswordEntry(
    val id: String = UUID.randomUUID().toString(),
    val siteTitle: String,
    val siteUrl: String,
    val username: String,
    val password: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val displayHost: String
        get() = normalizeHost(siteUrl).ifBlank { siteTitle.ifBlank { "Saved login" } }

    companion object {
        fun normalizeHost(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            val withoutScheme = trimmed
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringAfter('@')
                .substringBefore(':')
                .lowercase()
                .removePrefix("www.")
            return withoutScheme
        }
    }
}

/**
 * Cryptographically random password generator using [SecureRandom].
 */
object PasswordGenerator {
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#$%^&*-_=+"
    private val ALL = UPPER + LOWER + DIGITS + SYMBOLS
    private val secureRandom = SecureRandom()

    fun generate(length: Int = 18): String {
        val targetLength = length.coerceIn(12, 32)
        val chars = CharArray(targetLength)
        chars[0] = UPPER[secureRandom.nextInt(UPPER.length)]
        chars[1] = LOWER[secureRandom.nextInt(LOWER.length)]
        chars[2] = DIGITS[secureRandom.nextInt(DIGITS.length)]
        chars[3] = SYMBOLS[secureRandom.nextInt(SYMBOLS.length)]
        for (i in 4 until targetLength) {
            chars[i] = ALL[secureRandom.nextInt(ALL.length)]
        }
        // Fisher-Yates shuffle
        for (i in chars.lastIndex downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }
}

/**
 * Copies sensitive credentials with Android 13+ [ClipDescription.EXTRA_IS_SENSITIVE]
 * and schedules automatic clipboard clearing after [AUTO_CLEAR_DELAY_MS].
 */
object SensitiveClipboardHelper {
    const val AUTO_CLEAR_DELAY_MS = 30_000L

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private var pendingClearRunnable: Runnable? = null

    fun copySensitive(context: Context, label: String, value: String, autoClear: Boolean = true) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, value)
        if (autoClear && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)

        pendingClearRunnable?.let { mainHandler.removeCallbacks(it) }
        if (autoClear) {
            val runnable = Runnable {
                runCatching {
                    val current = clipboard.primaryClip
                    val matches = current != null && current.itemCount > 0 &&
                        current.getItemAt(0).text?.toString() == value
                    if (matches) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            clipboard.clearPrimaryClip()
                        } else {
                            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                        }
                    }
                }
            }
            pendingClearRunnable = runnable
            mainHandler.postDelayed(runnable, AUTO_CLEAR_DELAY_MS)
        }
    }
}
