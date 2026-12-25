package com.mosaabai.fleetcommander.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.mosaabai.fleetcommander.ai.LlmProvider
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ProviderVaultSnapshot(
    val groqApiKey: String? = null,
    val geminiApiKey: String? = null,
    val activeProvider: LlmProvider? = null,
    val activeModelId: String? = null,
    val activeModelName: String? = null,
    val groqFreeTierOnlyAttested: Boolean = false,
    val geminiFreeTierOnlyAttested: Boolean = false,
) {
    fun keyFor(provider: LlmProvider): String? =
        when (provider) {
            LlmProvider.GROQ -> groqApiKey
            LlmProvider.GEMINI -> geminiApiKey
        }?.takeIf { it.isNotBlank() }

    fun isFreeTierOnlyAttested(provider: LlmProvider): Boolean =
        when (provider) {
            LlmProvider.GROQ -> groqFreeTierOnlyAttested
            LlmProvider.GEMINI -> geminiFreeTierOnlyAttested
        }

    fun hasAnyKey(): Boolean = !groqApiKey.isNullOrBlank() || !geminiApiKey.isNullOrBlank()
}

/**
 * Stores provider credentials separately from conversation archives.
 * The vault file is AES-GCM encrypted with a non-exportable Android Keystore key.
 * API keys are never included in the user's portable conversation backup.
 */
class ProviderCredentialsVault private constructor(
    private val atomicFile: AtomicFile,
    private val keyAlias: String,
) {
    constructor(context: Context) : this(
        AtomicFile(File(context.applicationContext.filesDir, FILE_NAME)),
        KEY_ALIAS,
    )

    /** Isolated file and Android Keystore alias for instrumentation tests only. */
    internal constructor(context: Context, isolatedId: String) : this(
        AtomicFile(File(context.applicationContext.filesDir, "$FILE_NAME.$isolatedId")),
        "$KEY_ALIAS.$isolatedId",
    ) {
        require(isolatedId.matches(Regex("[A-Za-z0-9_-]{1,40}"))) {
            "Instrumentation storage ID must be short and filesystem-safe"
        }
    }

    private fun <T> locked(block: () -> T): T =
        AtomicFileLockRegistry.withLock(atomicFile.baseFile, block)

    fun load(): ProviderVaultSnapshot = locked {
        // AtomicFile.openRead restores a valid backup after an interrupted replacement.
        val envelope = try {
            atomicFile.openRead().use { readBounded(it) }
        } catch (_: java.io.FileNotFoundException) {
            return@locked ProviderVaultSnapshot()
        }
        val plain = decrypt(envelope)
        try {
            decode(plain)
        } finally {
            plain.fill(0)
            envelope.fill(0)
        }
    }

    fun saveApiKey(provider: LlmProvider, apiKey: String) = locked {
        require(apiKey.isNotBlank() && apiKey == apiKey.trim()) { "Invalid API key format" }
        val current = load()
        val previousKey = current.keyFor(provider)
        val changed = previousKey != null && previousKey != apiKey
        val updated = when (provider) {
            LlmProvider.GROQ -> current.copy(
                groqApiKey = apiKey,
                groqFreeTierOnlyAttested = if (changed) false else current.groqFreeTierOnlyAttested,
            )
            LlmProvider.GEMINI -> current.copy(
                geminiApiKey = apiKey,
                geminiFreeTierOnlyAttested = if (changed) false else current.geminiFreeTierOnlyAttested,
            )
        }
        write(
            if (changed && current.activeProvider == provider) {
                updated.copy(activeProvider = null, activeModelId = null, activeModelName = null)
            } else {
                updated
            },
        )
    }

    fun setFreeTierOnlyAttested(provider: LlmProvider, attested: Boolean) = locked {
        val current = load()
        if (attested) {
            check(!current.keyFor(provider).isNullOrBlank()) { "Provider key must be saved before free-tier confirmation" }
        }
        val wasAttested = current.isFreeTierOnlyAttested(provider)
        val updated = when (provider) {
            LlmProvider.GROQ -> current.copy(groqFreeTierOnlyAttested = attested)
            LlmProvider.GEMINI -> current.copy(geminiFreeTierOnlyAttested = attested)
        }
        val mustClearSelection = current.activeProvider == provider &&
            ((!attested) || (attested && !wasAttested))
        write(
            if (mustClearSelection) {
                updated.copy(activeProvider = null, activeModelId = null, activeModelName = null)
            } else {
                updated
            },
        )
    }

    fun selectModel(provider: LlmProvider, modelId: String, modelName: String) = locked {
        val current = load()
        check(!current.keyFor(provider).isNullOrBlank()) { "Provider key is not saved" }
        check(current.isFreeTierOnlyAttested(provider)) { "Free-tier-only account has not been confirmed" }
        require(modelId.isNotBlank() && modelName.isNotBlank())
        write(current.copy(activeProvider = provider, activeModelId = modelId, activeModelName = modelName))
    }

    fun removeApiKey(provider: LlmProvider) = locked {
        val current = load()
        val updated = when (provider) {
            LlmProvider.GROQ -> current.copy(groqApiKey = null, groqFreeTierOnlyAttested = false)
            LlmProvider.GEMINI -> current.copy(geminiApiKey = null, geminiFreeTierOnlyAttested = false)
        }
        write(
            if (current.activeProvider == provider) {
                updated.copy(activeProvider = null, activeModelId = null, activeModelName = null)
            } else {
                updated
            },
        )
    }

    fun clear() = locked {
        atomicFile.delete()
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) keyStore.deleteEntry(keyAlias)
    }

    private fun write(snapshot: ProviderVaultSnapshot) {
        val plain = encode(snapshot)
        val envelope = try {
            encrypt(plain)
        } finally {
            plain.fill(0)
        }
        var stream: java.io.FileOutputStream? = null
        try {
            stream = atomicFile.startWrite()
            stream.write(envelope)
            atomicFile.finishWrite(stream)
        } catch (error: Exception) {
            stream?.let(atomicFile::failWrite)
            throw IOException("Unable to save provider credentials", error)
        } finally {
            envelope.fill(0)
        }
    }

    private fun encode(snapshot: ProviderVaultSnapshot): ByteArray {
        val json = JSONObject()
            .put("version", VAULT_VERSION)
            .put("groqApiKey", snapshot.groqApiKey)
            .put("geminiApiKey", snapshot.geminiApiKey)
            .put("activeProvider", snapshot.activeProvider?.name)
            .put("activeModelId", snapshot.activeModelId)
            .put("activeModelName", snapshot.activeModelName)
            .put("groqFreeTierOnlyAttested", snapshot.groqFreeTierOnlyAttested)
            .put("geminiFreeTierOnlyAttested", snapshot.geminiFreeTierOnlyAttested)
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    private fun decode(plain: ByteArray): ProviderVaultSnapshot {
        val json = JSONObject(String(plain, Charsets.UTF_8))
        if (json.optInt("version") != VAULT_VERSION) {
            throw IOException("Unsupported provider vault version")
        }
        val provider = runCatching {
            json.optString("activeProvider").takeIf { it.isNotBlank() }?.let(LlmProvider::valueOf)
        }.getOrNull()
        return ProviderVaultSnapshot(
            groqApiKey = json.optString("groqApiKey").takeIf { it.isNotBlank() && it != "null" },
            geminiApiKey = json.optString("geminiApiKey").takeIf { it.isNotBlank() && it != "null" },
            activeProvider = provider,
            activeModelId = json.optString("activeModelId").takeIf { it.isNotBlank() && it != "null" },
            activeModelName = json.optString("activeModelName").takeIf { it.isNotBlank() && it != "null" },
            groqFreeTierOnlyAttested = json.optBoolean("groqFreeTierOnlyAttested", false),
            geminiFreeTierOnlyAttested = json.optBoolean("geminiFreeTierOnlyAttested", false),
        )
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val header = header()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Android Keystore must generate the GCM IV when randomized encryption is required.
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val nonce = cipher.iv
            ?: throw GeneralSecurityException("Android Keystore did not provide a GCM IV")
        if (nonce.size != NONCE_BYTES) {
            throw GeneralSecurityException("Android Keystore returned an invalid GCM IV")
        }
        cipher.updateAAD(header)
        val encrypted = cipher.doFinal(plain)
        return ByteArrayOutputStream(header.size + nonce.size + encrypted.size).use { output ->
            DataOutputStream(output).use { data ->
                data.write(header)
                data.write(nonce)
                data.write(encrypted)
            }
            output.toByteArray()
        }.also { encrypted.fill(0) }
    }

    private fun decrypt(envelope: ByteArray): ByteArray {
        if (envelope.size < HEADER_BYTES + NONCE_BYTES + 16 || envelope.size > MAX_VAULT_BYTES) {
            throw IOException("Provider vault has an invalid size")
        }
        val expectedHeader = header()
        val storedHeader = envelope.copyOfRange(0, HEADER_BYTES)
        if (!storedHeader.contentEquals(expectedHeader)) {
            throw IOException("Provider vault format is unsupported")
        }
        val nonce = envelope.copyOfRange(HEADER_BYTES, HEADER_BYTES + NONCE_BYTES)
        val encrypted = envelope.copyOfRange(HEADER_BYTES + NONCE_BYTES, envelope.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(expectedHeader)
            cipher.doFinal(encrypted)
        } catch (error: AEADBadTagException) {
            throw IOException("Provider vault integrity check failed", error)
        } catch (error: GeneralSecurityException) {
            throw IOException("Unable to decrypt provider vault", error)
        } finally {
            nonce.fill(0)
            encrypted.fill(0)
            storedHeader.fill(0)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun readBounded(input: java.io.InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            if (output.size() + count > MAX_VAULT_BYTES) throw IOException("Provider vault exceeds size limit")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun header(): ByteArray = byteArrayOf(0x46, 0x43, 0x4C, 0x4D, VAULT_VERSION.toByte()) // FCLM

    companion object {
        private const val FILE_NAME = "fleet-commander-provider-keys-v1.enc"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleet_commander_provider_vault_aes_v1"
        private const val VAULT_VERSION = 1
        private const val HEADER_BYTES = 5
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val MAX_VAULT_BYTES = 32 * 1024
    }
}
