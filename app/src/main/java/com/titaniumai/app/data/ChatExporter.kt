package com.titaniumai.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.titaniumai.app.BuildConfig
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ChatExporter {

    fun toMarkdown(sessions: List<Pair<ChatSession, List<ChatMessage>>>): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        return buildString {
            appendLine("# Titanium AI — Sohbet Dışa Aktarımı")
            appendLine()
            sessions.forEach { (session, messages) ->
                appendLine("## ${session.title}")
                appendLine("_Güncellenme: ${fmt.format(Date(session.updatedAt))}_")
                appendLine()
                messages.forEach { msg ->
                    val speaker = if (msg.role == MessageRole.USER) "Kullanıcı" else "Asistan (${msg.modelName.ifBlank { "Titanium AI" }})"
                    appendLine("### $speaker")
                    if (msg.attachmentNames.isNotEmpty()) {
                        appendLine("_Ekler: ${msg.attachmentNames.joinToString(", ")}_")
                        appendLine()
                    }
                    if (msg.thinking.isNotBlank()) {
                        appendLine("<details><summary>Düşünme süreci</summary>")
                        appendLine()
                        appendLine(msg.thinking.trim())
                        appendLine("</details>")
                        appendLine()
                    }
                    appendLine(msg.content)
                    if (msg.inputTokens > 0 || msg.outputTokens > 0) {
                        appendLine()
                        appendLine("_Token: ${msg.inputTokens} giriş / ${msg.outputTokens} çıkış_")
                    }
                    appendLine()
                }
                appendLine("---")
                appendLine()
            }
        }.trim()
    }

    fun toJson(sessions: List<Pair<ChatSession, List<ChatMessage>>>): String {
        val root = buildJsonObject {
            put("app", "Titanium AI")
            put("version", BuildConfig.VERSION_NAME)
            put("exportedAt", System.currentTimeMillis())
            put("sessions", buildJsonArray {
                sessions.forEach { (session, messages) ->
                    add(buildJsonObject {
                        put("id", session.id)
                        put("title", session.title)
                        put("updatedAt", session.updatedAt)
                        put("isPinned", session.isPinned)
                        put("messages", buildJsonArray {
                            messages.forEach { msg ->
                                add(buildJsonObject {
                                    put("id", msg.id)
                                    put("role", msg.role.name.lowercase())
                                    put("content", msg.content)
                                    if (msg.thinking.isNotBlank()) put("thinking", msg.thinking)
                                    if (msg.searchTrace.isNotBlank()) put("searchTrace", msg.searchTrace)
                                    if (msg.modelName.isNotBlank()) put("modelName", msg.modelName)
                                    put("createdAt", msg.createdAt)
                                    put("isError", msg.isError)
                                    put("isInterrupted", msg.isInterrupted)
                                    if (msg.isTruncated) put("isTruncated", true)
                                    if (msg.errorMessage.isNotBlank()) put("errorMessage", msg.errorMessage)
                                    if (msg.inputTokens > 0) put("inputTokens", msg.inputTokens)
                                    if (msg.outputTokens > 0) put("outputTokens", msg.outputTokens)
                                    if (msg.attachmentNames.isNotEmpty()) {
                                        put("attachments", buildJsonArray {
                                            msg.attachmentNames.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                                        })
                                    }
                                })
                            }
                        })
                    })
                }
            })
        }
        return root.toString()
    }

    fun shareText(context: Context, title: String, content: String, mimeType: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, content)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun writeToUri(context: Context, uri: Uri, content: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(content.toByteArray(Charsets.UTF_8))
        } != null
    }.getOrDefault(false)
}
