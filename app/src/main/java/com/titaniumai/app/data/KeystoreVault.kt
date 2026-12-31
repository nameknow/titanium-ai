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

    fun saveApiKey(provider: ProviderId, apiKey: String) {
        saveSecret(keyPref(provider), apiKey)
    }

    override fun getApiKey(provider: ProviderId): String = getSecret(keyPref(provider))

    fun hasApiKey(provider: ProviderId): Boolean = getApiKey(provider).isNotBlank()

    fun hasAnyApiKey(): Boolean =
        ProviderId.entries.any { it.requiresApiKey && hasApiKey(it) } ||
            getBaseUrl(ProviderId.OLLAMA).isNotBlank()

    fun saveGitHubToken(token: String) {
        saveSecret(KEY_GITHUB_PAT, token)
    }

    override fun getGitHubToken(): String = getSecret(KEY_GITHUB_PAT)

    fun hasGitHubToken(): Boolean = getGitHubToken().isNotBlank()

    override fun saveMcpToken(serverId: String, token: String) {
        saveSecret(mcpTokenPref(serverId), token)
    }

    override fun getMcpToken(serverId: String): String = getSecret(mcpTokenPref(serverId))

    override fun hasMcpToken(serverId: String): Boolean = getMcpToken(serverId).isNotBlank()

    override fun deleteMcpToken(serverId: String) {
        prefs.edit().remove(mcpTokenPref(serverId)).apply()
    }

    fun saveBaseUrl(provider: ProviderId, baseUrl: String) {
        val clean = baseUrl.trim().trimEnd('/')
        if (clean.isEmpty()) {
            prefs.edit().remove(urlPref(provider)).apply()
        } else {
            prefs.edit().putString(urlPref(provider), clean).apply()
        }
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

    private fun getSecret(prefKey: String): String {
        val stored = prefs.getString(prefKey, null) ?: return ""
        return runCatching { decrypt(stored) }.getOrDefault("")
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
        val body = Base64.encodeToString(
            cipher.doFinal(plainText.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        )
        return "$iv:$body"
    }

    private fun decrypt(payload: String): String {
        val parts = payload.split(":", limit = 2)
        if (parts.size != 2) return ""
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
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
