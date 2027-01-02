# Titanium AI — v5.0.2 Mimari ve Tasarım Planı

## 1. Ürün Felsefesi
Titanium AI, tekil model odağıyla sadeleştirilmiş, Claude tarzı sıcak editorial Material 3 arayüzlü, yüksek güvenilirlikli bir Android BYOK AI istemcisidir. v5.0.x ile karmaşık çoklu-konsey katmanı kaldırılmış; yerine sıfır maliyetli çoklu API anahtar havuzları, modele özel API yönlendirmesi, sohbetten aracılı görsel üretimi ve İlk İlkeler & Tersine Çevirme tabanlı Keşif modu getirilmiştir.

## 2. Çekirdek Katmanlar

### 2.1 Güvenlik & Anahtar Havuzu (`data/KeystoreVault.kt`, `data/KeyRotationPool.kt`)
- **Android Keystore (AES-256-GCM):** Sağlayıcı anahtar havuzları (`api_pool_*`), modele özel API bağlamaları (`model_api_bindings_encrypted`), GitHub/Tavily/Brave/MCP sırları cihazda şifrelenir.
- **Otomatik Kota Devri:** `KeyRotationPool` aktif anahtarlar arasında round-robin rotasyon uygular; `429`, `402`, `401/403`, `502` ve `503` hatalarında monotonik cooldown (`maxOf`) ile sıradaki anahtara geçer.
- **Modele Özel API (`ModelApiBinding`):** Özel anahtar varsa tekil override uygular; yalnızca `customBaseUrl` tanımlıysa sağlayıcı anahtar havuzu rotasyonunu korur.

### 2.2 Çok-Kategorili Modeller & Görsel Motoru (`ai/ImageGenProtocol.kt`, `ai/tools/ImageGenTool.kt`)
- `ModelCategory` (`CHAT`, `IMAGE_GEN`, `AUDIO`) SQLite v8 `custom_models.category` sütununda kalıcıdır.
- Doğrudan bir `IMAGE_GEN` modeli seçildiğinde `ChatTurnExecutor` kullanıcı istemini doğrudan `ImageGenProtocol.generateWithPool` ile görsele dönüştürür (12 MB üst sınır + URL-safe/MIME Base64).
- Sohbet (`CHAT`) modeli seçiliyken varsayılan görsel modelinin geçerli bir API anahtarı varsa `generate_image` aracı otomatik sunulur; üretilen görseller `components/GeneratedImageCard.kt` ile IO iş parçacığında örneklenerek (`inSampleSize`) çizilir, API 26–28 runtime izni / API 29+ `MediaStore` ile kaydedilir ve `FileProvider` ile paylaşılır.

### 2.3 Prompt Caching & Keşif Motoru (`ai/prompt/`)
- `StaticPromptBuilder` yalnızca gün bazlı tarih içerir; oturum içi Prompt Caching önbelleğini bozmaz.
- `DynamicTurnContextBuilder`, `ThinkingStyle.INVENTION` ("Keşif") seçiliyken 4 eksenli İlk İlkeler & Tersine Çevirme şablonunu yalnızca son kullanıcı mesajına ekler.

### 2.4 Araştırma, Atıf ve Güvenlik Kilitleri
- `MarkdownParser` birleşik `[1, 2, 3]` ve aralık `[1-3]`/`[1–3]` atıflarını ayrı tıklanabilir rozetlere ayırır; `splitTableRow` backtick içi `|` ve `\|` kaçışlarını korur.
- `EvidencePacker` (Unicode-güvenli kelime sınırı) ve `SearchFirstRunner` gerçek kanıt bulunamadığında veya arama hata verdiğinde `NO_EVIDENCE_CONTEXT` uyarısı verir.
- `WebPageReader` fail-closed DNS, IPv4-mapped IPv6 (`::ffff:`) SSRF koruması, 512 KB yanıt sınırı ve en fazla 3 manuel yönlendirme doğrulaması uygular.
- `AgentBudgetConfig`: `maxSteps = 8`, `maxTotalToolCalls = 16`, `maxCallsPerServer = 10`, `maxTotalOutputChars = 32_000`.

### 2.5 Claude Warm Editorial UI & Test Katmanı (`ui/TitaniumTheme.kt`, `app/src/test`, `app/src/androidTest`)
- Sıcak krem açık tema (`#FAF9F5`) ve sıcak kömür koyu tema (`#1B1A18`), WCAG AA uyumlu terracotta vurgu (`#A84826` / `#DE7E5B`), serif başlıklar.
- `TitaniumEditorialTabs` (`Modifier.drawBehind`, sıfır `IntrinsicSize`, `scrollable = true`, 48dp dokunma alanı) 4 ana yüzeyde standarttır: `McpSkillsScreen`, `ModelsScreen`, `ModelPickerInsideSheet`, `ApiScreen`.
- **Test Katmanı:** JUnit + Coroutines + Robolectric Compose UI testleri (`ComposeUiSmokeTest`) her CI koşusunda çalışır; cihaz/emülatör doğrulaması için `app/src/androidTest/.../TitaniumAppInstrumentedTest.kt` (`KeystoreVault` + `MainActivity`) bulunur.
