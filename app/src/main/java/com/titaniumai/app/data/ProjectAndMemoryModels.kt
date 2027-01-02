package com.titaniumai.app.data

import java.util.UUID

data class ProjectItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val instruction: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ProjectNote(
    val id: String = UUID.randomUUID().toString(),
    val projectId: String,
    val title: String,
    val content: String,
    val enabled: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class MemoryCategory(val label: String) {
    WORK_STYLE("Çalışma Tarzı"),
    PROJECTS("Projeler"),
    PRINCIPLES("İlkeler");

    companion object {
        fun fromStored(raw: String): MemoryCategory =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: WORK_STYLE
    }
}

data class MemoryItem(
    val id: String = UUID.randomUUID().toString(),
    val category: MemoryCategory = MemoryCategory.WORK_STYLE,
    val content: String,
    val enabled: Boolean = true,
    val sourceSessionId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
