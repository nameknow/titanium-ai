package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.data.AppScreen
import com.titaniumai.app.data.ChatSession
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
fun SplitNavigationDrawer(
    isDrawerOpen: Boolean,
    currentScreen: AppScreen,
    activeSessionId: String?,
    sessions: List<ChatSession>,
    onSearchContent: suspend (String) -> Set<String>,
    onSelectScreen: (AppScreen) -> Unit,
    onSelectSession: (String) -> Unit,
    onNewChat: () -> Unit,
    onDeleteSession: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }

    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var contentMatchIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Ensure keyboard never auto-opens when drawer opens or closes
    LaunchedEffect(isDrawerOpen) {
        if (!isDrawerOpen) {
            isSearching = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(isSearching) {
        if (isSearching) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        contentMatchIds = if (trimmed.isEmpty()) emptySet() else onSearchContent(trimmed)
    }

    val filteredSessions = remember(sessions, query, contentMatchIds) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) sessions
        else sessions.filter { it.title.contains(trimmed, ignoreCase = true) || it.id in contentMatchIds }
    }

    ModalDrawerSheet(
        drawerContainerColor = palette.surfaceContainer,
        drawerContentColor = palette.onBackground,
        modifier = Modifier.width(304.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TitaniumMark(size = 24.dp, tint = palette.onBackground)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Titanium AI",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.onBackground
                    )
                }
                IconButton(onClick = onNewChat, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Yeni Sohbet",
                        tint = palette.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // TOP HALF: Pages (Modeller, API, MCP & Skills, Docs, Ayarlar)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.46f)
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                DrawerPageItem("Modeller", Icons.Outlined.Layers, currentScreen == AppScreen.MODELS) {
                    onSelectScreen(AppScreen.MODELS)
                }
                DrawerPageItem("API", Icons.Outlined.Key, currentScreen == AppScreen.API) {
                    onSelectScreen(AppScreen.API)
                }
                DrawerPageItem("MCP & Skills", Icons.Outlined.Extension, currentScreen == AppScreen.MCP_SKILLS) {
                    onSelectScreen(AppScreen.MCP_SKILLS)
                }
                DrawerPageItem("Docs", Icons.AutoMirrored.Outlined.MenuBook, currentScreen == AppScreen.DOCS) {
                    onSelectScreen(AppScreen.DOCS)
                }
                DrawerPageItem("Ayarlar", Icons.Outlined.Settings, currentScreen == AppScreen.SETTINGS) {
                    onSelectScreen(AppScreen.SETTINGS)
                }
            }

            HorizontalDivider(
                color = palette.outlineVariant,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            // BOTTOM HALF: Chats (Sohbetler)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.54f)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Sohbetler",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )

                // Tap-to-activate search bar: never steals focus on drawer open
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceContainerHigh)
                        .clickable(enabled = !isSearching) { isSearching = true }
                        .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = palette.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    if (isSearching) {
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.onBackground),
                            cursorBrush = SolidColor(palette.onBackground),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocusRequester),
                            decorationBox = { inner ->
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Sohbetlerde ara...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.onSurfaceVariant
                                    )
                                }
                                inner()
                            }
                        )
                        IconButton(
                            onClick = {
                                query = ""
                                isSearching = false
                                focusManager.clearFocus(force = true)
                                keyboardController?.hide()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Aramayı kapat",
                                tint = palette.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Text(
                            text = if (query.isBlank()) "Sohbetlerde ara..." else query,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (query.isBlank()) palette.onSurfaceVariant else palette.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                if (filteredSessions.isEmpty()) {
                    Text(
                        text = if (query.isBlank()) "Henüz sohbet yok" else "Eşleşen sohbet yok",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(filteredSessions, key = { it.id }) { session ->
                            val isSelected = currentScreen == AppScreen.CHAT && session.id == activeSessionId
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) palette.surfaceContainerHigh else palette.surfaceContainer
                                    )
                                    .clickable { onSelectSession(session.id) }
                                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = null,
                                    tint = palette.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = session.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onDeleteSession(session.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Sil",
                                        tint = palette.onSurfaceVariant.copy(alpha = 0.7f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerPageItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.surfaceContainerHigh else palette.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) palette.onBackground else palette.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = palette.onBackground
        )
    }
}
