package com.titaniumai.app.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.AssistantFlowItem
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.ChatComposerBar
import com.titaniumai.app.components.ComposerControlSheet
import com.titaniumai.app.components.TitaniumMark
import com.titaniumai.app.components.UserMessageBubble
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.AttachmentProcessResult
import com.titaniumai.app.data.AttachmentProcessor
import com.titaniumai.app.data.ChatController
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
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }
    val activeModel = remember(allModels, settings.activeModelId) {
        com.titaniumai.app.data.DefaultCatalog.resolveModel(allModels, settings.activeModelId)
    }

    var inputText by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }
    var showControlSheet by remember { mutableStateOf(false) }
    var openSheetInModelPicker by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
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
                    is AttachmentProcessResult.Success -> attachments = attachments + res.item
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = 228.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceContainer)
                    .border(1.dp, palette.outlineVariant, RoundedCornerShape(999.dp))
                    .clickable {
                        openSheetInModelPicker = true
                        showControlSheet = true
                    }
                    .padding(start = 8.dp, end = 10.dp, top = 7.dp, bottom = 7.dp)
            ) {
                BrandIcon(brand = resolveModelBrand(activeModel), size = 16.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = activeModel.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Model seç",
                    tint = palette.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(onClick = { controller.startNewChat() }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Yeni Sohbet",
                    tint = palette.onBackground,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        if (!notice.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceContainerHigh)
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            ) {
                Text(
                    text = notice.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.errorText,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { controller.clearNotice() }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Uyarıyı kapat", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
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
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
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
        }

        if (attachments.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                items(attachments) { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceContainerHigh)
                            .padding(start = 10.dp, end = 2.dp)
                    ) {
                        Text(item.name, style = MaterialTheme.typography.labelMedium, color = palette.onBackground, maxLines = 1)
                        IconButton(
                            onClick = { attachments = attachments - item },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kaldır",
                                tint = palette.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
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
                    val visionErr = AttachmentProcessor.validateVisionSupport(
                        attachments = attachments,
                        supportsVision = activeModel.supportsVision,
                        modelName = activeModel.displayName
                    )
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
}
