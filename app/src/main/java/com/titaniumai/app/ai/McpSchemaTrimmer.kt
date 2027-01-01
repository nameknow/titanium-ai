package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.asArr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.asPrim
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Compacts remote MCP tool descriptions and JSON schemas so verbose servers
 * cannot exhaust prompt token budgets.
 */
internal object McpSchemaTrimmer {
    const val MAX_DESCRIPTION_CHARS = 160
    private const val MAX_PROP_DESC_CHARS = 120
    private const val MAX_DEPTH = 5
    private val STRIPPED_KEYS = setOf("\$schema", "examples", "title", "additionalProperties", "default")

    fun trimDescription(raw: String, fallback: String): String {
        val clean = raw.replace(Regex("\\s+"), " ").trim().ifBlank { fallback }
        return if (clean.length <= MAX_DESCRIPTION_CHARS) clean
        else clean.take(MAX_DESCRIPTION_CHARS - 3).trimEnd() + "..."
    }

    fun trimSchema(schema: JsonObject?): String {
        if (schema == null) return """{"type":"object","properties":{}}"""
        return pruneElement(schema, 0).toString()
    }

    private fun pruneElement(el: JsonElement, depth: Int): JsonElement {
        if (depth >= MAX_DEPTH) {
            return when {
                el.asObj() != null -> buildJsonObject { put("type", "object") }
                el.asArr() != null -> JsonArray(emptyList())
                else -> el
            }
        }
        el.asObj()?.let { obj ->
            val out = linkedMapOf<String, JsonElement>()
            for ((k, v) in obj) {
                if (k in STRIPPED_KEYS) continue
                if (k == "description") {
                    val text = v.asPrim()?.contentOrNull?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        val clipped = if (text.length <= MAX_PROP_DESC_CHARS) text
                        else text.take(MAX_PROP_DESC_CHARS - 3).trimEnd() + "..."
                        out[k] = JsonPrimitive(clipped)
                    }
                    continue
                }
                out[k] = pruneElement(v, depth + 1)
            }
            return JsonObject(out)
        }
        el.asArr()?.let { arr ->
            return JsonArray(arr.take(24).map { pruneElement(it, depth + 1) })
        }
        return el
    }
}
