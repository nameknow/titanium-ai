package com.titaniumai.app.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.titaniumai.app.ai.tools.SlashCommandParser
import com.titaniumai.app.components.ApiKeyLoadState
import com.titaniumai.app.components.ChatComposerBar
import com.titaniumai.app.components.ChatEmptyState
import com.titaniumai.app.components.ChatMessageList
import com.titaniumai.app.components.ChatNoticeBanner
import com.titaniumai.app.components.ChatTopHeaderBar
import com.titaniumai.app.components.ComposerControlSheet
import com.titaniumai.app.components.ComposerSheetStep
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.data.ModelCategory
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.WebSearchMode
import com.titaniumai.app.components.DraftAttachmentsStrip
import com.titaniumai.app.components.SelectedSlashChipsStrip
import com.titaniumai.app.components.SlashCommandBar
import com.titaniumai.app.components.ToolApprovalSheet
import com.titaniumai.app.data.AttachmentProcessResult
import com.titaniumai.app.data.AttachmentProcessor
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatDraft
import com.titaniumai.app.data.ChatDraftStore
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.NoticeTone
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChatScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    apiKeyState: ApiKeyLoadState,
    onOpenDrawer: () -> Unit,
    onNavigateToApi: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages by controller.messages.collectAsState()
    val activeSessionId by controller.activeSessionId.collectAsState()
    val activeProjectId by controller.activeProjectId.collectAsState()
    val projects by controller.projects.collectAsState()
    val drafts by controller.drafts.collectAsState()
    val isGenerating by controller.isGenerating.collectAsState()
    val isCompacting by controller.isCompacting.collectAsState()
    val uiNotice by controller.uiNotice.collectAsState()
    val pendingApproval by controller.pendingToolApproval.collectAsState()
    val mcpServers by controller.mcpServers.collectAsState()
    val skills by controller.skills.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeModel = remember(allModels, settings.activeModelId) {
        DefaultCatalog.resolveModel(allModels, settings.activeModelId)
    }
    val activeSupportsVision = activeModel.supportsVision
    val activeSelectionLabel = activeModel.displayName

    val draft = drafts[ChatDraftStore.keyFor(activeSessionId)] ?: ChatDraft()
    val inputText = draft.text
    val attachments = draft.attachments
    val enabledMcps = remember(mcpServers) { mcpServers.filter { it.enabled } }
    val enabledSkills = remember(skills) { skills.filter { it.enabled } }
    val selectedMcps = remember(enabledMcps, draft.selectedMcpIds) { enabledMcps.filter { it.id in draft.selectedMcpIds } }
    val selectedSkills = remember(enabledSkills, draft.selectedSkillIds) { enabledSkills.filter { it.id in draft.selectedSkillIds } }
    val activeSlashToken = remember(inputText) { SlashCommandParser.findActiveSlashToken(inputText) }

    var showControlSheet by remember { mutableStateOf(false) }
    var showContextInspector by remember { mutableStateOf(false) }
    var openSheetStep by remember { mutableStateOf(ComposerSheetStep.MAIN) }
    var pendingPickerSessionId by remember { mutableStateOf<String?>(null) }
    val contextBreakdown = remember(messages, activeProjectId, activeSessionId, activeModel.uniqueKey, settings.systemPrompt) {
        controller.computeActiveContextBreakdown()
    }

    val listState = rememberLazyListState()
    val isNearBottom by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val total = layout.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = layout.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf true
                lastVisible.index >= total - 1 &&
                    (lastVisible.offset + lastVisible.size) <= (layout.viewportEndOffset + 140)
            }
        }
    }
    var lastSeenSessionId by remember { mutableStateOf<String?>(activeSessionId) }
    var lastSeenCount by remember { mutableIntStateOf(messages.size) }
    var lastSeenLastMsgId by remember { mutableStateOf<String?>(messages.lastOrNull()?.id) }
    val streamLength = messages.lastOrNull()?.let {
        it.content.length + it.thinking.length + it.searchTrace.length +
            it.traceSteps.sumOf { s -> 1 + s.summary.length + s.sources.size }
    } ?: 0

    LaunchedEffect(activeSessionId, messages.size, messages.lastOrNull()?.id) {
        val lastMsg = messages.lastOrNull()
        if (lastMsg != null && activeSessionId != null && lastMsg.sessionId != activeSessionId) return@LaunchedEffect
        val sessionSwitched = activeSessionId != lastSeenSessionId
        val isNewMessage = lastMsg?.id != lastSeenLastMsgId
        val hasNewUserSend = !sessionSwitched && messages.size > lastSeenCount &&
            messages.drop(lastSeenCount).any { it.role == MessageRole.USER }
        if (lastMsg != null && (sessionSwitched || hasNewUserSend || (isNewMessage && isNearBottom))) {
            if (sessionSwitched) listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
            else listState.animateScrollToItem(messages.lastIndex)
        }
        lastSeenSessionId = activeSessionId
        lastSeenCount = messages.size
        lastSeenLastMsgId = lastMsg?.id
    }
    LaunchedEffect(isGenerating, streamLength) {
        if (isGenerating && isNearBottom && !listState.isScrollInProgress && messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
        }
    }

    val handleAttachmentResult: (AttachmentProcessResult, String?, Boolean) -> Unit = { res, targetSession, showTruncNotice ->
        when (res) {
            is AttachmentProcessResult.Success -> {
                controller.addDraftAttachment(res.item, targetSession)
                if (showTruncNotice && res.item.wasTruncated) {
                    controller.showNotice("${res.item.name}: İlk 40.000 karakter aktarıldı.", NoticeTone.INFO)
                }
            }
            is AttachmentProcessResult.Rejected -> controller.showNotice(res.reason, NoticeTone.ERROR)
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val target = pendingPickerSessionId
        if (uri != null) scope.launch {
            val res = withContext(Dispatchers.IO) {
                AttachmentProcessor.processUri(context, uri, true, activeSupportsVision, activeSelectionLabel)
            }
            handleAttachmentResult(res, target, false)
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val target = pendingPickerSessionId
        if (uri != null) scope.launch {
            val res = withContext(Dispatchers.IO) {
                AttachmentProcessor.processUri(context, uri, false, activeSupportsVision, activeSelectionLabel)
            }
            handleAttachmentResult(res, target, true)
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        val target = pendingPickerSessionId
        if (bmp != null) scope.launch {
            val res = withContext(Dispatchers.IO) {
                AttachmentProcessor.processCameraBitmap(context, bmp, activeSupportsVision, activeSelectionLabel)
            }
            handleAttachmentResult(res, target, false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .imePadding()
    ) {
        ChatTopHeaderBar(
            activeModel = activeModel,
            onOpenDrawer = onOpenDrawer,
            onOpenModelPicker = {
                openSheetStep = ComposerSheetStep.MODEL
                showControlSheet = true
            },
            onNewChat = { controller.startNewChat() },
            onOpenContextInspector = { showContextInspector = true },
            isContextNearLimit = contextBreakdown.isNearLimit
        )

        uiNotice?.takeIf { it.message.isNotBlank() }?.let { activeNotice ->
            ChatNoticeBanner(notice = activeNotice, onDismiss = { controller.clearNotice() })
        }

        if (messages.isEmpty()) {
            ChatEmptyState(
                apiKeyState = apiKeyState,
                onNavigateToApi = onNavigateToApi,
                onSelectPrompt = { prompt -> controller.updateDraftText(prompt) },
                modifier = Modifier.weight(1f)
            )
        } else {
            ChatMessageList(
                messages = messages,
                listState = listState,
                isGenerating = isGenerating,
                isNearBottom = isNearBottom,
                hasActiveProject = activeProjectId != null,
                onScrollToBottom = {
                    scope.launch {
                        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex, Int.MAX_VALUE)
                    }
                },
                onEditAndResend = { id, edited -> controller.editAndResend(id, edited) },
                onRegenerate = { controller.regenerateLast() },
                onContinue = { id -> controller.continueInterrupted(id) },
                onDeleteMessage = { id -> controller.deleteMessage(id) },
                onSaveToProjectNote = { title, content ->
                    activeProjectId?.let { pid -> controller.saveMessageAsProjectNote(pid, title, content) }
                },
                onSaveToMemory = { category, content ->
                    controller.saveMessageToMemory(category, content)
                },
                onForkFromMessage = { id -> controller.forkSessionFromMessage(id) },
                modifier = Modifier.weight(1f)
            )
        }

        if (activeSlashToken != null && !isGenerating) {
            SlashCommandBar(
                query = activeSlashToken.query,
                enabledMcps = enabledMcps,
                enabledSkills = enabledSkills,
                selectedMcpIds = draft.selectedMcpIds,
                selectedSkillIds = draft.selectedSkillIds,
                onSelectMcp = { server ->
                    controller.updateDraftText(SlashCommandParser.removeSlashToken(inputText, activeSlashToken))
                    controller.selectDraftMcp(server.id)
                },
                onSelectSkill = { skill ->
                    controller.updateDraftText(SlashCommandParser.removeSlashToken(inputText, activeSlashToken))
                    controller.selectDraftSkill(skill.id)
                }
            )
        }

        SelectedSlashChipsStrip(
            selectedMcps = selectedMcps,
            selectedSkills = selectedSkills,
            onRemoveMcp = { controller.removeDraftMcp(it) },
            onRemoveSkill = { controller.removeDraftSkill(it) }
        )

        if (attachments.isNotEmpty()) {
            DraftAttachmentsStrip(
                attachments = attachments,
                onRemove = { item -> controller.removeDraftAttachment(item) }
            )
        }

        val supportsEffort = activeModel.category == ModelCategory.CHAT &&
            activeModel.reasoningCapabilities.mode != ReasoningMode.NONE
        val effectiveEffort = activeModel.reasoningCapabilities.resolveEffectiveEffort(settings.reasoningEffort)
        val activeEffortLabel = if (supportsEffort && effectiveEffort != ReasoningEffort.OFF) {
            effectiveEffort.label
        } else {
            null
        }
        ChatComposerBar(
            inputText = inputText,
            onInputChange = { controller.updateDraftText(it) },
            canSend = inputText.isNotBlank() || attachments.isNotEmpty(),
            isGenerating = isGenerating,
            onOpenControls = {
                openSheetStep = ComposerSheetStep.MAIN
                showControlSheet = true
            },
            onSendOrStop = {
                if (isGenerating) {
                    controller.stopGeneration()
                } else {
                    val visionErr = AttachmentProcessor.validateVisionSupport(attachments, activeSupportsVision, activeSelectionLabel)
                    if (visionErr != null) {
                        controller.showNotice(visionErr, NoticeTone.ERROR)
                    } else {
                        controller.sendMessage(inputText, attachments, draft.selectedMcpIds, draft.selectedSkillIds)
                    }
                }
            },
            activeEffortLabel = activeEffortLabel,
            onOpenEffortPicker = {
                openSheetStep = ComposerSheetStep.EFFORT
                showControlSheet = true
            }
        )
    }

    if (showControlSheet) {
        ComposerControlSheet(
            settings = settings,
            models = allModels,
            initialStep = openSheetStep,
            projects = projects,
            activeProjectId = activeProjectId,
            onDismiss = { showControlSheet = false },
            onPickImage = { pendingPickerSessionId = activeSessionId; imagePicker.launch("image/*") },
            onTakePhoto = { pendingPickerSessionId = activeSessionId; cameraLauncher.launch(null) },
            onPickFile = { pendingPickerSessionId = activeSessionId; filePicker.launch("*/*") },
            onVisionUnsupported = { controller.showNotice(it, NoticeTone.ERROR) },
            onSelectModel = { model -> settingsStore.update { it.copy(activeModelId = model.uniqueKey) } },
            onSelectEffort = { effort -> settingsStore.update { it.copy(reasoningEffort = effort) } },
            onSelectProject = { pid -> controller.bindActiveSessionToProject(pid) },
            onToggleWebSearch = { enabled ->
                settingsStore.update {
                    it.withWebSearchMode(if (enabled) WebSearchMode.DEEP else WebSearchMode.OFF)
                }
            }
        )
    }

    if (showContextInspector) {
        com.titaniumai.app.components.ContextInspectorSheet(
            breakdown = contextBreakdown,
            canCompact = activeSessionId != null && messages.size >= 3 && !isGenerating,
            isCompacting = isCompacting,
            onDismiss = { showContextInspector = false },
            onCompact = { controller.compactActiveSession() }
        )
    }

    pendingApproval?.let { req ->
        ToolApprovalSheet(request = req, onDecision = { controller.resolveToolApproval(it) })
    }
}
