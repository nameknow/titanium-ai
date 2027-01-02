package com.titaniumai.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.titaniumai.app.components.ApiKeyLoadState
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.SplitNavigationDrawer
import com.titaniumai.app.components.TitaniumSnackbarHost
import com.titaniumai.app.components.rememberTitaniumFeedback
import com.titaniumai.app.data.AppScreen
import com.titaniumai.app.screens.ApiScreen
import com.titaniumai.app.screens.ChatScreen
import com.titaniumai.app.screens.DocsScreen
import com.titaniumai.app.screens.McpSkillsScreen
import com.titaniumai.app.screens.MemoryScreen
import com.titaniumai.app.screens.ModelsScreen
import com.titaniumai.app.screens.OnboardingSheet
import com.titaniumai.app.screens.ProjectDetailScreen
import com.titaniumai.app.screens.ProjectsScreen
import com.titaniumai.app.screens.SettingsScreen
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.TitaniumTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AppScreenSaver = Saver<AppScreen, String>(
    save = { it.name },
    restore = { saved -> runCatching { AppScreen.valueOf(saved) }.getOrDefault(AppScreen.CHAT) }
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as TitaniumApplication).container
        setContent {
            TitaniumApp(container)
        }
    }
}

@Composable
private fun TitaniumApp(container: AppContainer) {
    val context = LocalContext.current
    val settings by container.settingsStore.settings.collectAsState()
    val sessions by container.chatController.sessions.collectAsState()
    val activeSessionId by container.chatController.activeSessionId.collectAsState()
    val generatingSessionIds by container.chatController.generatingSessionIds.collectAsState()

    var currentScreen by rememberSaveable(stateSaver = AppScreenSaver) {
        mutableStateOf(AppScreen.CHAT)
    }
    var selectedProjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var apiKeyState by remember { mutableStateOf(ApiKeyLoadState.Loading) }
    var onboardingEvaluated by rememberSaveable { mutableStateOf(false) }
    var showOnboarding by rememberSaveable { mutableStateOf(false) }
    var notificationPrompted by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(generatingSessionIds) {
        if (generatingSessionIds.isNotEmpty() && !notificationPrompted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPrompted = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(currentScreen, settings.onboardingDismissed) {
        val hasKey = withContext(Dispatchers.IO) { container.vault.hasAnyApiKey() }
        apiKeyState = if (hasKey) ApiKeyLoadState.Ready else ApiKeyLoadState.Missing
        if (!onboardingEvaluated) {
            onboardingEvaluated = true
            if (!hasKey && !settings.onboardingDismissed) showOnboarding = true
        }
    }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val feedback = rememberTitaniumFeedback(snackbarHostState)

    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }

    BackHandler(enabled = drawerState.isOpen) { closeDrawer() }
    BackHandler(enabled = !drawerState.isOpen && currentScreen == AppScreen.PROJECTS && selectedProjectId != null) {
        selectedProjectId = null
    }
    BackHandler(enabled = !drawerState.isOpen && currentScreen != AppScreen.CHAT && !(currentScreen == AppScreen.PROJECTS && selectedProjectId != null)) {
        currentScreen = AppScreen.CHAT
    }

    TitaniumTheme(
        themeMode = settings.themeMode,
        serifHeadingsInLight = settings.serifHeadingsInLight
    ) {
        val palette = LocalTitaniumPalette.current
        CompositionLocalProvider(LocalTitaniumFeedback provides feedback) {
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
                        onTogglePinSession = { sessionId ->
                            container.chatController.togglePinSession(sessionId)
                        },
                        onRenameSession = { sessionId, newTitle ->
                            container.chatController.renameSession(sessionId, newTitle)
                        },
                        onStageDeleteSession = { sessionId ->
                            container.chatController.stageDeleteSession(sessionId)
                        },
                        onUndoDeleteSession = { sessionId ->
                            container.chatController.undoDeleteSession(sessionId)
                        },
                        onCommitDeleteSession = { sessionId ->
                            container.chatController.commitPendingDelete(sessionId)
                        }
                    )
                }
            ) {
                Scaffold(
                    containerColor = palette.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        TitaniumSnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .navigationBarsPadding()
                                .imePadding()
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentScreen) {
                            AppScreen.CHAT -> ChatScreen(
                                controller = container.chatController,
                                settingsStore = container.settingsStore,
                                apiKeyState = apiKeyState,
                                onOpenDrawer = openDrawer,
                                onNavigateToApi = { currentScreen = AppScreen.API }
                            )
                            AppScreen.PROJECTS -> {
                                val detailId = selectedProjectId
                                if (detailId != null) {
                                    ProjectDetailScreen(
                                        projectId = detailId,
                                        controller = container.chatController,
                                        onBack = { selectedProjectId = null },
                                        onStartChatInProject = { pid ->
                                            container.chatController.startNewChat(projectId = pid)
                                            currentScreen = AppScreen.CHAT
                                        },
                                        onOpenSession = { sid ->
                                            container.chatController.selectSession(sid)
                                            currentScreen = AppScreen.CHAT
                                        }
                                    )
                                } else {
                                    ProjectsScreen(
                                        controller = container.chatController,
                                        onOpenDrawer = openDrawer,
                                        onOpenProject = { pid -> selectedProjectId = pid }
                                    )
                                }
                            }
                            AppScreen.MEMORY -> MemoryScreen(
                                controller = container.chatController,
                                onOpenDrawer = openDrawer
                            )
                            AppScreen.MODELS -> ModelsScreen(
                                controller = container.chatController,
                                settingsStore = container.settingsStore,
                                onOpenDrawer = openDrawer
                            )
                            AppScreen.API -> ApiScreen(
                                vault = container.vault,
                                controller = container.chatController,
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
                                onOpenDrawer = openDrawer,
                                onReplayOnboarding = {
                                    container.settingsStore.update { it.copy(onboardingDismissed = false) }
                                    showOnboarding = true
                                }
                            )
                        }
                    }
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
}
