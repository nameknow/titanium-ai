package com.titaniumai.app.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.ChatMessage
import com.titaniumai.app.data.MessageRole
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun ChatMessageList(
    messages: List<ChatMessage>,
    listState: LazyListState,
    isGenerating: Boolean,
    isNearBottom: Boolean,
    hasActiveProject: Boolean = false,
    onScrollToBottom: () -> Unit,
    onEditAndResend: (messageId: String, updated: String) -> Unit,
    onRegenerate: () -> Unit,
    onContinue: (messageId: String) -> Unit,
    onDeleteMessage: (messageId: String) -> Boolean,
    onSaveToProjectNote: ((title: String, content: String) -> Unit)? = null,
    onSaveToMemory: ((category: com.titaniumai.app.data.MemoryCategory, content: String) -> Unit)? = null,
    onForkFromMessage: ((messageId: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalTitaniumPalette.current
    Box(modifier = modifier.fillMaxWidth()) {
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
                        onEditAndResend = { edited -> onEditAndResend(msg.id, edited) },
                        onDelete = { onDeleteMessage(msg.id) },
                        onForkFromHere = onForkFromMessage?.let { fork -> { fork(msg.id) } }
                    )
                } else {
                    AssistantFlowItem(
                        msg = msg,
                        isLast = msg.id == messages.lastOrNull()?.id,
                        isGenerating = isGenerating,
                        hasActiveProject = hasActiveProject,
                        onRegenerate = onRegenerate,
                        onContinue = { onContinue(msg.id) },
                        onDelete = { onDeleteMessage(msg.id) },
                        onSaveToProjectNote = onSaveToProjectNote,
                        onSaveToMemory = onSaveToMemory,
                        onForkFromHere = onForkFromMessage?.let { fork -> { fork(msg.id) } }
                    )
                }
            }
        }

        AnimatedVisibility(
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
                    .clickable(onClick = onScrollToBottom)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, null, tint = palette.onBackground, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("En alta in", style = MaterialTheme.typography.labelMedium, color = palette.onBackground)
            }
        }
    }
}
