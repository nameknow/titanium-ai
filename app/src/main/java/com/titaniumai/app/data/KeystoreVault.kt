package com.titaniumai.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreVault(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveApiKey(provider: ProviderId, apiKey: String) = saveSecret(keyPref(provider), apiKey)
    override fun getApiKey(provider: ProviderId): String = getSecret(keyPref(provider))
    override fun readApiKeyStatus(provider: ProviderId): SecretReadStatus = readSecretStatus(keyPref(provider))
    fun hasApiKey(provider: ProviderId): Boolean = readApiKeyStatus(provider) is SecretReadStatus.Ok

    fun hasCustomBaseUrl(provider: ProviderId): Boolean =
        !prefs.getString(urlPref(provider), null).isNullOrBlank()

    fun hasAnyApiKey(): Boolean =
        ProviderId.entries.any { it.requiresApiKey && hasApiKey(it) } ||
            getBaseUrl(ProviderId.OLLAMA).isNotBlank()

    fun saveGitHubToken(token: String) = saveSecret(KEY_GITHUB_PAT, token)
    override fun getGitHubToken(): String = getSecret(KEY_GITHUB_PAT)
    fun readGitHubTokenStatus(): SecretReadStatus = readSecretStatus(KEY_GITHUB_PAT)
    fun hasGitHubToken(): Boolean = readGitHubTokenStatus() is SecretReadStatus.Ok

    fun saveBraveApiKey(apiKey: String) = saveSecret(KEY_BRAVE_SEARCH, apiKey)
    override fun getBraveApiKey(): String = getSecret(KEY_BRAVE_SEARCH)
    fun readBraveKeyStatus(): SecretReadStatus = readSecretStatus(KEY_BRAVE_SEARCH)
    fun hasBraveApiKey(): Boolean = readBraveKeyStatus() is SecretReadStatus.Ok

    fun saveTavilyApiKey(apiKey: String) = saveSecret(KEY_TAVILY_SEARCH, apiKey)
    override fun getTavilyApiKey(): String = getSecret(KEY_TAVILY_SEARCH)
    fun readTavilyKeyStatus(): SecretReadStatus = readSecretStatus(KEY_TAVILY_SEARCH)
    fun hasTavilyApiKey(): Boolean = readTavilyKeyStatus() is SecretReadStatus.Ok

    override fun saveMcpToken(serverId: String, token: String) = saveSecret(mcpTokenPref(serverId), token)
    override fun getMcpToken(serverId: String): String = getSecret(mcpTokenPref(serverId))
    fun readMcpTokenStatus(serverId: String): SecretReadStatus = readSecretStatus(mcpTokenPref(serverId))
    override fun hasMcpToken(serverId: String): Boolean = readMcpTokenStatus(serverId) is SecretReadStatus.Ok

    override fun deleteMcpToken(serverId: String) {
        prefs.edit().remove(mcpTokenPref(serverId)).apply()
    }

    fun listDecryptFailureLabels(): List<String> = buildList {
        ProviderId.entries.forEach { provider ->
            if (readApiKeyStatus(provider) is SecretReadStatus.DecryptFailed) add(provider.displayName)
        }
        if (readGitHubTokenStatus() is SecretReadStatus.DecryptFailed) add("GitHub PAT")
        if (readBraveKeyStatus() is SecretReadStatus.DecryptFailed) add("Brave Search API")
        if (readTavilyKeyStatus() is SecretReadStatus.DecryptFailed) add("Tavily API")
    }

    fun saveBaseUrl(provider: ProviderId, baseUrl: String) {
        val clean = baseUrl.trim().trimEnd('/')
        if (clean.isEmpty()) {
            prefs.edit().remove(urlPref(provider)).apply()
            return
        }
        prefs.edit().putString(urlPref(provider), clean).apply()
    }

    override fun getBaseUrl(provider: ProviderId): String {
        val stored = prefs.getString(urlPref(provider), null)
        return if (stored.isNullOrBlank()) provider.defaultBaseUrl else stored
    }

    private fun saveSecret(prefKey: String, value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(prefKey).apply()
            return
        }
        val encrypted = encrypt(clean)
        prefs.edit().putString(prefKey, encrypted).apply()
    }

    private fun getSecret(prefKey: String): String = when (val status = readSecretStatus(prefKey)) {
        is SecretReadStatus.Ok -> status.value
        SecretReadStatus.Missing, is SecretReadStatus.DecryptFailed -> ""
    }

    private fun readSecretStatus(prefKey: String): SecretReadStatus {
        val stored = prefs.getString(prefKey, null) ?: return SecretReadStatus.Missing
        if (stored.isBlank()) return SecretReadStatus.Missing
        return try {
            val plain = decrypt(stored)
            if (plain.isEmpty()) {
                SecretReadStatus.DecryptFailed("Anahtar çözülemedi; lütfen yeniden girin.")
            } else {
                SecretReadStatus.Ok(plain)
            }
        } catch (_: Throwable) {
            SecretReadStatus.DecryptFailed("Android Keystore şifre çözme başarısız; anahtarı yeniden girin.")
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        val bytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val payload = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "$iv:$payload"
    }

    private fun decrypt(payload: String): String {
        val parts = payload.split(":", limit = 2)
        if (parts.size != 2) throw IllegalArgumentException("Invalid ciphertext format")
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val data = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(data), Charsets.UTF_8)
    }

    private fun keyPref(provider: ProviderId) = "api_key_${provider.name}"
    private fun urlPref(provider: ProviderId) = "base_url_${provider.name}"
    private fun mcpTokenPref(serverId: String) = "mcp_token_$serverId"

    companion object {
        private const val PREFS_NAME = "titanium_keystore_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "titanium_ai_master_aes_gcm"
        private const val KEY_GITHUB_PAT = "github_pat_encrypted"
        private const val KEY_BRAVE_SEARCH = "brave_search_api_encrypted"
        private const val KEY_TAVILY_SEARCH = "tavily_search_api_encrypted"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
