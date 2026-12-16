package com.shesafe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** ByteArrayOutputStream that clears its backing array, not just its count. */
private class WipingByteArrayOutputStream : ByteArrayOutputStream() {
    fun wipe() {
        buf.fill(0)
        reset()
    }
}

/** Private, encrypted, user-initiated evidence-photo storage. No automatic capture or upload. */
object EvidenceVault {
    private const val KEY_ALIAS = "shesafe_evidence_aes_key"
    private const val STORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    data class EvidenceItem(val file: File, val capturedAt: Long)

    @Synchronized
    fun savePhoto(context: Context, bitmap: Bitmap): Boolean {
        if (!EvidenceVaultPolicy.isValidPhotoDimensions(bitmap.width, bitmap.height)) return false
        var temporary: File? = null
        val output = WipingByteArrayOutputStream()
        return try {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) return false
            if (!EvidenceVaultPolicy.isValidPhotoBytes(output.size())) return false
            val plain = output.toByteArray()
            try {
                val incomingBytes = plain.size.toLong() + EvidenceVaultPolicy.ENCRYPTED_FILE_OVERHEAD_BYTES
                if (!EvidenceVaultPolicy.canStoreAdditionalBytes(storedEncryptedBytes(context), incomingBytes)) return false
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
                val encrypted = cipher.doFinal(plain)
                try {
                    val file = File(directory(context), "evidence_${System.currentTimeMillis()}_${java.util.UUID.randomUUID()}.enc")
                    temporary = File(directory(context), file.name + ".tmp")
                    temporary.outputStream().use { stream ->
                        stream.write(cipher.iv.size)
                        stream.write(cipher.iv)
                        stream.write(encrypted)
                        stream.flush()
                    }
                    if (!temporary.renameTo(file)) {
                        temporary.delete()
                        false
                    } else {
                        temporary = null
                        true
                    }
                } finally {
                    encrypted.fill(0)
                }
            } finally {
                plain.fill(0)
            }
        } catch (_: Exception) {
            false
        } finally {
            output.wipe()
            temporary?.delete()
        }
    }


    @Synchronized
    fun saveAudio(context: Context, audioBytes: ByteArray): Boolean {
        if (!EvidenceVaultPolicy.isValidAudioBytes(audioBytes.size)) return false
        var temporary: File? = null
        return try {
            val incomingBytes = audioBytes.size.toLong() + EvidenceVaultPolicy.ENCRYPTED_FILE_OVERHEAD_BYTES
            if (!EvidenceVaultPolicy.canStoreAdditionalBytes(storedEncryptedBytes(context), incomingBytes)) return false
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(audioBytes)
            try {
                val file = File(directory(context), "evidence_audio_${System.currentTimeMillis()}_${java.util.UUID.randomUUID()}.enc")
                temporary = File(directory(context), file.name + ".tmp")
                temporary.outputStream().use { stream ->
                    stream.write(cipher.iv.size)
                    stream.write(cipher.iv)
                    stream.write(encrypted)
                    stream.flush()
                }
                if (!temporary.renameTo(file)) {
                    temporary.delete()
                    false
                } else {
                    temporary = null
                    true
                }
            } finally {
                encrypted.fill(0)
            }
        } catch (_: Exception) {
            false
        } finally {
            temporary?.delete()
        }
    }

    @Synchronized
    fun loadAudio(context: Context, file: File): ByteArray? {
        if (!EvidenceVaultPolicy.isEncryptedAudioFileName(file.name) ||
            !EvidenceVaultPolicy.isValidEncryptedAudioFileSize(file.length())) return null
        return decryptFile(context, file)
    }

    private fun decryptFile(context: Context, file: File): ByteArray? {
        return try {
            val safeParent = directory(context).canonicalFile
            val candidate = file.canonicalFile
            if (candidate.parentFile != safeParent || !EvidenceVaultPolicy.isEncryptedEvidenceFileName(candidate.name)) return null
            if (!EvidenceVaultPolicy.isValidEncryptedFileSize(candidate.length())) return null
            val bytes = candidate.readBytes()
            var iv: ByteArray? = null
            var encrypted: ByteArray? = null
            try {
                val ivSize = bytes.firstOrNull()?.toInt()?.and(0xff) ?: return null
                if (!EvidenceVaultPolicy.isValidIvSize(ivSize) || bytes.size <= ivSize + 1) return null
                iv = bytes.copyOfRange(1, 1 + ivSize)
                encrypted = bytes.copyOfRange(1 + ivSize, bytes.size)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
                cipher.doFinal(encrypted)
            } finally {
                bytes.fill(0)
                iv?.fill(0)
                encrypted?.fill(0)
            }
        } catch (_: Exception) { null }
    }

    @Synchronized
    fun loadPhoto(context: Context, file: File): Bitmap? {
        // Reuse the canonical-path check used by audio playback so a caller cannot
        // supply an arbitrary .enc file outside the private evidence directory.
        if (!EvidenceVaultPolicy.isEncryptedPhotoFileName(file.name) ||
            !EvidenceVaultPolicy.isValidEncryptedPhotoFileSize(file.length())) return null
        val plain = decryptFile(context, file) ?: return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(plain, 0, plain.size, bounds)
            if (!EvidenceVaultPolicy.isValidPhotoDimensions(bounds.outWidth, bounds.outHeight)) return null
            BitmapFactory.decodeByteArray(plain, 0, plain.size)
        } catch (_: Exception) {
            null
        } finally {
            plain.fill(0)
        }
    }

    fun list(context: Context): List<EvidenceItem> =
        directory(context).listFiles()?.filter {
            it.isFile && EvidenceVaultPolicy.isEncryptedEvidenceFileName(it.name) &&
                EvidenceVaultPolicy.isValidEncryptedFileSize(it.length())
        }
            ?.sortedByDescending { it.lastModified() }
            ?.map { EvidenceItem(it, it.lastModified()) } ?: emptyList()

    fun delete(context: Context, file: File): Boolean {
        val safeParent = directory(context).canonicalFile
        val candidate = file.canonicalFile
        return candidate.parentFile == safeParent && EvidenceVaultPolicy.isEncryptedEvidenceFileName(candidate.name) && candidate.delete()
    }

    /** Deletes every encrypted evidence file and its dedicated Keystore key. */
    @Synchronized
    fun clearAll(context: Context): Boolean {
        val folder = File(context.noBackupFilesDir, "evidence_vault")
        var deleted = true
        val files = folder.listFiles()
        if (files != null) {
            files.filter { it.isFile }.forEach { file ->
                if (!file.delete()) deleted = false
            }
        } else if (folder.exists()) {
            deleted = false
        }
        // Also remove abandoned plaintext audio buffers left by process death.
        val cacheFiles = context.cacheDir.listFiles()
        if (cacheFiles == null && context.cacheDir.exists()) deleted = false
        cacheFiles?.filter { it.isFile && EvidenceVaultPolicy.isTemporaryAudioFileName(it.name) }
            ?.forEach { file -> if (!file.delete()) deleted = false }
        if (!deleted) return false
        return try {
            val store = KeyStore.getInstance(STORE).apply { load(null) }
            if (store.containsAlias(KEY_ALIAS)) store.deleteEntry(KEY_ALIAS)
            if (folder.exists() && !folder.delete() && folder.listFiles()?.isNotEmpty() == true) false else true
        } catch (_: Exception) {
            false
        }
    }

    private fun storedEncryptedBytes(context: Context): Long {
        var total = 0L
        directory(context).listFiles()?.forEach { file ->
            if (!file.isFile || !file.name.endsWith(".enc")) return@forEach
            val size = file.length()
            if (size < 0L || total > Long.MAX_VALUE - size) return Long.MAX_VALUE
            total += size
        }
        return total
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
