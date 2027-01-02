package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.ai.agent.AgentBudgetConfig
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.data.KeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class GitHubRepoInspector private constructor(
    private val tokenProvider: () -> String,
    private val httpFetcher: ((url: String, token: String, raw: Boolean) -> String?)?
) {

    constructor(tokenProvider: () -> String) : this(tokenProvider, null)

    constructor(vault: KeystoreVault) : this({ vault.getGitHubToken() }, null)

    fun detectRepoRef(prompt: String): Pair<String, String>? {
        val urlMatch = GITHUB_URL_REGEX.find(prompt) ?: return null
        val owner = urlMatch.groupValues[1].trim()
        val repo = urlMatch.groupValues[2].trim().removeSuffix(".git").trimEnd('/', '.', ',', ')', ']')
        if (owner.isBlank() || repo.isBlank()) return null
        return owner to repo
    }

    fun createTools(budgetConfig: AgentBudgetConfig = AgentBudgetConfig()): List<AppTool> {
        val singleCap = budgetConfig.maxSingleOutputChars.coerceAtLeast(256)
        val totalCap = budgetConfig.maxTotalOutputChars.coerceAtLeast(singleCap)
        val remainingBudget = java.util.concurrent.atomic.AtomicInteger(totalCap)

        val treeTool = object : AppTool {
            override val isReadOnly: Boolean = true
            override val canReadPrivateData: Boolean = true
            override val traceType: TraceStepType = TraceStepType.GITHUB
            override val definition = ToolDefinition(
                name = "github_repo_tree",
                description = "GitHub deposunun meta bilgisini ve dosya ağacını getirir.",
                inputSchemaJson = """{"type":"object","properties":{"owner":{"type":"string"},"repo":{"type":"string"}},"required":["owner","repo"]}"""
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
                return fetchRepoTree(owner, repo, singleCap)
            }
        }

        val readFileTool = object : AppTool {
            override val isReadOnly: Boolean = true
            override val canReadPrivateData: Boolean = true
            override val traceType: TraceStepType = TraceStepType.GITHUB
            override val definition = ToolDefinition(
                name = "github_read_file",
                description = "GitHub dosyasını satır numaralı okur; büyük dosyalarda start_line/end_line kullanın.",
                inputSchemaJson = """{"type":"object","properties":{"owner":{"type":"string"},"repo":{"type":"string"},"path":{"type":"string"},"start_line":{"type":"integer"},"end_line":{"type":"integer"}},"required":["owner","repo","path"]}"""
            )

            override suspend fun execute(args: JsonObject): ToolExecutionResult {
                val owner = args.str("owner")?.trim().orEmpty()
                val repo = args.str("repo")?.trim().orEmpty()
                val path = args.str("path")?.trim()?.trimStart('/').orEmpty()
                val startLine = args.int("start_line")
                val endLine = args.int("end_line")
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
                        content = "Okuma bütçesi ($totalCap karakter) doldu. Mevcut verilerle analizi tamamlayın.",
                        summary = "GitHub okuma bütçesi doldu",
                        isError = true,
                        traceType = TraceStepType.GITHUB
                    )
                }
                val result = fetchRepoFile(owner, repo, path, startLine, endLine, singleCap, budgetNow)
                if (!result.isError) {
                    val used = result.content.length
                    remainingBudget.updateAndGet { cur -> (cur - used).coerceAtLeast(0) }
                }
                return result
            }
        }

        return listOf(treeTool, readFileTool)
    }

    private suspend fun fetchRepoTree(owner: String, repo: String, singleCap: Int): ToolExecutionResult =
        withContext(Dispatchers.IO) {
            val token = tokenProvider()
            val fullName = "$owner/$repo"
            val repoUrl = "https://github.com/$fullName"
            val metaRaw = requestApi("https://api.github.com/repos/$owner/$repo", token, raw = false)
                ?: return@withContext ToolExecutionResult(
                    content = "GitHub deposu ($fullName) okunamadı. Depo özel ise API ekranından GitHub PAT ekleyin.",
                    summary = "$fullName erişilemedi",
                    isError = true,
                    traceType = TraceStepType.GITHUB
                )

            val meta = JsonSafe.parse(metaRaw).asObj()
            val defaultBranch = meta.str("default_branch") ?: "main"
            val description = meta.str("description").orEmpty()
            val language = meta.str("language").orEmpty()
            val visibility = meta.str("visibility") ?: if (meta.bool("private") == true) "private" else "public"

            val treeRaw = requestApi(
                "https://api.github.com/repos/$owner/$repo/git/trees/$defaultBranch?recursive=1",
                token,
                raw = false
            )
            val paths = mutableListOf<String>()
            if (treeRaw != null) {
                JsonSafe.parse(treeRaw).asObj().arr("tree")?.forEach { el ->
                    val item = el.asObj() ?: return@forEach
                    if (item.str("type") == "blob") item.str("path")?.let { paths.add(it) }
                }
            }

            val rawContent = buildString {
                appendLine("Depo: $fullName ($repoUrl)")
                appendLine("Dil: ${language.ifBlank { "-" }} | Dal: $defaultBranch | $visibility")
                if (description.isNotBlank()) appendLine("Açıklama: $description")
                appendLine("Dosya Ağacı (${paths.size} dosya):")
                paths.take(MAX_TREE_PATHS).forEach { appendLine("- $it") }
                if (paths.size > MAX_TREE_PATHS) appendLine("... (+${paths.size - MAX_TREE_PATHS} dosya daha)")
            }.trim()

            val clipped = if (rawContent.length > singleCap) {
                val marker = "\n... [çıktı $singleCap karakter sınırında kırpıldı]"
                rawContent.take((singleCap - marker.length).coerceAtLeast(0)) + marker
            } else rawContent

            ToolExecutionResult(
                content = clipped,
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
        startLine: Int?,
        endLine: Int?,
        singleCap: Int,
        remainingBudget: Int
    ): ToolExecutionResult = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val encodedPath = encodeGitHubPath(path)
        val fileUrl = "https://github.com/$owner/$repo/blob/HEAD/$encodedPath"
        val raw = requestApi("https://api.github.com/repos/$owner/$repo/contents/$encodedPath", token, raw = true)
            ?: return@withContext ToolExecutionResult(
                content = "Dosya okunamadı: $owner/$repo/$path (bulunamadı veya erişim izni yok).",
                summary = "$path okunamadı",
                isError = true,
                traceType = TraceStepType.GITHUB
            )

        val lines = raw.replace("\r\n", "\n").split("\n")
        val totalLines = lines.size
        val fromLine = (startLine ?: 1).coerceIn(1, totalLines.coerceAtLeast(1))
        val toLine = (endLine ?: totalLines).coerceIn(fromLine, totalLines.coerceAtLeast(fromLine))
        val maxChars = minOf(singleCap, remainingBudget).coerceAtLeast(0)
        val header = "=== $owner/$repo/$path ($fromLine-$toLine / $totalLines satır) ===\n"
        val numbered = buildString {
            for (lineNum in fromLine..toLine) {
                append(lineNum).append(": ").append(lines[lineNum - 1])
                if (lineNum < toLine) append('\n')
            }
        }
        val availableBody = (maxChars - header.length).coerceAtLeast(0)
        val body = if (numbered.length > availableBody) {
            val marker = "\n... [toplam $totalLines satır; bütçe ($maxChars) için kırpıldı, start_line/end_line kullanın]"
            numbered.take((availableBody - marker.length).coerceAtLeast(0)) + marker
        } else numbered

        val rangeNote = if (startLine != null || endLine != null) " ($fromLine-$toLine/$totalLines)" else ""
        ToolExecutionResult(
            content = header + body,
            summary = "$path okundu$rangeNote",
            sources = listOf("[$path]($fileUrl)"),
            traceSources = listOf(TraceSource.fromUrl(path.substringAfterLast('/'), fileUrl)),
            traceType = TraceStepType.GITHUB
        )
    }

    private fun requestApi(url: String, token: String, raw: Boolean): String? =
        httpFetcher?.invoke(url, token, raw) ?: fetchApi(url, token, raw)

    private fun fetchApi(url: String, token: String, raw: Boolean): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", if (raw) "application/vnd.github.raw+json" else "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "TitaniumAI-Android/3.5")
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    companion object {
        const val SINGLE_FILE_CHAR_BUDGET = AgentBudgetConfig.DEFAULT_MAX_SINGLE_OUTPUT_CHARS
        const val TOTAL_CHAR_BUDGET = AgentBudgetConfig.DEFAULT_MAX_TOTAL_OUTPUT_CHARS
        private const val MAX_TREE_PATHS = 250

        private val GITHUB_URL_REGEX = Regex(
            pattern = """https?://(?:www\.)?github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)""",
            option = RegexOption.IGNORE_CASE
        )

        internal fun withFetcher(
            tokenProvider: () -> String = { "" },
            httpFetcher: (url: String, token: String, raw: Boolean) -> String?
        ): GitHubRepoInspector = GitHubRepoInspector(tokenProvider, httpFetcher)

        fun encodeGitHubPath(path: String): String =
            path.trimStart('/').split("/").joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }
    }
}
