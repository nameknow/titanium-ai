package com.titaniumai.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsStore(context: Context) : SettingsRepository {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val defaults = AppSettings()
        val themeName = prefs.getString(KEY_THEME, defaults.themeMode.name)
        val effortName = prefs.getString(KEY_EFFORT, defaults.reasoningEffort.name)
        val searchProvName = prefs.getString(KEY_WEB_SEARCH_PROVIDER, defaults.webSearchProvider.name)
        val imgLimitName = prefs.getString(KEY_HISTORY_IMAGE_LIMIT, defaults.historyImageLimit.name)
        return AppSettings(
            themeMode = ThemeMode.entries.firstOrNull { it.name == themeName } ?: defaults.themeMode,
            serifHeadingsInLight = prefs.getBoolean(KEY_SERIF_LIGHT, defaults.serifHeadingsInLight),
            activeModelId = prefs.getString(KEY_ACTIVE_MODEL, defaults.activeModelId) ?: defaults.activeModelId,
            reasoningEffort = ReasoningEffort.entries.firstOrNull { it.name == effortName } ?: defaults.reasoningEffort,
            webSearchEnabled = prefs.getBoolean(KEY_WEB_SEARCH, defaults.webSearchEnabled),
            webSearchProvider = WebSearchProvider.entries.firstOrNull { it.name == searchProvName } ?: defaults.webSearchProvider,
            historyImageLimit = HistoryImageLimit.entries.firstOrNull { it.name == imgLimitName } ?: defaults.historyImageLimit,
            mcpSkillsEnabled = prefs.getBoolean(KEY_MCP_SKILLS, defaults.mcpSkillsEnabled),
            onboardingDismissed = prefs.getBoolean(KEY_ONBOARDING_DISMISSED, defaults.onboardingDismissed),
            systemPrompt = prefs.getString(KEY_SYSTEM_PROMPT, defaults.systemPrompt) ?: defaults.systemPrompt
        )
    }

    override fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString(KEY_THEME, next.themeMode.name)
            .putBoolean(KEY_SERIF_LIGHT, next.serifHeadingsInLight)
            .putString(KEY_ACTIVE_MODEL, next.activeModelId)
            .putString(KEY_EFFORT, next.reasoningEffort.name)
            .putBoolean(KEY_WEB_SEARCH, next.webSearchEnabled)
            .putString(KEY_WEB_SEARCH_PROVIDER, next.webSearchProvider.name)
            .putString(KEY_HISTORY_IMAGE_LIMIT, next.historyImageLimit.name)
            .putBoolean(KEY_MCP_SKILLS, next.mcpSkillsEnabled)
            .putBoolean(KEY_ONBOARDING_DISMISSED, next.onboardingDismissed)
            .putString(KEY_SYSTEM_PROMPT, next.systemPrompt)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "titanium_settings"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_SERIF_LIGHT = "serif_light"
        private const val KEY_ACTIVE_MODEL = "active_model"
        private const val KEY_EFFORT = "reasoning_effort"
        private const val KEY_WEB_SEARCH = "web_search"
        private const val KEY_WEB_SEARCH_PROVIDER = "web_search_provider"
        private const val KEY_HISTORY_IMAGE_LIMIT = "history_image_limit"
        private const val KEY_MCP_SKILLS = "mcp_skills"
        private const val KEY_ONBOARDING_DISMISSED = "onboarding_dismissed"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
    }
}
