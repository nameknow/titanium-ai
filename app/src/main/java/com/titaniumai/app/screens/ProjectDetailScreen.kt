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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.data.ChatController
import com.titaniumai.app.data.ProjectNote
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

@Composable
fun ProjectDetailScreen(
    projectId: String,
    controller: ChatController,
    onBack: () -> Unit,
    onStartChatInProject: (String) -> Unit,
    onOpenSession: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    val projects by controller.projects.collectAsState()
    val notesByProject by controller.notesByProject.collectAsState()
    val sessions by controller.sessions.collectAsState()

    val project = remember(projects, projectId) { projects.firstOrNull { it.id == projectId } }
    val notes = notesByProject[projectId].orEmpty()
    val projectSessions = remember(sessions, projectId) { sessions.filter { it.projectId == projectId } }

    var showEditProject by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<ProjectNote?>(null) }
    var showAddNote by remember { mutableStateOf(false) }
    var confirmDeleteProject by remember { mutableStateOf(false) }

    LaunchedEffect(projectId) { controller.loadProjectNotes(projectId) }

    if (project == null) {
        LaunchedEffect(Unit) { onBack() }
        return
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
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri", tint = palette.onBackground)
            }
            Text(
                text = project.name,
                style = MaterialTheme.typography.titleLarge,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            IconButton(onClick = { showEditProject = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Edit, "Projeyi düzenle", tint = palette.onBackground)
            }
            IconButton(onClick = { confirmDeleteProject = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.DeleteOutline, "Projeyi sil", tint = palette.errorText)
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            item {
                Button(
                    onClick = { onStartChatInProject(project.id) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAction,
                        contentColor = palette.onPrimaryAction
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Bu Projede Yeni Sohbet Başlat")
                }
            }

            item {
                val shape = RoundedCornerShape(14.dp)
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(palette.surfaceContainer)
                        .titaniumCardBorder(palette, shape)
                        .clickable { showEditProject = true }
                        .padding(14.dp)
                ) {
                    Text(
                        text = "Proje Özel Talimatı",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accent
                    )
                    Text(
                        text = project.instruction.ifBlank { "Henüz özel talimat eklenmedi. Düzenlemek için dokunun." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (project.instruction.isBlank()) palette.onSurfaceVariant else palette.onBackground
                    )
                }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Sabit Bilgi Kartları (${notes.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.onBackground
                    )
                    TextButton(onClick = { showAddNote = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Kart Ekle")
                    }
                }
            }

            if (notes.isEmpty()) {
                item {
                    Text(
                        text = "Bu projedeki her sohbette otomatik hatırlanacak kararları, kısıtları ve referans notları buraya ekleyin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )
                }
            } else {
                items(notes, key = { it.id }) { note ->
                    ProjectNoteCard(
                        note = note,
                        onToggle = { enabled ->
                            controller.upsertProjectNote(note.copy(enabled = enabled, updatedAt = System.currentTimeMillis()))
                        },
                        onEdit = { editingNote = note },
                        onDelete = {
                            controller.deleteProjectNote(projectId, note.id)
                            feedback.showInfo("Bilgi kartı silindi")
                        }
                    )
                }
            }

            item {
                Text(
                    text = "Proje Sohbetleri (${projectSessions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onBackground,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            if (projectSessions.isEmpty()) {
                item {
                    Text(
                        text = "Bu projeye bağlı sohbet bulunmuyor.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )
                }
            } else {
                items(projectSessions, key = { it.id }) { session ->
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(shape)
                            .background(palette.surfaceContainer)
                            .titaniumCardBorder(palette, shape)
                            .clickable { onOpenSession(session.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            tint = palette.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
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
                    }
                }
            }
        }
    }

    if (showEditProject) {
        ProjectEditorDialog(
            initial = project,
            onDismiss = { showEditProject = false },
            onSave = { name, desc, instr ->
                controller.upsertProject(
                    project.copy(name = name, description = desc, instruction = instr, updatedAt = System.currentTimeMillis())
                )
                showEditProject = false
                feedback.showInfo("Proje güncellendi")
            }
        )
    }

    if (showAddNote || editingNote != null) {
        val currentNote = editingNote
        ProjectNoteEditorDialog(
            initial = currentNote,
            onDismiss = {
                showAddNote = false
                editingNote = null
            },
            onSave = { title, content ->
                val now = System.currentTimeMillis()
                val noteToSave = currentNote?.copy(title = title, content = content, updatedAt = now)
                    ?: ProjectNote(
                        projectId = projectId,
                        title = title,
                        content = content,
                        enabled = true,
                        sortOrder = notes.size,
                        createdAt = now,
                        updatedAt = now
                    )
                controller.upsertProjectNote(noteToSave)
                showAddNote = false
                editingNote = null
                feedback.showInfo("Bilgi kartı kaydedildi")
            }
        )
    }

    if (confirmDeleteProject) {
        ConfirmDestructiveDialog(
            title = "Proje silinsin mi?",
            message = "\"${project.name}\" projesi ve sabit bilgi kartları silinecek. Sohbetleriniz korunur.",
            confirmLabel = "Sil",
            onDismiss = { confirmDeleteProject = false },
            onConfirm = {
                confirmDeleteProject = false
                controller.deleteProject(projectId)
                feedback.showInfo("Proje silindi")
                onBack()
            }
        )
    }
}
