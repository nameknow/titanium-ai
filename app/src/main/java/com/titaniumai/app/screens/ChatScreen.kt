package com.titaniumai.app.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.AssistantFlowItem
import com.titaniumai.app.components.ChatComposerBar
import com.titaniumai.app.components.ChatEmptyState
import com.titaniumai.app.components.ChatNoticeBanner
import com.titaniumai.app.components.ChatTopHeaderBar
import com.titaniumai.app.components.ComposerControlSheet
import com.titaniumai.app.components.DraftAttachmentsStrip
import com.titaniumai.app.components.ToolApprovalSheet
import com.titaniumai.app.components.UserMessageBubble
import com.titaniumai.app.data.AttachmentProcessResult
import com.titaniumai.app.data.AttachmentProcessor
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ChatDraft
import com.titaniumai.app.data.ChatDraftStore
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.KeystoreVault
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
    vault: KeystoreVault,
    onOpenDrawer: () -> Unit,
    onNavigateToApi: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages by controller.messages.collectAsState()
    val activeSessionId by controller.activeSessionId.collectAsState()
    val drafts by controller.drafts.collectAsState()
    val isGenerating by controller.isGenerating.collectAsState()
    val uiNotice by controller.uiNotice.collectAsState()
    val pendingApproval by controller.pendingToolApproval.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeModel = remember(allModels, settings.activeModelId) {
        DefaultCatalog.resolveModel(allModels, settings.activeModelId)
    }

    val draft = drafts[ChatDraftStore.keyFor(activeSessionId)] ?: ChatDraft()
    val inputText = draft.text
    val attachments = draft.attachments

    var hasAnyApiKey by remember { mutableStateOf(true) }
    LaunchedEffect(activeSessionId, messages.isEmpty()) {
        if (messages.isEmpty()) {
            hasAnyApiKey = withContext(Dispatchers.IO) { vault.hasAnyApiKey() }
        }
    }

    var showControlSheet by remember { mutableStateOf(false) }
    var openSheetInModelPicker by remember { mutableStateOf(false) }
    var pendingPickerSessionId by remember { mutableStateOf<String?>(null) }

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
    val streamLength = messages.lastOrNull()?.let { it.content.length + it.thinking.length + it.searchTrace.length } ?: 0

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

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val targetSession = pendingPickerSessionId
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    AttachmentProcessor.processUri(context, uri, true, activeModel.supportsVision, activeModel.displayName)
                }
                when (res) {
                    is AttachmentProcessResult.Success -> controller.addDraftAttachment(res.item, targetSession)
                    is AttachmentProcessResult.Rejected -> controller.showNotice(res.reason, NoticeTone.ERROR)
                }
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val targetSession = pendingPickerSessionId
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    AttachmentProcessor.processUri(context, uri, false, activeModel.supportsVision, activeModel.displayName)
                }
                when (res) {
                    is AttachmentProcessResult.Success -> {
                        controller.addDraftAttachment(res.item, targetSession)
                        if (res.item.wasTruncated) {
                            controller.showNotice("${res.item.name}: İlk 40.000 karakter aktarıldı.", NoticeTone.INFO)
                        }
                    }
                    is AttachmentProcessResult.Rejected -> controller.showNotice(res.reason, NoticeTone.ERROR)
                }
            }
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        val targetSession = pendingPickerSessionId
        if (bmp != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    AttachmentProcessor.processCameraBitmap(context, bmp, activeModel.supportsVision, activeModel.displayName)
                }
                when (res) {
                    is AttachmentProcessResult.Success -> controller.addDraftAttachment(res.item, targetSession)
                    is AttachmentProcessResult.Rejected -> controller.showNotice(res.reason, NoticeTone.ERROR)
                }
            }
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
                openSheetInModelPicker = true
                showControlSheet = true
            },
            onNewChat = { controller.startNewChat() }
        )

        uiNotice?.takeIf { it.message.isNotBlank() }?.let { activeNotice ->
            ChatNoticeBanner(notice = activeNotice, onDismiss = { controller.clearNotice() })
        }

        if (messages.isEmpty()) {
            ChatEmptyState(
                hasAnyApiKey = hasAnyApiKey,
                onNavigateToApi = onNavigateToApi,
                onSelectPrompt = { prompt -> controller.updateDraftText(prompt) },
                modifier = Modifier.weight(1f)
            )
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(messages, key = { it.id }) { msg ->
                        if (msg.role == MessageRole.USER) {
                            UserMessageBubble(
                                msg = msg,
                                isGenerating = isGenerating,
                                onEditAndResend = { edited -> controller.editAndResend(msg.id, edited) },
                                onDelete = { controller.deleteMessage(msg.id) }
                            )
                        } else {
                            AssistantFlowItem(
                                msg = msg,
                                isLast = msg.id == messages.lastOrNull()?.id,
                                isGenerating = isGenerating,
                                onRegenerate = { controller.regenerateLast() },
                                onContinue = { controller.continueInterrupted(msg.id) },
                                onDelete = { controller.deleteMessage(msg.id) }
                            )
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isNearBottom && messages.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.surfaceContainerHigh)
                            .border(1.dp, palette.outlineVariant, RoundedCornerShape(999.dp))
                            .semantics { role = Role.Button }
                            .clickable {
                                scope.launch {
                                    if (messages.isNotEmpty()) {
                                        listState.animateScrollToItem(messages.lastIndex, Int.MAX_VALUE)
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, null, tint = palette.onBackground, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("En alta in", style = MaterialTheme.typography.labelMedium, color = palette.onBackground)
                    }
                }
            }
        }

        if (attachments.isNotEmpty()) {
            DraftAttachmentsStrip(
                attachments = attachments,
                onRemove = { item -> controller.removeDraftAttachment(item) }
            )
        }

        ChatComposerBar(
            inputText = inputText,
            onInputChange = { controller.updateDraftText(it) },
            canSend = inputText.isNotBlank() || attachments.isNotEmpty(),
            isGenerating = isGenerating,
            onOpenControls = {
                openSheetInModelPicker = false
                showControlSheet = true
            },
            onSendOrStop = {
                if (isGenerating) {
                    controller.stopGeneration()
                } else {
                    val visionErr = AttachmentProcessor.validateVisionSupport(attachments, activeModel.supportsVision, activeModel.displayName)
                    if (visionErr != null) {
                        controller.showNotice(visionErr, NoticeTone.ERROR)
                    } else {
                        controller.sendMessage(inputText, attachments)
                    }
                }
            }
        )
    }

    if (showControlSheet) {
        ComposerControlSheet(
            settings = settings,
            models = allModels,
            initialPickingModel = openSheetInModelPicker,
            onDismiss = { showControlSheet = false },
            onPickImage = { pendingPickerSessionId = activeSessionId; imagePicker.launch("image/*") },
            onTakePhoto = { pendingPickerSessionId = activeSessionId; cameraLauncher.launch(null) },
            onPickFile = { pendingPickerSessionId = activeSessionId; filePicker.launch("*/*") },
            onVisionUnsupported = { controller.showNotice(it, NoticeTone.ERROR) },
            onSelectModel = { model -> settingsStore.update { it.copy(activeModelId = model.uniqueKey) } },
            onSelectEffort = { effort -> settingsStore.update { it.copy(reasoningEffort = effort) } },
            onToggleWebSearch = { enabled -> settingsStore.update { it.copy(webSearchEnabled = enabled) } },
            onToggleMcpSkills = { enabled -> settingsStore.update { it.copy(mcpSkillsEnabled = enabled) } }
        )
    }

    pendingApproval?.let { req ->
        ToolApprovalSheet(request = req, onDecision = { controller.resolveToolApproval(it) })
    }
}
