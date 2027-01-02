package com.titaniumai.app

import android.content.Context
import com.titaniumai.app.ai.AiClient
import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.McpJsonRpcClient
import com.titaniumai.app.ai.McpSessionManager
import com.titaniumai.app.ai.WebSearcher
import com.titaniumai.app.data.AttachmentProcessor
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatDatabase
import com.titaniumai.app.data.KeystoreVault
import com.titaniumai.app.data.MemoryRepository
import com.titaniumai.app.data.ProjectRepository
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.service.ChatGenerationService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val vault: KeystoreVault by lazy { KeystoreVault(appContext) }
    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }
    val database: ChatDatabase by lazy { ChatDatabase(appContext) }
    val projectRepository: ProjectRepository by lazy { ProjectRepository(database) }
    val memoryRepository: MemoryRepository by lazy { MemoryRepository(database) }
    val aiClient: AiClient by lazy { AiClient(vault) }
    val webSearcher: WebSearcher by lazy {
        WebSearcher(
            secretStore = vault,
            providerSelector = { settingsStore.settings.value.webSearchProvider }
        )
    }
    val repoInspector: GitHubRepoInspector by lazy { GitHubRepoInspector(vault) }
    val mcpClient: McpJsonRpcClient by lazy { McpJsonRpcClient() }
    val mcpSessionManager: McpSessionManager by lazy { McpSessionManager(mcpClient) }
    val chatController: ChatController by lazy {
        ChatController(
            db = database,
            vault = vault,
            settingsStore = settingsStore,
            aiClient = aiClient,
            webSearcher = webSearcher,
            repoInspector = repoInspector,
            mcpClient = mcpClient,
            mcpSessionManager = mcpSessionManager,
            commitDrafts = { items -> AttachmentProcessor.commitDraftAttachments(appContext, items) },
            cleanupOrphans = { referenced -> AttachmentProcessor.cleanupOrphanFiles(appContext, referenced) },
            saveGeneratedImage = { name, mime, bytes -> AttachmentProcessor.saveGeneratedImage(appContext, name, mime, bytes) },
            onActiveGenerationCountChanged = { count -> ChatGenerationService.updateActiveCount(appContext, count) },
            projectStore = projectRepository,
            memoryStore = memoryRepository
        )
    }
}
