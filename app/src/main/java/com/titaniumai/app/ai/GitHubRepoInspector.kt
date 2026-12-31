package com.titaniumai.app.ai

import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.str
import com.titaniumai.app.data.KeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class RepoInspectionResult(
    val repoFullName: String,
    val contextBlock: String,
    val traceSummary: String,
    val filesReadCount: Int
)

class GitHubRepoInspector(private val vault: KeystoreVault) {

    fun detectRepoRef(prompt: String): Pair<String, String>? {
        val urlMatch = GITHUB_URL_REGEX.find(prompt) ?: return null
        val owner = urlMatch.groupValues[1].trim()
        val repo = urlMatch.groupValues[2].trim().removeSuffix(".git")
        if (owner.isBlank() || repo.isBlank()) return null
        return owner to repo
    }

    suspend fun inspect(owner: String, repo: String): RepoInspectionResult = withContext(Dispatchers.IO) {
        val token = vault.getGitHubToken()
        val fullName = "$owner/$repo"
        val traceLines = mutableListOf<String>()
        val context = StringBuilder()

        val metaRaw = fetchApi("https://api.github.com/repos/$owner/$repo", token, raw = false)
        if (metaRaw == null) {
            return@withContext RepoInspectionResult(
                repoFullName = fullName,
                contextBlock = "GitHub deposu ($fullName) okunamadı. Depo özel (private) ise API ekranından GitHub Token ekleyin.",
                traceSummary = "GitHub: $fullName erişilemedi (private veya geçersiz adres).",
                filesReadCount = 0
            )
        }

        val meta = JsonSafe.parse(metaRaw).asObj()
        val defaultBranch = meta.str("default_branch") ?: "main"
        val description = meta.str("description").orEmpty()
        val language = meta.str("language").orEmpty()
        val visibility = meta.str("visibility") ?: if (meta?.get("private")?.toString() == "true") "private" else "public"

        context.append("=== GITHUB DEPO ANALİZ BAĞLAMI: $fullName ===\n")
        context.append("Dil: $language | Dal: $defaultBranch | Görünürlük: $visibility\n")
        if (description.isNotBlank()) context.append("Açıklama: $description\n")
        traceLines.add("Meta veri okundu: $fullName ($defaultBranch, $language)")

        val treeRaw = fetchApi(
            "https://api.github.com/repos/$owner/$repo/git/trees/$defaultBranch?recursive=1",
            token,
            raw = false
        )
        val paths = mutableListOf<String>()
        if (treeRaw != null) {
            val treeArr = JsonSafe.parse(treeRaw).asObj().arr("tree")
            treeArr?.forEach { el ->
                val item = el.asObj() ?: return@forEach
                if (item.str("type") == "blob") {
                    item.str("path")?.let { paths.add(it) }
                }
            }
            context.append("\nDosya Ağacı (${paths.size} dosya, ilk 80 gösteriliyor):\n")
            paths.take(80).forEach { context.append("- $it\n") }
            traceLines.add("Dosya ağacı tarandı: ${paths.size} dosya")
        }

        var filesRead = 0

        val readme = fetchApi("https://api.github.com/repos/$owner/$repo/readme", token, raw = true)
        if (!readme.isNullOrBlank()) {
            context.append("\n--- README.md ---\n")
            context.append(readme.take(4500))
            context.append("\n")
            filesRead++
            traceLines.add("Okundu: README.md")
        }

        val keyFiles = pickKeyFiles(paths).take(4)
        keyFiles.forEach { path ->
            val encodedPath = path.split("/").joinToString("/") {
                java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
            }
            val content = fetchApi("https://api.github.com/repos/$owner/$repo/contents/$encodedPath", token, raw = true)
            if (!content.isNullOrBlank()) {
                context.append("\n--- $path ---\n")
                context.append(content.take(3500))
                context.append("\n")
                filesRead++
                traceLines.add("Okundu: $path")
            }
        }

        RepoInspectionResult(
            repoFullName = fullName,
            contextBlock = context.toString(),
            traceSummary = traceLines.joinToString("\n"),
            filesReadCount = filesRead
        )
    }

    private fun pickKeyFiles(paths: List<String>): List<String> {
        val priorityNames = listOf(
            "AGENTS.md", "package.json", "pyproject.toml", "Cargo.toml",
            "build.gradle.kts", "app/build.gradle.kts", "settings.gradle.kts",
            "MainActivity.kt", "AppContainer.kt", "main.py", "app.py", "index.ts", "src/main.rs"
        )
        val picked = mutableListOf<String>()
        for (target in priorityNames) {
            val match = paths.firstOrNull {
                it.equals(target, ignoreCase = true) || it.endsWith("/$target", ignoreCase = true)
            }
            if (match != null && match !in picked) picked.add(match)
        }
        if (picked.size < 4) {
            paths.filter { path ->
                CODE_EXTENSIONS.any { ext -> path.endsWith(ext, ignoreCase = true) } &&
                    !path.contains("/test/", ignoreCase = true) &&
                    path !in picked
            }.take(4 - picked.size).forEach { picked.add(it) }
        }
        return picked
    }

    private fun fetchApi(url: String, token: String, raw: Boolean): String? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", if (raw) "application/vnd.github.raw+json" else "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "TitaniumAI-Android/2.0")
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
        private val GITHUB_URL_REGEX = Regex(
            pattern = """https?://(?:www\.)?github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)""",
            option = RegexOption.IGNORE_CASE
        )
        private val CODE_EXTENSIONS = listOf(".kt", ".ts", ".tsx", ".py", ".rs", ".go", ".java")
    }
}
