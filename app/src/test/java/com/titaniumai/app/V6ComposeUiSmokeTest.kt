package com.titaniumai.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.titaniumai.app.ai.ContextBreakdown
import com.titaniumai.app.components.ApiKeyLoadState
import com.titaniumai.app.components.ChatEmptyState
import com.titaniumai.app.components.ContextInspectorContent
import com.titaniumai.app.components.ProjectPickerInsideSheet
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ThemeMode
import com.titaniumai.app.ui.TitaniumTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V6ComposeUiSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun chatEmptyStateShowsFourAnalyticalCodeFreeStarterCards() {
        var selectedPrompt = ""
        composeRule.setContent {
            TitaniumTheme(themeMode = ThemeMode.DARK) {
                ChatEmptyState(
                    apiKeyState = ApiKeyLoadState.Ready,
                    onNavigateToApi = {},
                    onSelectPrompt = { selectedPrompt = it }
                )
            }
        }

        composeRule.onNodeWithText("Eleştirel İnceleme").assertIsDisplayed()
        composeRule.onNodeWithText("Mimari Tasarım").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("İş Parçalama").assertIsDisplayed()
        composeRule.onNodeWithText("Derin Araştırma").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasText("Kod inceleme")).fetchSemanticsNodes().size)
        assertTrue(selectedPrompt.contains("mimari tasarım", ignoreCase = true))
    }

    @Test
    fun contextInspectorSheetRendersAllFiveLayersAndTriggersCompaction() {
        var compacted = false
        val breakdown = ContextBreakdown(
            systemTokens = 220,
            projectTokens = 480,
            memoryTokens = 120,
            summaryTokens = 300,
            messagesTokens = 7500,
            contextWindow = 10_000,
            hasCompactedSummary = true
        )
        composeRule.setContent {
            TitaniumTheme(themeMode = ThemeMode.LIGHT) {
                ContextInspectorContent(
                    breakdown = breakdown,
                    canCompact = true,
                    isCompacting = false,
                    onDismiss = {},
                    onCompact = { compacted = true }
                )
            }
        }

        composeRule.onNodeWithText("Bağlam Müfettişi").assertIsDisplayed()
        composeRule.onNodeWithText("Sistem").assertIsDisplayed()
        composeRule.onNodeWithText("Proje").assertIsDisplayed()
        composeRule.onNodeWithText("Hafıza").assertIsDisplayed()
        composeRule.onNodeWithText("Özet").assertIsDisplayed()
        composeRule.onNodeWithText("Mesajlar").assertIsDisplayed()
        composeRule.onNodeWithText("Bağlamı Sıkıştır").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(compacted)
    }

    @Test
    fun projectPickerInsideSheetSelectsProject() {
        var selectedId: String? = null
        val projects = listOf(
            ProjectItem(id = "p1", name = "Mimari Stüdyo", description = "v6 planı")
        )
        composeRule.setContent {
            TitaniumTheme(themeMode = ThemeMode.DARK) {
                ProjectPickerInsideSheet(
                    projects = projects,
                    activeProjectId = null,
                    onBack = {},
                    onSelect = { selectedId = it }
                )
            }
        }

        composeRule.onNodeWithText("Mimari Stüdyo").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("p1", selectedId)
    }
}
