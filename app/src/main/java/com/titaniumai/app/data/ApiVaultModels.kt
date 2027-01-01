package com.titaniumai.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class ApiKeyEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val apiKey: String,
    val enabled: Boolean = true
)

@Serializable
data class ModelApiBinding(
    val modelUniqueKey: String,
    val customBaseUrl: String = "",
    val customApiKey: String = "",
    val customFormat: ApiFormat? = null,
    val label: String = ""
)

data class ResolvedEndpoint(
    val apiKey: String,
    val baseUrl: String,
    val format: ApiFormat,
    val poolKeyId: String? = null,
    val label: String = "",
    val isModelOverride: Boolean = false
)
