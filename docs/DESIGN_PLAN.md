# Titanium AI — v5.0.0 Mimari ve Tasarım Planı

## 1. Ürün Felsefesi
Titanium AI, tekil model odağıyla sadeleştirilmiş, Claude tarzı sıcak editorial Material 3 arayüzlü, yüksek güvenilirlikli bir Android BYOK AI istemcisidir. v5.0.0 ile karmaşık çoklu-konsey katmanı kaldırılmış; yerine sıfır maliyetli çoklu API anahtar havuzları, modele özel API yönlendirmesi, sohbetten aracılı görsel üretimi ve İlk İlkeler tabanlı Keşif modu getirilmiştir.

## 2. Çekirdek Katmanlar

### 2.1 Güvenlik & Anahtar Havuzu (`data/KeystoreVault.kt`, `data/KeyRotationPool.kt`)
- **Android Keystore (AES-256-GCM):** Sağlayıcı anahtar havuzları (`api_pool_*`), modele özel API bağlamaları (`model_api_bindings_encrypted`), GitHub/Tavily/Brave/MCP sırları cihazda şifrelenir.
- **Otomatik Kota Devri:** `KeyRotationPool` aktif anahtarlar arasında round-robin rotasyon uygular; `429`, `402`, `401/403` ve `503` hatalarında ilgili anahtarı süreli dinlenmeye alır ve bir sonraki anahtarı anında dener.
- **Modele Özel API (`ModelApiBinding`):** Tanımlıysa sağlayıcı havuzunu tamamen geçersiz kılar; özel Base URL, anahtar ve protokol biçimi (`ApiFormat`) uygular.

### 2.2 Çok-Kategorili Modeller & Görsel Motoru (`ai/ImageGenProtocol.kt`, `ai/tools/ImageGenTool.kt`)
- `ModelCategory` (`CHAT`, `IMAGE_GEN`, `AUDIO`) SQLite v8 `custom_models.category` sütununda kalıcıdır.
- Doğrudan bir `IMAGE_GEN` modeli seçildiğinde `ChatTurnExecutor` kullanıcı istemini doğrudan `ImageGenProtocol.generateWithPool` ile görsele dönüştürür.
- Sohbet (`CHAT`) modeli seçiliyken varsayılan görsel modelinin geçerli bir API anahtarı varsa `generate_image` aracı otomatik sunulur; model görsel istemini optimize edip görseli sohbete `StoredAttachment` olarak ekler.
- Üretilen görseller `components/GeneratedImageCard.kt` ile IO iş parçacığında örneklenerek (`inSampleSize`) çizilir; `MediaStore` ile kaydedilir ve `FileProvider` ile paylaşılır.

### 2.3 Prompt Caching & Keşif Motoru (`ai/prompt/`)
- `StaticPromptBuilder` yalnızca gün bazlı tarih içerir; oturum içi Prompt Caching önbelleğini bozmaz.
- `DynamicTurnContextBuilder`, `ThinkingStyle.INVENTION` ("Keşif") seçiliyken ~75 tokenlık 4 adımlı İlk İlkeler disiplinini yalnızca son kullanıcı mesajına ekler.

### 2.4 Araştırma, Atıf ve Güvenlik Kilitleri
- `MarkdownParser` birleşik `[1, 2, 3]` atıflarını ayrı tıklanabilir rozetlere ayırır; `splitTableRow` backtick içi `|` ve `\|` kaçışlarını korur.
- `EvidencePacker` ve `SearchFirstRunner` gerçek kanıt bulunamadığında `NO_EVIDENCE_CONTEXT` uyarısı verir; GitHub reposu veya aktif MCP varken gereksiz Hızlı Arama atlanır.
- `WebPageReader` özel/yerel IP aralıklarını (SSRF) ve en fazla 3 manuel yönlendirmeyi her adımda doğrular.
- `AgentBudgetConfig`: `maxSteps = 8`, `maxTotalToolCalls = 16`, `maxCallsPerServer = 10`, `maxTotalOutputChars = 32_000`.

### 2.5 Claude Warm Editorial UI (`ui/TitaniumTheme.kt`, `components/TitaniumEditorialTabs.kt`)
- Sıcak krem açık tema (`#FAF9F5`) ve sıcak kömür koyu tema (`#1B1A18`), terracotta vurgu (`#C96442` / `#DE7E5B`), serif başlıklar.
- `TitaniumEditorialTabs` (`Modifier.drawBehind`, sıfır `IntrinsicSize`, 48dp dokunma alanı) 4 ana yüzeyde standarttır: `McpSkillsScreen`, `ModelsScreen`, `ModelPickerInsideSheet`, `ApiScreen`.
