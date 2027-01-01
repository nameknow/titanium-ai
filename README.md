# Titanium AI v5.0.0

Android için Claude tarzı sıcak editorial tasarımlı, BYOK (kendi anahtarını getir), çoklu API havuzlu, görsel üretim destekli ve MCP uyumlu yapay zeka istemcisi.

## v5.0.0 Yenilikleri

- **Claude Warm Editorial Material 3 Yeniden Tasarımı:** Sıcak krem/kömür palet (`#FAF9F5` / `#1B1A18`), terracotta vurgu (`#C96442` / `#DE7E5B`), serif başlıklar ve yeni alt-çizgili editorial sekme bileşeni (`TitaniumEditorialTabs`).
- **Çoklu API Havuzu & Otomatik Kota Devri (`KeyRotationPool`):** Tek sağlayıcıya birden fazla API anahtarı ekleyin; `429`, `402`, `401/403` veya `503` hatalarında otomatik olarak sıradaki aktif anahtara geçilir.
- **Modele Özel API (`ModelApiBinding`):** Herhangi bir model için sağlayıcı havuzundan bağımsız özel API anahtarı, proxy Base URL ve protokol biçimi tanımlayın.
- **Çok-Kategorili Modeller & Görsel Üretimi (`ImageGenProtocol` + `generate_image`):**
  - Hugging Face Inference Providers (`FLUX.1-schnell`, `SDXL`), Cloudflare Workers AI, Google Gemini Imagen 3 ve OpenAI Images (`gpt-image-1` / `DALL-E 3`).
  - Sohbet modelleri `generate_image` aracıyla Modeller ekranında yıldızladığınız varsayılan görsel modeline aracılık eder; üretilen görseller sohbet içinde `GeneratedImageCard` ile tam ekran açılır, galeriye kaydedilir veya paylaşılır.
- **Keşif Motoru (`ThinkingStyle.INVENTION`):** Sohbet kontrol panelinde Dengeli / Keşif (İlk İlkeler) seçici — yalnızca dinamik tur bağlamına eklenerek Prompt Caching önbelleğini sıcak tutar.
- **v4.0 Canlı & Denetim Hata Kilitleri:** Çoklu atıf `[1, 2, 3]` desteği, kod içi `|` koruyan tablo ayrıştırıcısı, GitHub/MCP aktifken akıllı Hızlı Arama atlaması, `WebPageReader` SSRF IP ve yönlendirme koruması, 8 adım / 32.000 karakter ajan bütçesi ve CI `IntrinsicSize = 0` statik kapısı.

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
