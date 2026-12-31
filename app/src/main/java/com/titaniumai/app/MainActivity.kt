package com.titaniumai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.titaniumai.app.components.SplitNavigationDrawer
import com.titaniumai.app.data.AppScreen
import com.titaniumai.app.screens.ApiScreen
import com.titaniumai.app.screens.ChatScreen
import com.titaniumai.app.screens.DocsScreen
import com.titaniumai.app.screens.McpSkillsScreen
import com.titaniumai.app.screens.ModelsScreen
import com.titaniumai.app.screens.OnboardingSheet
import com.titaniumai.app.screens.SettingsScreen
import com.titaniumai.app.ui.TitaniumTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container by lazy { AppContainer(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TitaniumApp(container)
        }
    }
}

@Composable
private fun TitaniumApp(container: AppContainer) {
    val settings by container.settingsStore.settings.collectAsState()
    val sessions by container.chatController.sessions.collectAsState()
    val activeSessionId by container.chatController.activeSessionId.collectAsState()

    var currentScreen by remember { mutableStateOf(AppScreen.CHAT) }
    var showOnboarding by remember {
        mutableStateOf(!container.vault.hasAnyApiKey() && !settings.onboardingDismissed)
    }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }

    TitaniumTheme(
        themeMode = settings.themeMode,
        serifHeadingsInLight = settings.serifHeadingsInLight
    ) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                SplitNavigationDrawer(
                    isDrawerOpen = drawerState.isOpen,
                    currentScreen = currentScreen,
                    activeSessionId = activeSessionId,
                    sessions = sessions,
                    onSearchContent = { q -> container.chatController.searchMatchingSessionIds(q) },
                    onSelectScreen = { target ->
                        currentScreen = target
                        closeDrawer()
                    },
                    onSelectSession = { sessionId ->
                        container.chatController.selectSession(sessionId)
                        currentScreen = AppScreen.CHAT
                        closeDrawer()
                    },
                    onNewChat = {
                        container.chatController.startNewChat()
                        currentScreen = AppScreen.CHAT
                        closeDrawer()
                    },
                    onDeleteSession = { sessionId ->
                        container.chatController.deleteSession(sessionId)
                    }
                )
            }
        ) {
            when (currentScreen) {
                AppScreen.CHAT -> ChatScreen(
                    controller = container.chatController,
                    settingsStore = container.settingsStore,
                    onOpenDrawer = openDrawer
                )
                AppScreen.MODELS -> ModelsScreen(
                    controller = container.chatController,
                    settingsStore = container.settingsStore,
                    onOpenDrawer = openDrawer
                )
                AppScreen.API -> ApiScreen(
                    vault = container.vault,
                    onOpenDrawer = openDrawer
                )
                AppScreen.MCP_SKILLS -> McpSkillsScreen(
                    controller = container.chatController,
                    onOpenDrawer = openDrawer
                )
                AppScreen.DOCS -> DocsScreen(
                    onOpenDrawer = openDrawer
                )
                AppScreen.SETTINGS -> SettingsScreen(
                    controller = container.chatController,
                    settingsStore = container.settingsStore,
                    onOpenDrawer = openDrawer
                )
            }
        }

        if (showOnboarding) {
            OnboardingSheet(
                vault = container.vault,
                settingsStore = container.settingsStore,
                onDismiss = { showOnboarding = false }
            )
        }
    }
}
