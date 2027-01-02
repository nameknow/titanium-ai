package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@Composable
fun ProjectsScreen(
    controller: ChatController,
    onOpenDrawer: () -> Unit,
    onOpenProject: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val projects by controller.projects.collectAsState()
    val sessions by controller.sessions.collectAsState()
    val noteCounts by controller.noteCountsByProject.collectAsState()
    var showCreateDialog by remember { mutableStateOf(false) }

    val chatCountsByProject = remember(sessions) {
        sessions.mapNotNull { it.projectId }.groupingBy { it }.eachCount()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Menu, "Menü", tint = palette.onBackground)
            }
            Text(
                text = "Projeler",
                style = MaterialTheme.typography.titleLarge,
                color = palette.onBackground,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Add, "Yeni Proje", tint = palette.onBackground)
            }
        }

        if (projects.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(40.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Henüz proje yok",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Uzun soluklu çalışmalar için özel talimatlar ve sabit bilgi kartları barındıran projeler oluşturun.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { showCreateDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAction,
                        contentColor = palette.onPrimaryAction
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Yeni Proje Oluştur")
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(projects, key = { it.id }) { project ->
                    val chatCount = chatCountsByProject[project.id] ?: 0
                    val noteCount = noteCounts[project.id] ?: 0
                    ProjectListCard(
                        project = project,
                        chatCount = chatCount,
                        noteCount = noteCount,
                        onClick = { onOpenProject(project.id) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        ProjectEditorDialog(
            initial = null,
            onDismiss = { showCreateDialog = false },
            onSave = { name, desc, instr ->
                val now = System.currentTimeMillis()
                val created = ProjectItem(
                    name = name,
                    description = desc,
                    instruction = instr,
                    createdAt = now,
                    updatedAt = now
                )
                controller.upsertProject(created)
                showCreateDialog = false
                feedback.showInfo("\"$name\" projesi oluşturuldu", haptic = true)
            }
        )
    }
}

@Composable
private fun ProjectListCard(
    project: ProjectItem,
    chatCount: Int,
    noteCount: Int,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceContainer)
            .titaniumCardBorder(palette, shape)
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = project.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (project.description.isNotBlank()) {
            Text(
                text = project.description,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "$chatCount sohbet · $noteCount bilgi kartı",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onSurfaceVariant
        )
    }
}
