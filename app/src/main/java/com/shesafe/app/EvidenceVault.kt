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

/** Private, encrypted, user-initiated evidence-photo storage. No automatic capture or upload. */
object EvidenceVault {
    private const val KEY_ALIAS = "shesafe_evidence_aes_key"
    private const val STORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    data class EvidenceItem(val file: File, val capturedAt: Long)

    @Synchronized
    fun savePhoto(context: Context, bitmap: Bitmap): Boolean {
        return try {
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) return false
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(output.toByteArray())
            val file = File(directory(context), "evidence_${System.currentTimeMillis()}.enc")
            file.outputStream().use { stream ->
                stream.write(cipher.iv.size)
                stream.write(cipher.iv)
                stream.write(encrypted)
            }
            true
        } catch (_: Exception) { false }
    }

    @Synchronized
    fun loadPhoto(context: Context, file: File): Bitmap? {
        return try {
            val bytes = file.readBytes()
            val ivSize = bytes.firstOrNull()?.toInt()?.and(0xff) ?: return null
            if (ivSize !in 12..16 || bytes.size <= ivSize + 1) return null
            val iv = bytes.copyOfRange(1, 1 + ivSize)
            val encrypted = bytes.copyOfRange(1 + ivSize, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(encrypted)
            BitmapFactory.decodeByteArray(plain, 0, plain.size)
        } catch (_: Exception) { null }
    }

    fun list(context: Context): List<EvidenceItem> =
        directory(context).listFiles()?.filter { it.isFile && it.name.endsWith(".enc") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { EvidenceItem(it, it.lastModified()) } ?: emptyList()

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
