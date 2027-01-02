package com.titaniumai.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

interface ProjectStore {
    fun listProjects(): List<ProjectItem>
    fun getProject(projectId: String): ProjectItem?
    fun upsertProject(project: ProjectItem)
    fun deleteProject(projectId: String)
    fun listNotes(projectId: String): List<ProjectNote>
    fun upsertNote(note: ProjectNote)
    fun deleteNote(noteId: String)
    fun countNotesByProject(): Map<String, Int>
}

class ProjectRepository(
    private val dbHelper: SQLiteOpenHelper
) : ProjectStore {

    override fun listProjects(): List<ProjectItem> {
        val list = mutableListOf<ProjectItem>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, name, description, instruction, created_at, updated_at FROM projects ORDER BY updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ProjectItem(
                        id = c.getString(0),
                        name = c.getString(1),
                        description = c.getString(2),
                        instruction = c.getString(3),
                        createdAt = c.getLong(4),
                        updatedAt = c.getLong(5)
                    )
                )
            }
        }
        return list
    }

    override fun getProject(projectId: String): ProjectItem? {
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, name, description, instruction, created_at, updated_at FROM projects WHERE id = ?",
            arrayOf(projectId)
        ).use { c ->
            if (!c.moveToFirst()) return null
            return ProjectItem(
                id = c.getString(0),
                name = c.getString(1),
                description = c.getString(2),
                instruction = c.getString(3),
                createdAt = c.getLong(4),
                updatedAt = c.getLong(5)
            )
        }
    }

    override fun upsertProject(project: ProjectItem) {
        val values = ContentValues().apply {
            put("id", project.id)
            put("name", project.name.trim())
            put("description", project.description.trim())
            put("instruction", project.instruction.trim())
            put("created_at", project.createdAt)
            put("updated_at", project.updatedAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict("projects", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteProject(projectId: String) {
        val db = dbHelper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("project_notes", "project_id = ?", arrayOf(projectId))
            val clearValues = ContentValues().apply { putNull("project_id") }
            db.update("sessions", clearValues, "project_id = ?", arrayOf(projectId))
            db.delete("projects", "id = ?", arrayOf(projectId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun listNotes(projectId: String): List<ProjectNote> {
        val list = mutableListOf<ProjectNote>()
        dbHelper.readableDatabase.rawQuery(
            """
            SELECT id, project_id, title, content, enabled, sort_order, created_at, updated_at
            FROM project_notes
            WHERE project_id = ?
            ORDER BY sort_order ASC, created_at ASC
            """.trimIndent(),
            arrayOf(projectId)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ProjectNote(
                        id = c.getString(0),
                        projectId = c.getString(1),
                        title = c.getString(2),
                        content = c.getString(3),
                        enabled = c.getInt(4) == 1,
                        sortOrder = c.getInt(5),
                        createdAt = c.getLong(6),
                        updatedAt = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    override fun upsertNote(note: ProjectNote) {
        val values = ContentValues().apply {
            put("id", note.id)
            put("project_id", note.projectId)
            put("title", note.title.trim())
            put("content", note.content.trim())
            put("enabled", if (note.enabled) 1 else 0)
            put("sort_order", note.sortOrder)
            put("created_at", note.createdAt)
            put("updated_at", note.updatedAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict("project_notes", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteNote(noteId: String) {
        dbHelper.writableDatabase.delete("project_notes", "id = ?", arrayOf(noteId))
    }

    override fun countNotesByProject(): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT project_id, COUNT(*) FROM project_notes GROUP BY project_id",
            null
        ).use { c ->
            while (c.moveToNext()) {
                counts[c.getString(0)] = c.getInt(1)
            }
        }
        return counts
    }
}
