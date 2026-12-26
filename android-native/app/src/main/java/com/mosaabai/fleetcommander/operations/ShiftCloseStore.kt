package com.mosaabai.fleetcommander.operations

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Device-local AES-GCM storage for the shift close log. Not part of any backup or upload. */
class ShiftCloseStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, "fleet-commander-shift-close.enc"))

    /** Throws if the file exists but cannot be read, so it is never silently overwritten. */
    fun load(): List<ShiftCloseRecord> = synchronized(LOCK) {
        val envelope = try {
            file.readFully()
        } catch (_: FileNotFoundException) {
            return@synchronized emptyList()
        }
        require(envelope.size > NONCE_BYTES) { "Shift close file is too small" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, envelope, 0, NONCE_BYTES))
        ShiftCloseLog.decode(cipher.doFinal(envelope, NONCE_BYTES, envelope.size - NONCE_BYTES))
    }

    fun append(record: ShiftCloseRecord): Unit = synchronized(LOCK) {
        val plain = ShiftCloseLog.encode(ShiftCloseLog.append(load(), record))
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val envelope = cipher.iv + cipher.doFinal(plain)
        val output = file.startWrite()
        try {
            output.write(envelope)
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }

    fun clear(): Unit = synchronized(LOCK) {
        file.delete()
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS)
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        val LOCK = Any()
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "fleet_commander_shift_close_aes_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val NONCE_BYTES = 12
    }
}
