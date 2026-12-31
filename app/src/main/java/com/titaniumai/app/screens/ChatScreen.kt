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
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.AssistantFlowItem
import com.titaniumai.app.components.ChatComposerBar
import com.titaniumai.app.components.ChatNoticeBanner
import com.titaniumai.app.components.ChatTopHeaderBar
import com.titaniumai.app.components.ComposerControlSheet
import com.titaniumai.app.components.DraftAttachmentsStrip
import com.titaniumai.app.components.TitaniumMark
import com.titaniumai.app.components.ToolApprovalSheet
import com.titaniumai.app.components.UserMessageBubble
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.AttachmentProcessResult
import com.titaniumai.app.data.AttachmentProcessor
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChatScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages by controller.messages.collectAsState()
    val isGenerating by controller.isGenerating.collectAsState()
    val notice by controller.notice.collectAsState()
    val pendingApproval by controller.pendingToolApproval.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeModel = remember(allModels, settings.activeModelId) {
        DefaultCatalog.resolveModel(allModels, settings.activeModelId)
    }

    var inputText by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }
    var showControlSheet by remember { mutableStateOf(false) }
    var openSheetInModelPicker by remember { mutableStateOf(false) }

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
    val streamLength = messages.lastOrNull()?.let { it.content.length + it.thinking.length + it.searchTrace.length } ?: 0

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    LaunchedEffect(isGenerating, streamLength) {
        if (isGenerating && isNearBottom && !listState.isScrollInProgress && messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    AttachmentProcessor.processUri(context, uri, true, activeModel.supportsVision, activeModel.displayName)
                }
                when (res) {
                    is AttachmentProcessResult.Success -> attachments = attachments + res.item
                    is AttachmentProcessResult.Rejected -> controller.showNotice(res.reason)
                }
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    AttachmentProcessor.processUri(context, uri, false, activeModel.supportsVision, activeModel.displayName)
                }
                when (res) {
                    is AttachmentProcessResult.Success -> {
                        attachments = attachments + res.item
                        if (res.item.wasTruncated) {
                            controller.showNotice("${res.item.name}: İlk 40.000 karakter aktarıldı.")
                        }
                    }
                    is AttachmentProcessResult.Rejected -> controller.showNotice(res.reason)
                }
            }
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    AttachmentProcessor.processCameraBitmap(context, bmp, activeModel.supportsVision, activeModel.displayName)
                }
                when (res) {
                    is AttachmentProcessResult.Success -> attachments = attachments + res.item
                    is AttachmentProcessResult.Rejected -> controller.showNotice(res.reason)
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

        if (!notice.isNullOrBlank()) {
            ChatNoticeBanner(notice = notice.orEmpty(), onDismiss = { controller.clearNotice() })
        }

        if (messages.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TitaniumMark(size = 40.dp, tint = palette.onBackground)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Nasıl yardımcı olabilirim?", style = MaterialTheme.typography.titleLarge, color = palette.onBackground)
                }
            }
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
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.surfaceContainerHigh)
                            .border(1.dp, palette.outlineVariant, RoundedCornerShape(999.dp))
                            .clickable {
                                scope.launch {
                                    if (messages.isNotEmpty()) {
                                        listState.animateScrollToItem(messages.lastIndex, Int.MAX_VALUE)
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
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
                onRemove = { item ->
                    attachments = attachments - item
                    val path = item.filePath
                    if (!path.isNullOrBlank()) {
                        scope.launch(Dispatchers.IO) { AttachmentProcessor.deleteFiles(listOf(path)) }
                    }
                }
            )
        }

        ChatComposerBar(
            inputText = inputText,
            onInputChange = { inputText = it },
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
                        controller.showNotice(visionErr)
                    } else {
                        val toSend = inputText
                        val attached = attachments
                        inputText = ""
                        attachments = emptyList()
                        controller.sendMessage(toSend, attached)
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
            onPickImage = { imagePicker.launch("image/*") },
            onTakePhoto = { cameraLauncher.launch(null) },
            onPickFile = { filePicker.launch("*/*") },
            onVisionUnsupported = { controller.showNotice(it) },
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
