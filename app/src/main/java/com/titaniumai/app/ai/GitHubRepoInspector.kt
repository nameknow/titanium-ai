package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.KeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class GitHubRepoInspector(private val tokenProvider: () -> String) {

    constructor(vault: KeystoreVault) : this({ vault.getGitHubToken() })

    fun detectRepoRef(prompt: String): Pair<String, String>? {
        val urlMatch = GITHUB_URL_REGEX.find(prompt) ?: return null
        val owner = urlMatch.groupValues[1].trim()
        val repo = urlMatch.groupValues[2].trim().removeSuffix(".git").trimEnd('/', '.', ',', ')', ']')
        if (owner.isBlank() || repo.isBlank()) return null
        return owner to repo
    }

    fun createTools(maxTotalChars: Int = TOTAL_CHAR_BUDGET): List<AppTool> {
        val remainingBudget = java.util.concurrent.atomic.AtomicInteger(maxTotalChars)
        val treeTool = object : AppTool {
            override val isReadOnly: Boolean = true
            override val traceType: TraceStepType = TraceStepType.GITHUB
            override val definition = ToolDefinition(
                name = "github_repo_tree",
                description = "Bir GitHub deposunun meta bilgilerini ve tam dosya ağacını getirir. Hangi dosyaları okuyacağınıza karar vermek için önce bunu çağırın.",
                inputSchemaJson = """{"type":"object","properties":{"owner":{"type":"string","description":"GitHub kullanıcı veya organizasyon adı"},"repo":{"type":"string","description":"Depo adı"}},"required":["owner","repo"]}"""
            )

            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                val owner = args.str("owner")?.trim().orEmpty()
                val repo = args.str("repo")?.trim().orEmpty()
                if (owner.isBlank() || repo.isBlank()) {
                    return ToolExecutionResult(
                        content = "Hata: 'owner' ve 'repo' parametreleri zorunludur.",
                        summary = "Eksik depo bilgisi",
                        isError = true,
                        traceType = TraceStepType.GITHUB
                    )
                }
                return fetchRepoTree(owner, repo)
            }
        }

        val readFileTool = object : AppTool {
            override val isReadOnly: Boolean = true
            override val traceType: TraceStepType = TraceStepType.GITHUB
            override val definition = ToolDefinition(
                name = "github_read_file",
                description = "Bir GitHub deposundaki belirli bir dosyanın ham içeriğini okur (ör. README.md, app/build.gradle.kts, ChatController.kt).",
                inputSchemaJson = """{"type":"object","properties":{"owner":{"type":"string","description":"GitHub kullanıcı veya organizasyon adı"},"repo":{"type":"string","description":"Depo adı"},"path":{"type":"string","description":"Depo içi dosya yolu"}},"required":["owner","repo","path"]}"""
            )

            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                val owner = args.str("owner")?.trim().orEmpty()
                val repo = args.str("repo")?.trim().orEmpty()
                val path = args.str("path")?.trim()?.trimStart('/').orEmpty()
                if (owner.isBlank() || repo.isBlank() || path.isBlank()) {
                    return ToolExecutionResult(
                        content = "Hata: 'owner', 'repo' ve 'path' parametreleri zorunludur.",
                        summary = "Eksik dosya yolu",
                        isError = true,
                        traceType = TraceStepType.GITHUB
                    )
                }
                val budgetNow = remainingBudget.get()
                if (budgetNow <= 0) {
                    return ToolExecutionResult(
                        content = "Okuma bütçesi ($maxTotalChars karakter) doldu. Mevcut okunan dosyalarla analizi tamamlayın.",
                        summary = "GitHub okuma bütçesi doldu",
                        isError = true,
                        traceType = TraceStepType.GITHUB
                    )
                }
                val result = fetchRepoFile(owner, repo, path, budgetNow)
                if (!result.isError) {
                    val used = result.content.length
                    remainingBudget.updateAndGet { cur -> (cur - used).coerceAtLeast(0) }
                }
                return result
            }
        }

        return listOf(treeTool, readFileTool)
    }

    private suspend fun fetchRepoTree(owner: String, repo: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val fullName = "$owner/$repo"
        val repoUrl = "https://github.com/$fullName"
        val metaRaw = fetchApi("https://api.github.com/repos/$owner/$repo", token, raw = false)
            ?: return@withContext ToolExecutionResult(
                content = "GitHub deposu ($fullName) okunamadı. Depo özel (private) ise API ekranından GitHub PAT ekleyin.",
                summary = "$fullName erişilemedi",
                isError = true,
                traceType = TraceStepType.GITHUB
            )

        val meta = JsonSafe.parse(metaRaw).asObj()
        val defaultBranch = meta.str("default_branch") ?: "main"
        val description = meta.str("description").orEmpty()
        val language = meta.str("language").orEmpty()
        val visibility = meta.str("visibility") ?: if (meta.bool("private") == true) "private" else "public"

        val treeRaw = fetchApi(
            "https://api.github.com/repos/$owner/$repo/git/trees/$defaultBranch?recursive=1",
            token,
            raw = false
        )
        val paths = mutableListOf<String>()
        if (treeRaw != null) {
            JsonSafe.parse(treeRaw).asObj().arr("tree")?.forEach { el ->
                val item = el.asObj() ?: return@forEach
                if (item.str("type") == "blob") {
                    item.str("path")?.let { paths.add(it) }
                }
            }
        }

        val content = buildString {
            appendLine("Depo: $fullName ($repoUrl)")
            appendLine("Dil: ${language.ifBlank { "Belirtilmemiş" }} | Dal: $defaultBranch | Görünürlük: $visibility")
            if (description.isNotBlank()) appendLine("Açıklama: $description")
            appendLine("\nDosya Ağacı (${paths.size} dosya):")
            paths.take(MAX_TREE_PATHS).forEach { appendLine("- $it") }
            if (paths.size > MAX_TREE_PATHS) {
                appendLine("... (+${paths.size - MAX_TREE_PATHS} dosya daha)")
            }
        }.trim()

        ToolExecutionResult(
            content = content,
            summary = "$fullName · dosya ağacı (${paths.size} dosya)",
            sources = listOf("[$fullName]($repoUrl)"),
            traceSources = listOf(TraceSource.fromUrl(fullName, repoUrl)),
            traceType = TraceStepType.GITHUB
        )
    }

    private suspend fun fetchRepoFile(
        owner: String,
        repo: String,
        path: String,
        budgetChars: Int
    ): ToolExecutionResult = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val encodedPath = encodeGitHubPath(path)
        val fileUrl = "https://github.com/$owner/$repo/blob/HEAD/$encodedPath"
        val raw = fetchApi("https://api.github.com/repos/$owner/$repo/contents/$encodedPath", token, raw = true)
            ?: return@withContext ToolExecutionResult(
                content = "Dosya okunamadı: $owner/$repo/$path (bulunamadı veya erişim izni yok).",
                summary = "$path okunamadı",
                isError = true,
                traceType = TraceStepType.GITHUB
            )

        val clipped = if (raw.length > budgetChars) {
            raw.take(budgetChars) + "\n\n... [40.000 karakter bütçesi nedeniyle kısaltıldı]"
        } else {
            raw
        }
        ToolExecutionResult(
            content = "=== $owner/$repo/$path ===\n$clipped",
            summary = "$path okundu",
            sources = listOf("[$path]($fileUrl)"),
            traceSources = listOf(TraceSource.fromUrl(path.substringAfterLast('/'), fileUrl)),
            traceType = TraceStepType.GITHUB
        )
    }

    private fun fetchApi(url: String, token: String, raw: Boolean): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", if (raw) "application/vnd.github.raw+json" else "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "TitaniumAI-Android/3.4")
            if (token.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
        }
        try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    companion object {
        const val TOTAL_CHAR_BUDGET = 40_000
        private const val MAX_TREE_PATHS = 300

        private val GITHUB_URL_REGEX = Regex(
            pattern = """https?://(?:www\.)?github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)""",
            option = RegexOption.IGNORE_CASE
        )

        fun encodeGitHubPath(path: String): String =
            path.trimStart('/').split("/").joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }
    }
}
