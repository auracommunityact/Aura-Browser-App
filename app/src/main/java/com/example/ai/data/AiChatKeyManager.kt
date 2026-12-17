package com.example.ai.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface AiChatMasterKeyProvider {
    fun getOrCreateMasterKey(): SecretKey
}

/**
 * Hardware-backed Android Keystore AES-256-GCM master key provider that wraps the SQLCipher
 * database key stored inside `noBackupFilesDir`. Keys never leave the device.
 */
class AndroidKeystoreAiChatMasterKeyProvider(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : AiChatMasterKeyProvider {

    override fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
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

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "veyra_ai_chat_db_master_v1"
    }
}

internal class TestAiChatMasterKeyProvider : AiChatMasterKeyProvider {
    private val testKey = SecretKeySpec(ByteArray(32) { idx -> (idx * 7 + 19).toByte() }, "AES")
    override fun getOrCreateMasterKey(): SecretKey = testKey
}

/**
 * Generates and manages a 256-bit random SQLCipher key wrapped via AES-256-GCM and stored inside
 * [Context.getNoBackupFilesDir] with owner-only file permissions so backups and other apps cannot access it.
 */
class AiChatKeyManager(
    context: Context,
    private val masterKeyProvider: AiChatMasterKeyProvider = AndroidKeystoreAiChatMasterKeyProvider()
) {
    private val appContext = context.applicationContext
    private val secureRandom = SecureRandom()

    private val vaultDir: File
        get() = File(appContext.noBackupFilesDir, VAULT_DIR_NAME).apply {
            if (!exists()) {
                mkdirs()
                setReadable(false, false)
                setReadable(true, true)
                setWritable(false, false)
                setWritable(true, true)
                setExecutable(false, false)
                setExecutable(true, true)
            }
        }

    private val wrappedKeyFile: File
        get() = File(vaultDir, KEY_BLOB_FILENAME)

    @Synchronized
    fun getOrCreateDatabaseKeyBytes(): ByteArray {
        val masterKey = masterKeyProvider.getOrCreateMasterKey()
        val existingFile = wrappedKeyFile
        if (existingFile.exists() && existingFile.length() > GCM_IV_BYTES) {
            runCatching {
                val blob = existingFile.readBytes()
                if (blob.size > GCM_IV_BYTES + 16) {
                    val iv = blob.copyOfRange(0, GCM_IV_BYTES)
                    val ciphertext = blob.copyOfRange(GCM_IV_BYTES, blob.size)
                    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                    cipher.init(
                        Cipher.DECRYPT_MODE,
                        masterKey,
                        GCMParameterSpec(GCM_TAG_BITS, iv)
                    )
                    cipher.updateAAD(KEY_AAD)
                    val unwrapped = cipher.doFinal(ciphertext)
                    if (unwrapped.size == DB_KEY_BYTES) {
                        return unwrapped
                    }
                    unwrapped.fill(0)
                }
            }
        }

        val freshKey = ByteArray(DB_KEY_BYTES)
        secureRandom.nextBytes(freshKey)
        try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, masterKey)
            cipher.updateAAD(KEY_AAD)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(freshKey)
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)

            val tempFile = File(vaultDir, "$KEY_BLOB_FILENAME.tmp")
            FileOutputStream(tempFile).use { out ->
                out.write(combined)
                out.fd.sync()
            }
            tempFile.setReadable(false, false)
            tempFile.setReadable(true, true)
            tempFile.setWritable(false, false)
            tempFile.setWritable(true, true)
            if (existingFile.exists()) existingFile.delete()
            if (!tempFile.renameTo(existingFile)) {
                tempFile.copyTo(existingFile, overwrite = true)
                tempFile.delete()
            }
            existingFile.setReadable(false, false)
            existingFile.setReadable(true, true)
            existingFile.setWritable(false, false)
            existingFile.setWritable(true, true)
            return freshKey.copyOf()
        } finally {
            freshKey.fill(0)
        }
    }

    fun hasPersistedKeyBlob(): Boolean = wrappedKeyFile.exists() && wrappedKeyFile.length() > GCM_IV_BYTES

    companion object {
        private const val VAULT_DIR_NAME = "veyra_ai_vault"
        private const val KEY_BLOB_FILENAME = "chat_db_key.bin"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val DB_KEY_BYTES = 32
        private val KEY_AAD = "veyra-ai-chat-db:v1".toByteArray(Charsets.UTF_8)
    }
}
