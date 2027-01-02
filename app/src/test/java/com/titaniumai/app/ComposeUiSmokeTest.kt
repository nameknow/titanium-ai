package com.titaniumai.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.titaniumai.app.ai.capabilities.ReasoningCapabilities
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.ai.trace.TraceSource
import com.titaniumai.app.ai.trace.TraceStep
import com.titaniumai.app.ai.trace.TraceStepStatus
import com.titaniumai.app.ai.trace.TraceStepType
import com.titaniumai.app.components.ChatComposerBar
import com.titaniumai.app.components.EditorialTabItem
import com.titaniumai.app.components.EffortPickerInsideSheet
import com.titaniumai.app.components.GeneratedImageCard
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.MarkdownText
import com.titaniumai.app.components.ThinkingInlineRow
import com.titaniumai.app.components.TitaniumEditorialTabs
import com.titaniumai.app.components.TitaniumFeedback
import com.titaniumai.app.data.ProcessPhase
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.StoredAttachment
import com.titaniumai.app.data.ThemeMode
import com.titaniumai.app.ui.TitaniumTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposeUiSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val noOpFeedback = object : TitaniumFeedback {
        override fun showInfo(message: String, haptic: Boolean) = Unit
        override fun showError(message: String, haptic: Boolean) = Unit
        override fun showUndo(
            message: String,
            actionLabel: String,
            durationMs: Long,
            onUndo: () -> Unit,
            onTimeoutOrDismiss: () -> Unit
        ) = Unit
    }

    private fun setTitaniumContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            TitaniumTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalTitaniumFeedback provides noOpFeedback) {
                    content()
                }
            }
        }
    }

    @Test
    fun thinkingInlineRowExpandsTwelveSourcesAndShowsOverflowChipWithoutCrash() {
        val sources = (1..12).map { idx ->
            TraceSource.fromUrl("Kaynak $idx", "https://example$idx.com/article", citationIndex = idx)
        }
        val step = TraceStep(
            id = "s1",
            type = TraceStepType.WEB_SEARCH,
            title = "Hızlı web araması",
            summary = "12 kaynak bulundu",
            status = TraceStepStatus.COMPLETED,
            sources = sources
        )
        setTitaniumContent {
            ThinkingInlineRow(
                activePhase = ProcessPhase.IDLE,
                thinking = "",
                searchTrace = "",
                thinkingSeconds = 0,
                searchSourceCount = 12,
                traceSteps = listOf(step)
            )
        }

        composeRule.onNodeWithText("12 kaynak araştırıldı").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("12 kaynak bulundu").assertIsDisplayed()
        composeRule.onNodeWithText("+8").assertIsDisplayed()
    }

    @Test
    fun titaniumEditorialTabsScrollsSelectsAndExposesTabSemantics() {
        var selectedTab by mutableStateOf("pools")
        val items = listOf(
            EditorialTabItem("pools", "Sağlayıcı Havuzları", 6),
            EditorialTabItem("bindings", "Modele Özel API", 2)
        )
        setTitaniumContent {
            TitaniumEditorialTabs(
                items = items,
                selected = selectedTab,
                onSelect = { selectedTab = it },
                scrollable = true
            )
        }

        val tabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        composeRule.onNode(tabRole and hasText("Sağlayıcı Havuzları (6)")).assertIsSelected()
        composeRule.onNode(tabRole and hasText("Modele Özel API (2)")).performClick()
        composeRule.waitForIdle()

        assertEquals("bindings", selectedTab)
        composeRule.onNode(tabRole and hasText("Modele Özel API (2)")).assertIsSelected()
    }

    @Test
    fun markdownTextRendersMultiRangeCitationsAndPipeTableWithoutCrash() {
        val citations = (1..3).map { idx ->
            TraceSource.fromUrl("Kaynak $idx", "https://example.com/$idx", citationIndex = idx)
        }
        val md = """
            Veriler [1, 2-3] doğrulandı.

            | Özellik | İfade |
            | --- | --- |
            | Union | `Int | String` |
        """.trimIndent()

        setTitaniumContent {
            MarkdownText(markdown = md, citations = citations)
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Veriler", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Int | String", substring = true).assertIsDisplayed()
    }

    @Test
    fun generatedImageCardHandlesMissingFileGracefully() {
        val missingAttachment = StoredAttachment(
            name = "missing_preview.png",
            mimeType = "image/png",
            filePath = "/nonexistent/titanium/missing_preview.png"
        )
        setTitaniumContent {
            GeneratedImageCard(attachment = missingAttachment)
        }

        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodes(hasText("Görsel dosyası cihazda bulunamadı", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("missing_preview.png", substring = true).assertIsDisplayed()
    }

    @Test
    fun effortPickerInsideSheetShowsRecommendedBadgeAndSelectsMedium() {
        var chosen: ReasoningEffort? = null
        setTitaniumContent {
            EffortPickerInsideSheet(
                capabilities = ReasoningCapabilities(mode = ReasoningMode.OPTIONAL),
                selectedEffort = ReasoningEffort.OFF,
                onBack = {},
                onSelect = { chosen = it }
            )
        }

        composeRule.onNodeWithText("Çaba").assertIsDisplayed()
        composeRule.onNodeWithText("Önerilen").assertIsDisplayed()
        composeRule.onNodeWithText("Orta").performClick()
        composeRule.waitForIdle()
        assertEquals(ReasoningEffort.MEDIUM, chosen)
    }

    @Test
    fun chatComposerBarRendersLiveWebAndEffortPillsAndFiresCallbacks() {
        var webDisabled = false
        var effortOpened = false
        setTitaniumContent {
            ChatComposerBar(
                inputText = "",
                onInputChange = {},
                canSend = false,
                isGenerating = false,
                onOpenControls = {},
                onSendOrStop = {},
                webSearchActive = true,
                activeEffortLabel = "Orta",
                onDisableWebSearch = { webDisabled = true },
                onOpenEffortPicker = { effortOpened = true }
            )
        }

        composeRule.onNodeWithText("Web araması").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Çaba: Orta").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(true, webDisabled)
        assertEquals(true, effortOpened)
    }
}
