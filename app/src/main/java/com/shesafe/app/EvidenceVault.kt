package com.shesafe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Private, encrypted, user-initiated evidence-photo storage. No automatic capture or upload. */
object EvidenceVault {
    private const val KEY_ALIAS = "shesafe_evidence_aes_key"
    private const val STORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    data class EvidenceItem(val file: File, val capturedAt: Long)

    private const val RETENTION_KEY = "evidence_retention_limit"
    private val RETENTION_OPTIONS = setOf(10, 25, 50, 100)

    fun retentionLimit(context: Context): Int =
        runCatching { SecureStorage.preferences(context).getInt(RETENTION_KEY, 50) }
            .getOrDefault(50).let { if (it in RETENTION_OPTIONS) it else 50 }

    /** Deletes oldest encrypted items first and retains the configured newest items. */
    @Synchronized
    fun applyRetention(context: Context, limit: Int = retentionLimit(context)): Boolean {
        if (limit !in RETENTION_OPTIONS) return false
        val excess = EvidenceRetentionPolicy.filesToDelete(list(context), limit)
        var success = true
        excess.forEach { if (!delete(context, it.file)) success = false }
        return success && list(context).size <= limit
    }

    @Synchronized
    fun setRetentionLimit(context: Context, limit: Int): Boolean {
        if (limit !in RETENTION_OPTIONS) return false
        val saved = runCatching {
            SecureStorage.preferences(context).edit().putInt(RETENTION_KEY, limit).commit()
        }.getOrDefault(false)
        return saved && applyRetention(context, limit)
    }


    @Synchronized
    fun savePhoto(context: Context, bitmap: Bitmap): Boolean {
        return try {
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) return false
            encryptAndWrite(context, output.toByteArray(), "evidence_")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Removes interrupted plaintext audio recordings and incomplete encrypted writes.
     * Call when the evidence screen is opened, before the user starts a new recording.
     */
    @Synchronized
    fun cleanupTemporaryFiles(context: Context): Boolean {
        var success = true
        val cachedAudio = context.cacheDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("evidence_audio_") && it.name.endsWith(".m4a") }
            ?: emptyList()
        cachedAudio.forEach { if (!it.delete()) success = false }

        val interruptedWrites = directory(context).listFiles()
            ?.filter { it.isFile && it.name.endsWith(".tmp") }
            ?: emptyList()
        interruptedWrites.forEach { if (!it.delete()) success = false }
        return success
    }

    @Synchronized
    fun saveAudio(context: Context, audioBytes: ByteArray): Boolean {
        if (audioBytes.isEmpty()) return false
        return encryptAndWrite(context, audioBytes.copyOf(), "evidence_audio_")
    }

    /**
     * Writes authenticated ciphertext through a same-directory temporary file.
     * Plaintext and ciphertext working buffers are cleared on every exit path.
     */
    private fun encryptAndWrite(context: Context, plain: ByteArray, prefix: String): Boolean {
        var encrypted: ByteArray? = null
        var temporary: File? = null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val ciphertext = cipher.doFinal(plain)
            encrypted = ciphertext
            val evidenceDirectory = directory(context)
            if (!evidenceDirectory.isDirectory) return false
            val destination = File(evidenceDirectory, prefix + java.util.UUID.randomUUID() + ".enc")
            val tempFile = File(evidenceDirectory, destination.name + ".tmp")
            temporary = tempFile
            FileOutputStream(tempFile).use { stream ->
                stream.write(cipher.iv.size)
                stream.write(cipher.iv)
                stream.write(ciphertext)
                stream.fd.sync()
            }
            if (!tempFile.renameTo(destination)) return false
            true
        } catch (_: Exception) {
            false
        } finally {
            plain.fill(0)
            encrypted?.fill(0)
            temporary?.let { if (it.exists()) it.delete() }
        }
    }

    @Synchronized
    fun loadAudio(context: Context, file: File): ByteArray? {
        if (!file.name.startsWith("evidence_audio_")) return null
        return decryptFile(context, file)
    }

    private fun decryptFile(context: Context, file: File): ByteArray? {
        var fileBytes: ByteArray? = null
        var iv: ByteArray? = null
        var ciphertext: ByteArray? = null
        return try {
            val safeParent = directory(context).canonicalFile
            val candidate = file.canonicalFile
            if (candidate.parentFile != safeParent || !candidate.name.endsWith(".enc")) return null
            val bytes = candidate.readBytes()
            fileBytes = bytes
            val ivSize = bytes.firstOrNull()?.toInt()?.and(0xff) ?: return null
            if (ivSize !in 12..16 || bytes.size <= ivSize + 1) return null
            val nonce = bytes.copyOfRange(1, 1 + ivSize)
            iv = nonce
            val encrypted = bytes.copyOfRange(1 + ivSize, bytes.size)
            ciphertext = encrypted
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, nonce))
            cipher.doFinal(encrypted)
        } catch (_: Exception) {
            null
        } finally {
            fileBytes?.fill(0)
            iv?.fill(0)
            ciphertext?.fill(0)
        }
    }

    @Synchronized
    fun loadPhoto(context: Context, file: File): Bitmap? {
        // Keep media types isolated: audio ciphertext must never enter the image decoder.
        if (!file.name.startsWith("evidence_") || file.name.startsWith("evidence_audio_")) return null
        val plain = decryptFile(context, file) ?: return null
        return try {
            BitmapFactory.decodeByteArray(plain, 0, plain.size)
        } catch (_: Exception) {
            null
        } finally {
            plain.fill(0)
        }
    }

    fun list(context: Context): List<EvidenceItem> =
        directory(context).listFiles()?.filter { it.isFile && it.name.endsWith(".enc") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { EvidenceItem(it, it.lastModified()) } ?: emptyList()

    /**
     * Deletes encrypted evidence, interrupted encrypted writes, and plaintext temporary
     * audio recordings. The Keystore key is removed only after all evidence files are gone.
     */
    @Synchronized
    fun clearAll(context: Context): Boolean {
        var deleted = true
        val evidenceDirectory = directory(context)
        val evidenceFiles = evidenceDirectory.listFiles() ?: return false
        evidenceFiles.filter { it.isFile }.forEach { file ->
            if (!file.delete()) deleted = false
        }
        val cachedFiles = context.cacheDir.listFiles() ?: return false
        cachedFiles.filter { it.isFile && it.name.startsWith("evidence_audio_") && it.name.endsWith(".m4a") }
            .forEach { file -> if (!file.delete()) deleted = false }

        val remainingEvidence = evidenceDirectory.listFiles()?.any { it.isFile } == true
        val remainingTemporaryAudio = context.cacheDir.listFiles()
            ?.any { it.isFile && it.name.startsWith("evidence_audio_") && it.name.endsWith(".m4a") } == true
        if (deleted && !remainingEvidence && !remainingTemporaryAudio) {
            try {
                val store = KeyStore.getInstance(STORE).apply { load(null) }
                if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
            } catch (_: Exception) {
                deleted = false
            }
        }
        return deleted && !remainingEvidence && !remainingTemporaryAudio
    }

    fun delete(context: Context, file: File): Boolean {
        val safeParent = directory(context).canonicalFile
        val candidate = file.canonicalFile
        return candidate.parentFile == safeParent && candidate.name.endsWith(".enc") && candidate.delete()
    }

    private fun directory(context: Context): File =
        File(context.noBackupFilesDir, "evidence_vault").apply { mkdirs() }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}
