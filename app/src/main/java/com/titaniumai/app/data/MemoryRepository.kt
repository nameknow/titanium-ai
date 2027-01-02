package com.titaniumai.app.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

interface MemoryStore {
    fun listMemories(): List<MemoryItem>
    fun listEnabledMemories(): List<MemoryItem>
    fun upsertMemory(memory: MemoryItem)
    fun deleteMemory(memoryId: String)
}

class MemoryRepository(
    private val dbHelper: SQLiteOpenHelper
) : MemoryStore {

    override fun listMemories(): List<MemoryItem> = queryMemories(onlyEnabled = false)

    override fun listEnabledMemories(): List<MemoryItem> = queryMemories(onlyEnabled = true)

    override fun upsertMemory(memory: MemoryItem) {
        val values = ContentValues().apply {
            put("id", memory.id)
            put("category", memory.category.name)
            put("content", memory.content.trim())
            put("enabled", if (memory.enabled) 1 else 0)
            if (memory.sourceSessionId.isNullOrBlank()) {
                putNull("source_session_id")
            } else {
                put("source_session_id", memory.sourceSessionId)
            }
            put("created_at", memory.createdAt)
            put("updated_at", memory.updatedAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict("memories", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun deleteMemory(memoryId: String) {
        dbHelper.writableDatabase.delete("memories", "id = ?", arrayOf(memoryId))
    }

    private fun queryMemories(onlyEnabled: Boolean): List<MemoryItem> {
        val list = mutableListOf<MemoryItem>()
        val where = if (onlyEnabled) "WHERE enabled = 1" else ""
        val order = if (onlyEnabled) "ORDER BY created_at ASC, id ASC" else "ORDER BY updated_at DESC, created_at DESC"
        dbHelper.readableDatabase.rawQuery(
            """
            SELECT id, category, content, enabled, source_session_id, created_at, updated_at
            FROM memories
            $where
            $order
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    MemoryItem(
                        id = c.getString(0),
                        category = MemoryCategory.fromStored(c.getString(1)),
                        content = c.getString(2),
                        enabled = c.getInt(3) == 1,
                        sourceSessionId = if (!c.isNull(4)) c.getString(4) else null,
                        createdAt = c.getLong(5),
                        updatedAt = c.getLong(6)
                    )
                )
            }
        }
        return list
    }
}
