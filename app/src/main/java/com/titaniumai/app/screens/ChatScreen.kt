package com.titaniumai.app.screens

import android.graphics.Bitmap
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.AssistantFlowItem
import com.titaniumai.app.components.ChatComposerBar
import com.titaniumai.app.components.ComposerControlSheet
import com.titaniumai.app.components.TitaniumMark
import com.titaniumai.app.components.UserMessageBubble
import com.titaniumai.app.components.readUriAsAttachment
import com.titaniumai.app.data.AttachmentItem
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.data.SettingsStore
import com.titaniumai.app.ui.LocalTitaniumPalette
import java.io.ByteArrayOutputStream

@Composable
fun ChatScreen(
    controller: ChatController,
    settingsStore: SettingsStore,
    onOpenDrawer: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val context = LocalContext.current
    val messages by controller.messages.collectAsState()
    val sessions by controller.sessions.collectAsState()
    val activeSessionId by controller.activeSessionId.collectAsState()
    val isGenerating by controller.isGenerating.collectAsState()
    val settings by settingsStore.settings.collectAsState()
    val customModels by controller.customModels.collectAsState()
    val allModels = remember(customModels) { controller.allModels() }

    var inputText by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }
    var showControlSheet by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) readUriAsAttachment(context, uri, isImage = true)?.let { attachments = attachments + it }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) readUriAsAttachment(context, uri, isImage = false)?.let { attachments = attachments + it }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            val stream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, stream)
            val b64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
            attachments = attachments + AttachmentItem("kamera.jpg", "image/jpeg", base64Data = b64)
        }
    }

    val activeTitle = remember(sessions, activeSessionId) {
        sessions.firstOrNull { it.id == activeSessionId }?.title ?: "Titanium AI"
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
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
            }
            Text(
                text = activeTitle,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            )
            IconButton(onClick = { controller.startNewChat() }) {
                Icon(Icons.Outlined.Edit, contentDescription = "Yeni Sohbet", tint = palette.onBackground, modifier = Modifier.size(21.dp))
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
                        UserMessageBubble(msg)
                    } else {
                        AssistantFlowItem(
                            msg = msg,
                            isLast = msg.id == messages.lastOrNull()?.id,
                            isGenerating = isGenerating,
                            onRegenerate = { controller.regenerateLast() }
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
                            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Text(item.name, style = MaterialTheme.typography.labelMedium, color = palette.onBackground, maxLines = 1)
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Kaldır",
                            tint = palette.onSurfaceVariant,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { attachments = attachments - item }
                        )
                    }
                }
            }
        }

        ChatComposerBar(
            inputText = inputText,
            onInputChange = { inputText = it },
            canSend = inputText.isNotBlank() || attachments.isNotEmpty(),
            isGenerating = isGenerating,
            onOpenControls = { showControlSheet = true },
            onSendOrStop = {
                if (isGenerating) {
                    controller.stopGeneration()
                } else {
                    val toSend = inputText
                    val attached = attachments
                    inputText = ""
                    attachments = emptyList()
                    controller.sendMessage(toSend, attached)
                }
            }
        )
    }

    if (showControlSheet) {
        ComposerControlSheet(
            settings = settings,
            models = allModels,
            onDismiss = { showControlSheet = false },
            onPickImage = { imagePicker.launch("image/*") },
            onTakePhoto = { cameraLauncher.launch(null) },
            onPickFile = { filePicker.launch("*/*") },
            onSelectModel = { model -> settingsStore.update { it.copy(activeModelId = model.id) } },
            onSelectEffort = { effort -> settingsStore.update { it.copy(reasoningEffort = effort) } },
            onToggleWebSearch = { enabled -> settingsStore.update { it.copy(webSearchEnabled = enabled) } },
            onToggleMcpSkills = { enabled -> settingsStore.update { it.copy(mcpSkillsEnabled = enabled) } }
        )
    }
}
