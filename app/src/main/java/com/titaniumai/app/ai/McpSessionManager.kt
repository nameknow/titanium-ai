package com.titaniumai.app.ai

import com.titaniumai.app.data.McpServerConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

/**
 * Caches MCP initialize + tools/list discovery and Mcp-Session-Id per server
 * for the duration of the application session, avoiding redundant discovery
 * on every user message while supporting explicit manual refresh.
 */
class McpSessionManager(
    private val client: McpJsonRpcClient
) {
    private data class CachedEntry(
        val endpointUrl: String,
        val tokenFingerprint: String,
        val discovery: McpDiscoveryResult,
        @Volatile var activeSessionId: String?
    )

    private val mutex = Mutex()
    private val cache = mutableMapOf<String, CachedEntry>()

    suspend fun getOrDiscover(
        server: McpServerConfig,
        bearerToken: String = "",
        forceRefresh: Boolean = false
    ): McpDiscoveryResult {
        val cleanUrl = server.endpointUrl.trim()
        val tokenFp = fingerprint(bearerToken)
        if (!forceRefresh) {
            val cached = mutex.withLock { cache[server.id] }
            if (cached != null && cached.endpointUrl == cleanUrl && cached.tokenFingerprint == tokenFp) {
                return cached.discovery.copy(sessionId = cached.activeSessionId ?: cached.discovery.sessionId)
            }
        }

        val fresh = client.discoverTools(cleanUrl, bearerToken)
        if (fresh.success) {
            mutex.withLock {
                cache[server.id] = CachedEntry(
                    endpointUrl = cleanUrl,
                    tokenFingerprint = tokenFp,
                    discovery = fresh,
                    activeSessionId = fresh.sessionId
                )
            }
        } else if (forceRefresh) {
            mutex.withLock { cache.remove(server.id) }
        }
        return fresh
    }

    suspend fun refresh(
        server: McpServerConfig,
        bearerToken: String = ""
    ): McpDiscoveryResult = getOrDiscover(server, bearerToken, forceRefresh = true)

    suspend fun buildAppTools(
        server: McpServerConfig,
        bearerToken: String = "",
        usedToolNames: MutableSet<String> = mutableSetOf()
    ): Pair<List<AppTool>, String?> {
        val discovery = getOrDiscover(server, bearerToken, forceRefresh = false)
        if (!discovery.success) {
            return emptyList<AppTool>() to "MCP (${server.name}): ${discovery.message}"
        }
        val cachedEntry = mutex.withLock { cache[server.id] }
        val tools = client.buildAppToolsFromDiscovery(
            server = server,
            discovery = discovery,
            bearerToken = bearerToken,
            usedToolNames = usedToolNames,
            initialSessionId = cachedEntry?.activeSessionId ?: discovery.sessionId,
            onSessionUpdated = { newSessionId ->
                cachedEntry?.activeSessionId = newSessionId
            }
        )
        return tools to null
    }

    suspend fun invalidate(serverId: String) {
        mutex.withLock { cache.remove(serverId) }
    }

    suspend fun clearAll() {
        mutex.withLock { cache.clear() }
    }

    internal suspend fun isCached(serverId: String): Boolean =
        mutex.withLock { cache.containsKey(serverId) }

    private fun fingerprint(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
