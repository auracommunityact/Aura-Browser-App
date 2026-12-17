package com.example.ai.nativebridge

/**
 * Callback invoked synchronously on the native worker thread while tokens stream from llama.cpp.
 * Kept via ProGuard rules in app/proguard-rules.pro.
 */
interface TokenStreamCallback {
    fun onTokenBytes(bytes: ByteArray)
    fun onGenerationStats(promptTokens: Int, generatedTokens: Int, prefillMs: Long, decodeMs: Long)
}

/**
 * Abstraction over JNI bindings so runtime orchestration, memory guards, and cancellation
 * can be unit-tested cleanly on JVM/Robolectric as well as executed on ARM64 hardware.
 */
interface LlamaNativeBridge {
    val isLibraryLoaded: Boolean
    val loadFailureReason: String?

    fun initBackend(): Boolean
    fun getRuntimeInfo(): String
    fun getLastError(): String
    fun loadModel(
        modelPath: String,
        nCtx: Int,
        nBatch: Int,
        nThreads: Int,
        useMmap: Boolean
    ): Long

    fun getLoadedModelInfo(handle: Long): String
    fun generateText(
        handle: Long,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: TokenStreamCallback
    ): Int

    fun generateWithImage(
        handle: Long,
        mmprojPath: String,
        rgbBytes: ByteArray,
        imageWidth: Int,
        imageHeight: Int,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        keepMmprojLoaded: Boolean,
        callback: TokenStreamCallback
    ): Int {
        return -20
    }

    fun unloadVisionProjector(handle: Long) {}

    fun cancelGeneration()
    fun unloadModel(handle: Long)
}

/**
 * Real JNI bridge backed by libveyra_llama_jni.so (arm64-v8a, 16 KB page-size aligned).
 */
object VeyraLlamaNative : LlamaNativeBridge {

    const val PINNED_LLAMA_CPP_COMMIT = "04eb4c446d22b63449d5dc41c038987d4d8cc3a6"

    private val loadResult: Result<Unit> = runCatching {
        System.loadLibrary("veyra_llama_jni")
    }

    override val isLibraryLoaded: Boolean
        get() = loadResult.isSuccess

    override val loadFailureReason: String?
        get() = loadResult.exceptionOrNull()?.let { err ->
            "${err.javaClass.simpleName}: ${err.message ?: "Failed to load native library veyra_llama_jni"}"
        }

    override fun initBackend(): Boolean {
        if (!isLibraryLoaded) return false
        return nativeInitBackend()
    }

    override fun getRuntimeInfo(): String {
        if (!isLibraryLoaded) {
            return "Native library not loaded (${loadFailureReason ?: "unknown error"})"
        }
        return nativeGetRuntimeInfo()
    }

    override fun getLastError(): String {
        if (!isLibraryLoaded) {
            return loadFailureReason ?: "Native library not loaded"
        }
        return nativeGetLastError()
    }

    override fun loadModel(
        modelPath: String,
        nCtx: Int,
        nBatch: Int,
        nThreads: Int,
        useMmap: Boolean
    ): Long {
        if (!isLibraryLoaded) return 0L
        return nativeLoadModel(modelPath, nCtx, nBatch, nThreads, useMmap)
    }

    override fun getLoadedModelInfo(handle: Long): String {
        if (!isLibraryLoaded || handle == 0L) return ""
        return nativeGetLoadedModelInfo(handle)
    }

    override fun generateText(
        handle: Long,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: TokenStreamCallback
    ): Int {
        if (!isLibraryLoaded || handle == 0L) return -1
        return nativeGenerateText(handle, systemPrompt, userPrompt, maxTokens, temperature, callback)
    }

    override fun generateWithImage(
        handle: Long,
        mmprojPath: String,
        rgbBytes: ByteArray,
        imageWidth: Int,
        imageHeight: Int,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        keepMmprojLoaded: Boolean,
        callback: TokenStreamCallback
    ): Int {
        if (!isLibraryLoaded || handle == 0L) return -1
        return nativeGenerateWithImage(
            handle = handle,
            mmprojPath = mmprojPath,
            rgbBytes = rgbBytes,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            maxTokens = maxTokens,
            temperature = temperature,
            keepMmprojLoaded = keepMmprojLoaded,
            callback = callback
        )
    }

    override fun unloadVisionProjector(handle: Long) {
        if (!isLibraryLoaded || handle == 0L) return
        nativeUnloadVisionProjector(handle)
    }

    override fun cancelGeneration() {
        if (!isLibraryLoaded) return
        nativeCancelGeneration()
    }

    override fun unloadModel(handle: Long) {
        if (!isLibraryLoaded || handle == 0L) return
        nativeUnloadModel(handle)
    }

    private external fun nativeInitBackend(): Boolean
    private external fun nativeGetRuntimeInfo(): String
    private external fun nativeGetLastError(): String
    private external fun nativeLoadModel(
        modelPath: String,
        nCtx: Int,
        nBatch: Int,
        nThreads: Int,
        useMmap: Boolean
    ): Long

    private external fun nativeGetLoadedModelInfo(handle: Long): String
    private external fun nativeGenerateText(
        handle: Long,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: TokenStreamCallback
    ): Int

    private external fun nativeGenerateWithImage(
        handle: Long,
        mmprojPath: String,
        rgbBytes: ByteArray,
        imageWidth: Int,
        imageHeight: Int,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        keepMmprojLoaded: Boolean,
        callback: TokenStreamCallback
    ): Int

    private external fun nativeUnloadVisionProjector(handle: Long)
    private external fun nativeCancelGeneration()
    private external fun nativeUnloadModel(handle: Long)
}
