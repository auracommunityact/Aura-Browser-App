package com.example.ghost

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pluggable ephemeral session key provider for [GhostDownloadVault].
 * Production uses Android Keystore (`AndroidKeyStore`) with ephemeral AES-256-GCM keys
 * bound to a single Ghost Mode session and destroyed when the session terminates.
 */
interface GhostKeyProvider {
    fun getOrCreateSessionKey(sessionId: String): SecretKey
    fun destroySessionKey(sessionId: String)
    fun destroyAllGhostKeys()
}

class AndroidKeystoreGhostKeyProvider : GhostKeyProvider {

    override fun getOrCreateSessionKey(sessionId: String): SecretKey {
        val alias = aliasFor(sessionId)
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun destroySessionKey(sessionId: String) {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val alias = aliasFor(sessionId)
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        }
    }

    override fun destroyAllGhostKeys() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val aliases = ks.aliases().toList()
            aliases.filter { it.startsWith(ALIAS_PREFIX) }.forEach { alias ->
                runCatching { ks.deleteEntry(alias) }
            }
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        internal const val ALIAS_PREFIX = "veyra_ghost_temp_key_"
        fun aliasFor(sessionId: String): String = "$ALIAS_PREFIX${sessionId.take(24)}"
    }
}

/**
 * In-memory AES-256-GCM key provider used ONLY when AndroidKeyStore is unavailable (e.g. JVM Robolectric tests).
 * Never persists keys to disk.
 */
class InMemoryGhostKeyProvider : GhostKeyProvider {
    private val keys = LinkedHashMap<String, SecretKey>()

    @Synchronized
    override fun getOrCreateSessionKey(sessionId: String): SecretKey {
        return keys.getOrPut(sessionId) {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            SecretKeySpec(bytes, "AES")
        }
    }

    @Synchronized
    override fun destroySessionKey(sessionId: String) {
        keys.remove(sessionId)
    }

    @Synchronized
    override fun destroyAllGhostKeys() {
        keys.clear()
    }
}

/**
 * Dedicated encrypted **temporary** download storage for VEYRA GHOST MODE.
 *
 * Strict isolation guarantees:
 * - Stored strictly under `filesDir/veyra_ghost_temp/downloads/` (NEVER in `VeyraPrivateStorage/`
 *   and NEVER in Room's normal `downloads` table or public Downloads).
 * - Encrypted at rest with an ephemeral AES-256-GCM session key stored in Android Keystore.
 * - Automatically wiped (files + ephemeral Keystore key) whenever the Ghost session expires,
 *   closes, executes Ghost Panic, or recovers after process death/reboot.
 */
class GhostDownloadVault(
    private val context: Context,
    private val keyProvider: GhostKeyProvider = createDefaultKeyProvider()
) {
    private val appContext = context.applicationContext
    private val _entries = MutableStateFlow<List<GhostDownloadEntry>>(emptyList())
    val entries: StateFlow<List<GhostDownloadEntry>> = _entries.asStateFlow()

    fun getGhostRootDir(): File = File(appContext.filesDir, GHOST_TEMP_ROOT_DIR)

    fun getDownloadsDir(): File = File(getGhostRootDir(), GHOST_DOWNLOADS_SUBDIR).apply { mkdirs() }

    /**
     * Encrypts [inputStream] into a temporary `.genc` file bound to [sessionId].
     * Uses atomic staging (`.tmp` -> rename) so interrupted writes never leave partial entries.
     */
    suspend fun storeEncryptedDownload(
        sessionId: String,
        fileName: String,
        mimeType: String,
        sourceHost: String,
        inputStream: InputStream
    ): Result<GhostDownloadEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeDisplayName(fileName)
            val entryId = UUID.randomUUID().toString()
            val dir = getDownloadsDir()
            val tmpFile = File(dir, "$entryId.genc.tmp")
            val finalFile = File(dir, "$entryId.genc")

            val plaintext = inputStream.use { readStreamBytesCapped(it) }
            try {
                val key = keyProvider.getOrCreateSessionKey(sessionId)
                val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                cipher.updateAAD(aadBytes(sessionId, entryId))
                val ciphertext = cipher.doFinal(plaintext)

                tmpFile.outputStream().use { out ->
                    out.write(MAGIC_HEADER)
                    out.write(iv.size)
                    out.write(iv)
                    out.write(ciphertext)
                    out.flush()
                }
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }

                val entry = GhostDownloadEntry(
                    id = entryId,
                    sessionId = sessionId,
                    fileName = safeName,
                    mimeType = mimeType.ifBlank { "application/octet-stream" },
                    plaintextSizeBytes = plaintext.size.toLong(),
                    encryptedFilePath = finalFile.absolutePath,
                    sourceHost = sourceHost
                )
                _entries.value = listOf(entry) + _entries.value
                entry
            } catch (t: Throwable) {
                tmpFile.delete()
                finalFile.delete()
                throw t
            } finally {
                plaintext.fill(0)
            }
        }
    }

    /**
     * Decrypts a temporary Ghost download directly into [outputStream] (used for authenticated
     * preview, export, or verified promotion into VEYRA PRIVATE STORAGE).
     */
    suspend fun decryptToStream(entry: GhostDownloadEntry, outputStream: OutputStream): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val decrypted = decryptBytes(entry).getOrThrow()
                try {
                    outputStream.write(decrypted)
                    outputStream.flush()
                    decrypted.size.toLong()
                } finally {
                    decrypted.fill(0)
                }
            }
        }

    suspend fun decryptBytes(entry: GhostDownloadEntry): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(entry.encryptedFilePath)
            require(file.exists() && file.canonicalPath.startsWith(getDownloadsDir().canonicalPath + File.separator)) {
                "Ghost download file no longer exists or is outside vault."
            }
            val raw = file.readBytes()
            require(raw.size > MAGIC_HEADER.size + 1 + 12) { "Corrupted encrypted Ghost download." }
            for (i in MAGIC_HEADER.indices) {
                require(raw[i] == MAGIC_HEADER[i]) { "Invalid Ghost download envelope header." }
            }
            val ivLen = raw[MAGIC_HEADER.size].toInt() and 0xFF
            require(ivLen in 12..16 && raw.size > MAGIC_HEADER.size + 1 + ivLen) {
                "Invalid Ghost download IV length."
            }
            val ivStart = MAGIC_HEADER.size + 1
            val iv = raw.copyOfRange(ivStart, ivStart + ivLen)
            val ciphertext = raw.copyOfRange(ivStart + ivLen, raw.size)

            val key = keyProvider.getOrCreateSessionKey(entry.sessionId)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aadBytes(entry.sessionId, entry.id))
            cipher.doFinal(ciphertext)
        }
    }

    /**
     * Securely deletes a single temporary Ghost download entry after overwriting its encrypted bytes.
     */
    suspend fun deleteEntry(entryId: String): Boolean = withContext(Dispatchers.IO) {
        val target = _entries.value.firstOrNull { it.id == entryId } ?: return@withContext false
        secureDeleteFile(File(target.encryptedFilePath))
        _entries.value = _entries.value.filterNot { it.id == entryId }
        true
    }

    /**
     * Destroys all temporary downloads and the ephemeral encryption key for [sessionId].
     * NEVER touches VEYRA PRIVATE STORAGE.
     */
    fun destroySessionVault(sessionId: String) {
        val remaining = ArrayList<GhostDownloadEntry>()
        for (entry in _entries.value) {
            if (entry.sessionId == sessionId) {
                secureDeleteFile(File(entry.encryptedFilePath))
            } else {
                remaining.add(entry)
            }
        }
        _entries.value = remaining
        keyProvider.destroySessionKey(sessionId)
    }

    /**
     * Complete emergency / startup wipe of ALL temporary Ghost Mode files and ephemeral keys.
     * Guaranteed NEVER to touch `VeyraPrivateStorage/`.
     */
    fun wipeAllTemporaryGhostData() {
        _entries.value = emptyList()
        val ghostDir = getGhostRootDir()
        if (ghostDir.exists()) {
            ghostDir.walkBottomUp().forEach { file ->
                if (file.isFile) {
                    secureDeleteFile(file)
                } else if (file != ghostDir) {
                    file.delete()
                }
            }
            ghostDir.deleteRecursively()
        }
        // Also securely overwrite and sweep ephemeral share/SAF preview temp dirs
        listOf("veyra_private_share_tmp", "veyra_private_saf_tmp").forEach { tmpName ->
            val tmpDir = File(appContext.cacheDir, tmpName)
            if (tmpDir.exists()) {
                tmpDir.walkBottomUp().forEach { file ->
                    if (file.isFile) {
                        secureDeleteFile(file)
                    } else if (file != tmpDir) {
                        file.delete()
                    }
                }
                tmpDir.deleteRecursively()
            }
        }
        keyProvider.destroyAllGhostKeys()
    }

    private fun aadBytes(sessionId: String, entryId: String): ByteArray {
        return "ghost:$sessionId:$entryId".toByteArray(Charsets.UTF_8)
    }

    private fun sanitizeDisplayName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim()
        return cleaned.ifBlank { "ghost_download_${System.currentTimeMillis()}" }.take(120)
    }

    companion object {
        const val GHOST_TEMP_ROOT_DIR = "veyra_ghost_temp"
        private const val GHOST_DOWNLOADS_SUBDIR = "downloads"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private val MAGIC_HEADER = byteArrayOf('V'.code.toByte(), 'G'.code.toByte(), 'D'.code.toByte(), '1'.code.toByte())

        fun createDefaultKeyProvider(): GhostKeyProvider {
            return runCatching {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                AndroidKeystoreGhostKeyProvider()
            }.getOrElse {
                InMemoryGhostKeyProvider()
            }
        }

        internal fun secureDeleteFile(file: File) {
            runCatching {
                if (file.exists() && file.isFile) {
                    val len = file.length().coerceAtMost(2 * 1024 * 1024L).toInt()
                    if (len > 0) {
                        file.outputStream().use { out ->
                            out.write(ByteArray(len))
                            out.flush()
                        }
                    }
                }
            }
            runCatching { file.delete() }
        }

        fun readStreamBytesCapped(stream: InputStream, maxBytes: Int = 50 * 1024 * 1024): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                require(total <= maxBytes) { "Ghost download exceeds temporary encrypted vault cap." }
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }
}
