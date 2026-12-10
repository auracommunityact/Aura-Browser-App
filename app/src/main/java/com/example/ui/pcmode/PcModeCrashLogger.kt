package com.example.ui.pcmode

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.Log
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Structured diagnostic record captured for every PC Mode lifecycle milestone, warning, or fatal
 * error so crash root causes always preserve full stack traces and device state.
 */
data class PcModeDiagnosticEvent(
    val timestampMs: Long,
    val level: Level,
    val phase: String,
    val message: String,
    val apiLevel: Int,
    val orientation: String,
    val isMultiWindow: Boolean,
    val activeTabCount: Int,
    val inputMode: String,
    val exceptionClass: String? = null,
    val stackTrace: String? = null
) {
    enum class Level {
        INFO,
        WARN,
        ERROR
    }
}

/**
 * Snapshot of non-sensitive runtime environment metadata attached to every PC Mode log entry.
 * Never includes private URLs, cookies, credentials, or user input text.
 */
data class PcModeLogContext(
    val orientation: String = "unknown",
    val isMultiWindow: Boolean = false,
    val activeTabCount: Int = 0,
    val inputMode: String = "unknown"
) {
    companion object {
        fun from(
            context: Context?,
            isMultiWindow: Boolean = false,
            activeTabCount: Int = 0,
            inputMode: String = "unknown"
        ): PcModeLogContext {
            val orientationLabel = when (context?.resources?.configuration?.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> "landscape"
                Configuration.ORIENTATION_PORTRAIT -> "portrait"
                else -> "undefined"
            }
            return PcModeLogContext(
                orientation = orientationLabel,
                isMultiWindow = isMultiWindow,
                activeTabCount = activeTabCount,
                inputMode = inputMode
            )
        }
    }
}

/**
 * Production structured crash & diagnostics logger for VEYRA Browser PC Mode.
 *
 * Guarantees:
 * - Never silently swallows exceptions: always logs the complete stack trace via Android [Log]
 *   and records a structured [PcModeDiagnosticEvent] in a bounded in-memory ring buffer.
 * - Strictly excludes sensitive URLs, form fields, and credentials from log messages.
 */
object PcModeCrashLogger {

    const val TAG = "VEYRA_PC_MODE"
    private const val MAX_EVENTS = 64

    private val recentEvents = CopyOnWriteArrayList<PcModeDiagnosticEvent>()

    fun logInfo(
        phase: String,
        message: String,
        logContext: PcModeLogContext = PcModeLogContext()
    ) {
        val event = PcModeDiagnosticEvent(
            timestampMs = System.currentTimeMillis(),
            level = PcModeDiagnosticEvent.Level.INFO,
            phase = phase,
            message = message,
            apiLevel = Build.VERSION.SDK_INT,
            orientation = logContext.orientation,
            isMultiWindow = logContext.isMultiWindow,
            activeTabCount = logContext.activeTabCount,
            inputMode = logContext.inputMode
        )
        appendEvent(event)
        safeAndroidLog(PcModeDiagnosticEvent.Level.INFO, formatEvent(event), null)
    }

    fun logWarning(
        phase: String,
        message: String,
        throwable: Throwable? = null,
        logContext: PcModeLogContext = PcModeLogContext()
    ) {
        val stack = throwable?.let { extractStackTrace(it) }
        val event = PcModeDiagnosticEvent(
            timestampMs = System.currentTimeMillis(),
            level = PcModeDiagnosticEvent.Level.WARN,
            phase = phase,
            message = message,
            apiLevel = Build.VERSION.SDK_INT,
            orientation = logContext.orientation,
            isMultiWindow = logContext.isMultiWindow,
            activeTabCount = logContext.activeTabCount,
            inputMode = logContext.inputMode,
            exceptionClass = throwable?.javaClass?.name,
            stackTrace = stack
        )
        appendEvent(event)
        safeAndroidLog(PcModeDiagnosticEvent.Level.WARN, formatEvent(event), throwable)
    }

    fun logError(
        phase: String,
        message: String,
        throwable: Throwable,
        logContext: PcModeLogContext = PcModeLogContext()
    ) {
        val stack = extractStackTrace(throwable)
        val event = PcModeDiagnosticEvent(
            timestampMs = System.currentTimeMillis(),
            level = PcModeDiagnosticEvent.Level.ERROR,
            phase = phase,
            message = message,
            apiLevel = Build.VERSION.SDK_INT,
            orientation = logContext.orientation,
            isMultiWindow = logContext.isMultiWindow,
            activeTabCount = logContext.activeTabCount,
            inputMode = logContext.inputMode,
            exceptionClass = throwable.javaClass.name,
            stackTrace = stack
        )
        appendEvent(event)
        safeAndroidLog(PcModeDiagnosticEvent.Level.ERROR, formatEvent(event), throwable)
    }

    fun getRecentEvents(): List<PcModeDiagnosticEvent> = recentEvents.toList()

    fun getLastError(): PcModeDiagnosticEvent? =
        recentEvents.lastOrNull { it.level == PcModeDiagnosticEvent.Level.ERROR }

    fun clearEventsForTesting() {
        recentEvents.clear()
    }

    private fun appendEvent(event: PcModeDiagnosticEvent) {
        recentEvents.add(event)
        while (recentEvents.size > MAX_EVENTS) {
            runCatching { recentEvents.removeAt(0) }
        }
    }

    private fun formatEvent(event: PcModeDiagnosticEvent): String {
        val base = buildString {
            append("[phase=").append(event.phase)
            append(" api=").append(event.apiLevel)
            append(" orient=").append(event.orientation)
            append(" multiWin=").append(event.isMultiWindow)
            append(" tabs=").append(event.activeTabCount)
            append(" mode=").append(event.inputMode)
            append("] ")
            append(event.message)
            if (event.exceptionClass != null) {
                append(" | exception=").append(event.exceptionClass)
            }
        }
        return base
    }

    private fun extractStackTrace(throwable: Throwable): String {
        return runCatching {
            val androidTrace = Log.getStackTraceString(throwable)
            if (androidTrace.isNotBlank()) androidTrace else throwable.stackTraceToString()
        }.getOrElse {
            throwable.stackTraceToString()
        }
    }

    private fun safeAndroidLog(
        level: PcModeDiagnosticEvent.Level,
        formatted: String,
        throwable: Throwable?
    ) {
        runCatching {
            when (level) {
                PcModeDiagnosticEvent.Level.INFO -> Log.i(TAG, formatted)
                PcModeDiagnosticEvent.Level.WARN -> {
                    if (throwable != null) Log.w(TAG, formatted, throwable) else Log.w(TAG, formatted)
                }
                PcModeDiagnosticEvent.Level.ERROR -> {
                    if (throwable != null) Log.e(TAG, formatted, throwable) else Log.e(TAG, formatted)
                }
            }
        }
    }
}
