# Titanium AI v5.0.2

Android için Claude tarzı sıcak editorial tasarımlı, BYOK (kendi anahtarını getir), çoklu API havuzlu, görsel üretim destekli ve MCP uyumlu yapay zeka istemcisi.

## v5.0.2 Yenilikleri

- **Claude Warm Editorial Material 3 & WCAG AA Kontrast:** Sıcak krem/kömür palet (`#FAF9F5` / `#1B1A18`), AA uyumlu terracotta vurgu (`#A84826` / `#DE7E5B`), serif başlıklar, kaydırılabilir editorial sekmeler (`TitaniumEditorialTabs`) ve alt adım `BackHandler` desteği.
- **Çoklu API Havuzu & Otomatik Kota Devri (`KeyRotationPool`):** Tek sağlayıcıya birden fazla API anahtarı ekleyin; `429`, `402`, `401/403`, `502` veya `503` hatalarında monotonik cooldown korumasıyla sıradaki aktif anahtara geçilir.
- **Modele Özel API (`ModelApiBinding`):** Herhangi bir model için sağlayıcı havuzundan bağımsız özel API anahtarı, proxy Base URL ve protokol biçimi tanımlayın (`customBaseUrl`-only bağlamalarda havuz devri korunur).
- **Çok-Kategorili Modeller & Görsel Üretimi (`ImageGenProtocol` + `generate_image`):**
  - Hugging Face Inference Providers (`FLUX.1-schnell`, `SDXL`), Cloudflare Workers AI, Google Gemini Imagen 3 ve OpenAI Images (`gpt-image-1` / `DALL-E 3`).
  - 12 MB bellek korumalı akış okuyucu, URL-safe/MIME Base64 çözümü, sohbet içi `GeneratedImageCard` (API 26–28 runtime depolama izni + API 29+ MediaStore + `FileProvider` paylaşım).
- **Keşif Motoru (`ThinkingStyle.INVENTION`):** İlk İlkeler & Tersine Çevirme 4 eksenli dinamik tur bağlamı — Prompt Caching önbelleğini sıcak tutar.
- **Güvenlik, Arama, Markdown & Test Katmanı:** Fail-closed DNS + `::ffff:` IPv6 SSRF engeli + 512 KB `WebPageReader` limiti, `[1, 2-3]` çoklu/aralık atıf ve kod içi `|` tablo ayrıştırıcısı, `McpSchemaTrimmer` derinlik budaması, Robolectric Compose UI testleri (`ComposeUiSmokeTest`) ve `androidTest` enstrümantasyon süiti.

## Mimari & CI Kalite Kapıları

- Tek Gradle modülü (`:app`), AGP 9.5.3 built-in Kotlin, `compileSdk = 37`, Compose BOM `2026.12.00`.
- Her `.kt` dosyası `<= 350` satır.
- `JsonSafe.kt` dışında `.jsonObject` / `.jsonArray` / `.jsonPrimitive` yasak.
- UI katmanında sıfır Unicode emoji ve sıfır `IntrinsicSize.Min` / `IntrinsicSize.Max`.
- Gemini / Discovery / ImageGen isteklerinde `?key=` yasak (yalnızca `x-goog-api-key` başlığı).
- Android Keystore (`AES-256-GCM`) şifreleme + API/ayar sayfalarında `FLAG_SECURE` koruması.

## Derleme ve Test

```bash
gradle testDebugUnitTest --no-daemon
gradle lintDebug --no-daemon
gradle assembleDebug --no-daemon
```
