package com.titaniumai.app.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reactive state holder for local Projects, Project Notes, and User Memories.
 */
internal class WorkspaceStateManager(
    private val projectStore: ProjectStore?,
    private val memoryStore: MemoryStore?,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher
) {
    private val _projects = MutableStateFlow<List<ProjectItem>>(emptyList())
    val projects: StateFlow<List<ProjectItem>> = _projects.asStateFlow()

    private val _noteCountsByProject = MutableStateFlow<Map<String, Int>>(emptyMap())
    val noteCountsByProject: StateFlow<Map<String, Int>> = _noteCountsByProject.asStateFlow()

    private val _notesByProject = MutableStateFlow<Map<String, List<ProjectNote>>>(emptyMap())
    val notesByProject: StateFlow<Map<String, List<ProjectNote>>> = _notesByProject.asStateFlow()

    private val _memories = MutableStateFlow<List<MemoryItem>>(emptyList())
    val memories: StateFlow<List<MemoryItem>> = _memories.asStateFlow()

    suspend fun refresh() {
        if (projectStore == null && memoryStore == null) return
        val (loadedProjects, loadedCounts, loadedMemories) = withContext(ioDispatcher) {
            Triple(
                projectStore?.listProjects().orEmpty(),
                projectStore?.countNotesByProject().orEmpty(),
                memoryStore?.listMemories().orEmpty()
            )
        }
        _projects.value = loadedProjects
        _noteCountsByProject.value = loadedCounts
        _memories.value = loadedMemories
    }

    fun loadNotesForProject(projectId: String) {
        val store = projectStore ?: return
        scope.launch {
            val loaded = withContext(ioDispatcher) { store.listNotes(projectId) }
            _notesByProject.value = _notesByProject.value + (projectId to loaded)
        }
    }

    suspend fun loadProjectContext(projectId: String?): Pair<ProjectItem?, List<ProjectNote>> {
        if (projectId.isNullOrBlank() || projectStore == null) return null to emptyList()
        return withContext(ioDispatcher) {
            val project = projectStore.getProject(projectId)
            val notes = if (project != null) projectStore.listNotes(projectId) else emptyList()
            project to notes
        }
    }

    suspend fun loadEnabledMemories(): List<MemoryItem> {
        val store = memoryStore ?: return emptyList()
        return withContext(ioDispatcher) { store.listEnabledMemories() }
    }

    fun upsertProject(project: ProjectItem) {
        val store = projectStore ?: return
        scope.launch {
            withContext(ioDispatcher) { store.upsertProject(project) }
            refresh()
        }
    }

    fun deleteProject(projectId: String, onAfterDelete: () -> Unit = {}) {
        val store = projectStore ?: return
        scope.launch {
            withContext(ioDispatcher) { store.deleteProject(projectId) }
            _notesByProject.value = _notesByProject.value - projectId
            refresh()
            onAfterDelete()
        }
    }

    fun upsertProjectNote(note: ProjectNote) {
        val store = projectStore ?: return
        scope.launch {
            withContext(ioDispatcher) { store.upsertNote(note) }
            val reloaded = withContext(ioDispatcher) { store.listNotes(note.projectId) }
            _notesByProject.value = _notesByProject.value + (note.projectId to reloaded)
            _noteCountsByProject.value = withContext(ioDispatcher) { store.countNotesByProject() }
        }
    }

    fun deleteProjectNote(projectId: String, noteId: String) {
        val store = projectStore ?: return
        scope.launch {
            withContext(ioDispatcher) { store.deleteNote(noteId) }
            val reloaded = withContext(ioDispatcher) { store.listNotes(projectId) }
            _notesByProject.value = _notesByProject.value + (projectId to reloaded)
            _noteCountsByProject.value = withContext(ioDispatcher) { store.countNotesByProject() }
        }
    }

    fun upsertMemory(memory: MemoryItem) {
        val store = memoryStore ?: return
        scope.launch {
            withContext(ioDispatcher) { store.upsertMemory(memory) }
            _memories.value = withContext(ioDispatcher) { store.listMemories() }
        }
    }

    fun deleteMemory(memoryId: String) {
        val store = memoryStore ?: return
        scope.launch {
            withContext(ioDispatcher) { store.deleteMemory(memoryId) }
            _memories.value = withContext(ioDispatcher) { store.listMemories() }
        }
    }

    fun saveNoteFromMessage(projectId: String, title: String, content: String, nowMs: Long) {
        val existingCount = _notesByProject.value[projectId]?.size ?: 0
        upsertProjectNote(
            ProjectNote(
                projectId = projectId,
                title = title.trim().ifBlank { "Kaydedilen Not" },
                content = content.trim(),
                enabled = true,
                sortOrder = existingCount,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        )
    }

    fun saveMemoryFromMessage(category: MemoryCategory, content: String, sessionId: String?, nowMs: Long) {
        upsertMemory(
            MemoryItem(
                category = category,
                content = content.trim(),
                enabled = true,
                sourceSessionId = sessionId,
                createdAt = nowMs,
                updatedAt = nowMs
            )
        )
    }
}
