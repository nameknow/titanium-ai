package com.titaniumai.app.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

object JsonSafe {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    fun parse(raw: String): JsonElement? = runCatching {
        json.parseToJsonElement(raw)
    }.getOrNull()

    fun JsonElement?.asObj(): JsonObject? = when (this) {
        is JsonObject -> this
        else -> null
    }

    fun JsonElement?.asArr(): JsonArray? = when (this) {
        is JsonArray -> this
        else -> null
    }

    fun JsonElement?.asPrim(): JsonPrimitive? = when (this) {
        is JsonPrimitive -> if (this is JsonNull) null else this
        else -> null
    }

    fun JsonObject?.obj(key: String): JsonObject? = this?.get(key).asObj()

    fun JsonObject?.arr(key: String): JsonArray? = this?.get(key).asArr()

    fun JsonObject?.str(key: String): String? = this?.get(key).asPrim()?.contentOrNull

    fun JsonObject?.int(key: String): Int? = this?.get(key).asPrim()?.intOrNull

    fun JsonObject?.bool(key: String): Boolean? = this?.get(key).asPrim()?.booleanOrNull
}
