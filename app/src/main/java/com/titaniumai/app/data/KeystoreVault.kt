package com.titaniumai.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.titaniumai.app.ai.JsonSafe
import kotlinx.serialization.encodeToString
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreVault(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveApiKey(provider: ProviderId, apiKey: String) {
        val clean = apiKey.trim()
        saveSecret(keyPref(provider), clean)
        val pool = readRawPool(provider).toMutableList()
        if (clean.isEmpty()) {
            pool.removeAll { it.id == legacyKeyId(provider) }
        } else {
            val idx = pool.indexOfFirst { it.id == legacyKeyId(provider) }
            val entry = ApiKeyEntry(id = legacyKeyId(provider), label = "Birincil", apiKey = clean, enabled = true)
            if (idx >= 0) pool[idx] = entry else pool.add(0, entry)
        }
        saveRawPool(provider, pool)
    }

    override fun getApiKey(provider: ProviderId): String {
        val poolKey = getApiKeyPool(provider).firstOrNull { it.enabled && it.apiKey.isNotBlank() }?.apiKey
        return poolKey ?: getSecret(keyPref(provider))
    }

    override fun readApiKeyStatus(provider: ProviderId): SecretReadStatus {
        val poolStatus = readSecretStatus(poolPref(provider))
        if (poolStatus is SecretReadStatus.Ok) {
            val active = decodePool(poolStatus.value).firstOrNull { it.enabled && it.apiKey.isNotBlank() }
            if (active != null) return SecretReadStatus.Ok(active.apiKey)
        }
        return readSecretStatus(keyPref(provider))
    }

    fun hasApiKey(provider: ProviderId): Boolean =
        getApiKeyPool(provider).any { it.enabled && it.apiKey.isNotBlank() } || readApiKeyStatus(provider) is SecretReadStatus.Ok

    override fun getApiKeyPool(provider: ProviderId): List<ApiKeyEntry> {
        val rawPool = readRawPool(provider)
        if (rawPool.isNotEmpty()) return rawPool
        val legacy = getSecret(keyPref(provider))
        return if (legacy.isBlank()) emptyList()
        else listOf(ApiKeyEntry(id = legacyKeyId(provider), label = "Birincil", apiKey = legacy, enabled = true))
    }

    fun saveApiKeyPool(provider: ProviderId, entries: List<ApiKeyEntry>) {
        val clean = entries.filter { it.apiKey.isNotBlank() }
        saveRawPool(provider, clean)
        val primary = clean.firstOrNull { it.enabled }?.apiKey.orEmpty()
        saveSecret(keyPref(provider), primary)
    }

    fun addApiKeyToPool(provider: ProviderId, label: String, apiKey: String): ApiKeyEntry? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return null
        val current = getApiKeyPool(provider).toMutableList()
        val entry = ApiKeyEntry(
            id = UUID.randomUUID().toString(),
            label = label.trim().ifBlank { "Anahtar #${current.size + 1}" },
            apiKey = cleanKey,
            enabled = true
        )
        current.add(entry)
        saveApiKeyPool(provider, current)
        return entry
    }

    fun removeApiKeyFromPool(provider: ProviderId, keyId: String) {
        val updated = getApiKeyPool(provider).filterNot { it.id == keyId }
        saveApiKeyPool(provider, updated)
    }

    fun toggleApiKeyInPool(provider: ProviderId, keyId: String, enabled: Boolean) {
        val updated = getApiKeyPool(provider).map { if (it.id == keyId) it.copy(enabled = enabled) else it }
        saveApiKeyPool(provider, updated)
    }

    fun listModelApiBindings(): List<ModelApiBinding> {
        val raw = getSecret(KEY_MODEL_BINDINGS)
        if (raw.isBlank()) return emptyList()
        return runCatching { JsonSafe.json.decodeFromString<List<ModelApiBinding>>(raw) }.getOrDefault(emptyList())
    }

    override fun getModelApiBinding(modelUniqueKey: String): ModelApiBinding? =
        listModelApiBindings().firstOrNull { it.modelUniqueKey == modelUniqueKey }

    fun saveModelApiBinding(binding: ModelApiBinding) {
        val list = listModelApiBindings().filterNot { it.modelUniqueKey == binding.modelUniqueKey } + binding
        saveSecret(KEY_MODEL_BINDINGS, JsonSafe.json.encodeToString(list))
    }

    fun deleteModelApiBinding(modelUniqueKey: String) {
        val list = listModelApiBindings().filterNot { it.modelUniqueKey == modelUniqueKey }
        if (list.isEmpty()) prefs.edit().remove(KEY_MODEL_BINDINGS).apply()
        else saveSecret(KEY_MODEL_BINDINGS, JsonSafe.json.encodeToString(list))
    }

    fun saveCloudflareAccountId(accountId: String) {
        val clean = accountId.trim()
        if (clean.isEmpty()) prefs.edit().remove(KEY_CLOUDFLARE_ACCOUNT_ID).apply()
        else prefs.edit().putString(KEY_CLOUDFLARE_ACCOUNT_ID, clean).apply()
    }

    override fun getCloudflareAccountId(): String = prefs.getString(KEY_CLOUDFLARE_ACCOUNT_ID, "").orEmpty().trim()

    fun hasCustomBaseUrl(provider: ProviderId): Boolean =
        !prefs.getString(urlPref(provider), null).isNullOrBlank()

    fun hasAnyApiKey(): Boolean =
        ProviderId.entries.any { it.requiresApiKey && hasApiKey(it) } ||
            getBaseUrl(ProviderId.OLLAMA).isNotBlank() ||
            listModelApiBindings().any { it.customApiKey.isNotBlank() || it.customBaseUrl.isNotBlank() }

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
        if (readSecretStatus(KEY_MODEL_BINDINGS) is SecretReadStatus.DecryptFailed) add("Modele Özel API")
    }

    fun saveBaseUrl(provider: ProviderId, baseUrl: String) {
        val clean = baseUrl.trim().trimEnd('/')
        if (clean.isEmpty()) prefs.edit().remove(urlPref(provider)).apply()
        else prefs.edit().putString(urlPref(provider), clean).apply()
    }

    override fun getBaseUrl(provider: ProviderId): String {
        val stored = prefs.getString(urlPref(provider), null)
        return if (stored.isNullOrBlank()) provider.defaultBaseUrl else stored
    }

    private fun readRawPool(provider: ProviderId): List<ApiKeyEntry> = decodePool(getSecret(poolPref(provider)))
    private fun decodePool(raw: String): List<ApiKeyEntry> =
        if (raw.isBlank()) emptyList()
        else runCatching { JsonSafe.json.decodeFromString<List<ApiKeyEntry>>(raw) }.getOrDefault(emptyList())

    private fun saveRawPool(provider: ProviderId, entries: List<ApiKeyEntry>) {
        if (entries.isEmpty()) prefs.edit().remove(poolPref(provider)).apply()
        else saveSecret(poolPref(provider), JsonSafe.json.encodeToString(entries))
    }

    private fun saveSecret(prefKey: String, value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(prefKey).apply()
            return
        }
        prefs.edit().putString(prefKey, encrypt(clean)).apply()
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
            if (plain.isEmpty()) SecretReadStatus.DecryptFailed("Anahtar çözülemedi; lütfen yeniden girin.")
            else SecretReadStatus.Ok(plain)
        } catch (_: Throwable) {
            SecretReadStatus.DecryptFailed("Android Keystore şifre çözme başarısız; anahtarı yeniden girin.")
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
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
        val payload = Base64.encodeToString(cipher.doFinal(plainText.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        return "$iv:$payload"
    }

    private fun decrypt(payload: String): String {
        val parts = payload.split(":", limit = 2)
        if (parts.size != 2) throw IllegalArgumentException("Invalid ciphertext format")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
    }

    private fun keyPref(provider: ProviderId) = "api_key_${provider.name}"
    private fun poolPref(provider: ProviderId) = "api_pool_${provider.name}"
    private fun legacyKeyId(provider: ProviderId) = "legacy_${provider.name}"
    private fun urlPref(provider: ProviderId) = "base_url_${provider.name}"
    private fun mcpTokenPref(serverId: String) = "mcp_token_$serverId"

    companion object {
        private const val PREFS_NAME = "titanium_keystore_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "titanium_ai_master_aes_gcm"
        private const val KEY_GITHUB_PAT = "github_pat_encrypted"
        private const val KEY_BRAVE_SEARCH = "brave_search_api_encrypted"
        private const val KEY_TAVILY_SEARCH = "tavily_search_api_encrypted"
        private const val KEY_MODEL_BINDINGS = "model_api_bindings_encrypted"
        private const val KEY_CLOUDFLARE_ACCOUNT_ID = "cloudflare_account_id"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
