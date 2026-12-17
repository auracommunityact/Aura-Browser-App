package com.example.ai.runtime

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Serializes all native llama.cpp lifecycle and prompt-inference operations so the shared
 * model handle & KV context are never accessed concurrently or torn down during an active turn.
 */
class AIInferenceQueue(
    private val nativeDispatcher: CoroutineDispatcher,
    private val onQueueDepthChanged: (Int) -> Unit = {}
) {
    private val nativeMutex = Mutex()
    private val pendingCounter = AtomicInteger(0)

    fun queuedCount(): Int = pendingCounter.get().coerceAtLeast(0)

    /**
     * Runs a native inference or lifecycle task strictly sequentially on [nativeDispatcher].
     * While waiting for the previous turn to finish, callers stay queued cleanly in FIFO order.
     */
    suspend fun <T> enqueue(block: suspend () -> T): T {
        val depthAfterJoin = pendingCounter.incrementAndGet()
        onQueueDepthChanged(depthAfterJoin)
        try {
            return nativeMutex.withLock {
                withContext(nativeDispatcher) {
                    block()
                }
            }
        } finally {
            val remaining = pendingCounter.decrementAndGet().coerceAtLeast(0)
            onQueueDepthChanged(remaining)
        }
    }

    /**
     * Serializes a suspend lifecycle operation (staging + validation + native load/unload)
     * without holding [nativeDispatcher] during file I/O.
     */
    suspend fun <T> enqueueLifecycle(block: suspend () -> T): T {
        return nativeMutex.withLock {
            block()
        }
    }

    /**
     * Dispatches a fast control action onto [nativeDispatcher] without acquiring [nativeMutex]
     * only when not blocking inference (e.g., unloading idle vision projector).
     */
    suspend fun <T> runOnNativeWorkerIfIdle(block: suspend () -> T): T? {
        if (!nativeMutex.tryLock()) return null
        return try {
            withContext(nativeDispatcher) {
                block()
            }
        } finally {
            nativeMutex.unlock()
        }
    }
}
