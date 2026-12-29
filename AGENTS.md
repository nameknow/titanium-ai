# Titanium AI — AGENTS.md

## Architecture Rules
- Single Gradle module (`:app`) only. No `libs.versions.toml`, Hilt, Dagger, KSP, Room, or Ktor.
- AGP 9.5.3 built-in Kotlin: never add `id("org.jetbrains.kotlin.android")` or `composeOptions`.
- Keep `compileSdk = 37` and `compileSdkMinor = 1` with Compose BOM `2026.12.00`.
- Keep every `.kt` file `<= 350` lines and `MainActivity.kt` as a thin router.

## UI & Safety Rules
- 100% Jetpack Compose, zero Unicode emojis in UI (vector icons only).
- Warm charcoal dark (`#141413`) and warm paper light (`#FAF8F5`) themes, borderless assistant Markdown flow.
- Boxless inline collapsible `Düşünüyor... >` / `Araştırılıyor... >` (`ThinkingInlineRow.kt`).
- Split left drawer: top half pages (`Modeller`, `API`, `MCP & Skills`, `Ayarlar`), bottom half chats (`Sohbetler`).
- Unified `+` bottom sheet (`ComposerControlSheet.kt`) for attachments, model, reasoning effort, web search, and MCP & Skills.
- Never call `.jsonObject`, `.jsonArray`, or `.jsonPrimitive` outside `JsonSafe.kt`.
- Encrypt API keys with Android Keystore AES-256-GCM (`KeystoreVault.kt`).
