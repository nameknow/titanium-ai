package com.titaniumai.app

import com.titaniumai.app.ai.GitHubRepoInspector
import com.titaniumai.app.ai.WebSearcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubRepoInspectorTest {

    private val inspector = GitHubRepoInspector(tokenProvider = { "" })

    @Test
    fun detectsStandardAndGitSuffixedGitHubUrls() {
        assertEquals(
            "nameknow" to "titanium-ai",
            inspector.detectRepoRef("Şu depoyu incele: https://github.com/nameknow/titanium-ai")
        )
        assertEquals(
            "Kotlin" to "kotlinx.coroutines",
            inspector.detectRepoRef("Bak: https://www.github.com/Kotlin/kotlinx.coroutines.git).")
        )
        assertNull(inspector.detectRepoRef("Bu mesajda depo linki yok."))
    }

    @Test
    fun encodesGitHubFilePathsPreservingSlashesAndEscapingSpaces() {
        assertEquals(
            "app/src/main/java/My%20File.kt",
            GitHubRepoInspector.encodeGitHubPath("/app/src/main/java/My File.kt")
        )
        assertEquals(
            "docs/v3%2Bnotes/README.md",
            GitHubRepoInspector.encodeGitHubPath("docs/v3+notes/README.md")
        )
    }

    @Test
    fun resolvesDuckDuckGoRedirectUrlsForWebSearch() {
        val searcher = WebSearcher()
        val rawHref = "//duckduckgo.com/l/?uddg=https%3A%2F%2Fdeveloper.android.com%2Fcompose&rut=abc"
        assertEquals("https://developer.android.com/compose", searcher.resolveDuckDuckGoUrl(rawHref))
    }
}
