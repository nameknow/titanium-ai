# Titanium AI v3.0.0 — Antigravity Uygulama Promptu

Sen **Titanium AI** (`nameknow/titanium-ai`, Android / Kotlin / Jetpack Compose) projesini **v2.0.0 → v3.0.0** sürümüne yükselten kıdemli Android ve AI sistem mühendisisin.

Aşağıdaki kurallara, faz sırasına ve doğrulama kapılarına birebir uyarak repoyu uçtan uca güncelle, testlerini yaz ve her fazın sonunda derleme + test + lint doğrulamasını çalıştır.

## 1. Değişmez Mimari ve Tasarım Kuralları (`AGENTS.md`)

- **Tek Gradle modülü (`:app`)**: `libs.versions.toml`, Hilt, Dagger, KSP, Room veya Ktor **ekleme**. Manuel `AppContainer.kt` ve saf `SQLiteOpenHelper` (`ChatDatabase.kt`) yapısını koru.
- **AGP 9.5.3 yerleşik Kotlin**: `id("org.jetbrains.kotlin.android")` veya `composeOptions` ekleme. `compileSdk = 37`, `compileSdkMinor = 1` ve Compose BOM `2026.12.00` sürümünü koru.
- **Dosya boyutu disiplini**: Her `.kt` dosyası **<= 350 satır** olmalı. `MainActivity.kt` ince bir yönlendirici (router) olarak kalmalı.
- **Tek JSON kapısı**: `JsonSafe.kt` dışında hiçbir dosyada `.jsonObject`, `.jsonArray` veya `.jsonPrimitive` kullanma.
- **Gizli anahtar güvenliği**: Tüm API anahtarları, GitHub PAT ve MCP sunucu Bearer token'ları Android Keystore AES-256-GCM (`KeystoreVault.kt`) ile şifrelenmeli.
- **Tasarım dili**:
  - Sıcak kömür koyu tema (`#141413`) ve sıcak kağıt açık tema (`#FAF8F5`).
  - Asistan yanıtlarında çerçevesiz (borderless) Markdown akışı.
  - Kutusuz, satır içi açılır/kapanır `Düşünüyor... >` / `Araştırılıyor... >` / `Araç çalıştırılıyor... >` (`ThinkingInlineRow.kt`).
  - Bölünmüş sol çekmece (`SplitNavigationDrawer.kt`): üstte sayfalar (`Modeller`, `API`, `MCP & Skills`, `Ayarlar`, `Docs`), altta `Sohbetler`.
  - Birleşik `+` alt sayfası (`ComposerControlSheet.kt`): ekler, model seçimi, düşünme eforu, web araması, MCP & Skills.
  - Arayüzde **sıfır Unicode emoji** (sadece Compose vektör ikonları ve `BrandIcon.kt`).

## 2. Faz 1 — Dürüstlük, Sağlamlık ve Temel Güvenlik (P0)

### 2.1 Streaming Hatasında Kısmi Yanıtı Koru
- `data/Models.kt` içindeki mesaj modeline `isInterrupted: Boolean = false` ve `errorMessage: String? = null` alanlarını ekle (SQLite şemasında `ChatDatabase.kt` v3 migration ile sakla).
- `data/ChatController.kt` içinde streaming sırasında ağ/API hatası oluştuğunda o ana kadar biriken `content` ve `thinking` metnini **asla silme**; mesajı `isInterrupted = true` ve `errorMessage` ile işaretle.
- `components/ChatMessageViews.kt` içinde kesilmiş mesajın hemen altında kompakt, çerçevesiz bir uyarı satırı ve **Devam et** / **Yeniden dene** aksiyonları göster.

### 2.2 Güvenli Ek İşleme (`AttachmentProcessor.kt`) ve `supportsVision` Zorlaması
- `data/AttachmentProcessor.kt` oluştur (`<= 250` satır):
  - Görselleri `BitmapFactory.Options` ile belleği şişirmeden en fazla **1536px** uzun kenara ölçekle, **%85 JPEG** olarak sıkıştır.
  - Metin dosyalarında **5 MB** üst sınırı uygula; ikili (binary) dosyaları `UTF-8` diye düz metin dökme — desteklenmeyen formatı kullanıcıya net uyarıyla reddet.
  - Ek meta verilerini ve küçültülmüş veri yollarını `ChatDatabase.kt` içinde mesaja bağlı olarak kalıcılaştır; sonraki turlarda geçmiş mesajlarla birlikte API'ye ilet.
- `data/ChatController.kt` ve `components/ComposerControlSheet.kt` içinde seçili modelin `supportsVision` bayrağını **gerçekten oku**: görsel desteklemeyen model seçiliyse görsel ekleme/gönderme işlemini engelle ve kullanıcıya açıkça bildir.

### 2.3 Ollama Yerel Ağ + Yedekleme Güvenliği
- `app/src/main/res/xml/network_security_config.xml` ekle: global `cleartextTrafficPermitted="false"`, yalnızca yerel ağ (`localhost`, `127.0.0.1`, `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) için cleartext HTTP izni ver.
- `app/src/main/AndroidManifest.xml` içinde `android:networkSecurityConfig="@xml/network_security_config"` ve `android:allowBackup="false"` ayarla.
- `data/Models.kt` ve `screens/ApiScreen.kt` içinde Ollama varsayılan URL'sini `10.0.2.2` yerine boş bırak ve kullanıcıya örnek yerel IP placeholder'ı (`http://192.168.1.x:11434`) göster.

### 2.4 Bağlantı Testi, İlk Açılış Kurulumu ve Aktif Model Hapı
- `screens/ApiScreen.kt` içinde her sağlayıcı kartına **Bağlantıyı Test Et** butonu ekle; tek hafif istekle anahtar/endpoint doğrulaması yapıp gecikme (ms) ve durum göster.
- `components/OnboardingSheet.kt` oluştur (`<= 220` satır): hiç API anahtarı kayıtlı değilse ilk açılışta hızlı kurulum (OpenRouter, Gemini, Anthropic, OpenAI veya Ollama seçimi + anahtar girişi + anında test) akışı sun.
- `screens/ChatScreen.kt` üst çubuğuna aktif modelin marka ikonu + kısa adını gösteren tıklanabilir bir **model hapı** ekle; dokununca model seçiciyi açsın.

### 2.5 Repo Temizliği ve Dürüst Dokümantasyon
- Kök dizine MIT `LICENSE` dosyası ekle.
- Kopya/artık `docs/build-apk.yml` dosyasını (varsa) sil; tek CI kaynağı `.github/workflows/build-apk.yml` olsun.
- `README.md` ve `screens/DocsScreen.kt` içeriğini gerçekte çalışan özelliklerle birebir eşitle; abartılı veya uygulanmamış hiçbir iddia bırakma.

## 3. Faz 2 — Bağlam Yönetimi, Hata Sınıflandırma ve Protokol Ayrıştırma (P1)

### 3.1 Bağlam Penceresi Yönetimi (`ContextWindowManager.kt`)
- `ai/ContextWindowManager.kt` oluştur (`<= 220` satır):
  - Her modelin `contextLength` sınırına göre yaklaşık token bütçesi hesapla.
  - Bütçe **%80** eşiğini aştığında eski mesajları sistem promptu + son turlar korunacak şekilde kırp veya kompakt özetle.
  - SSE yanıtlarından gelen gerçek `usage` (`prompt_tokens`, `completion_tokens`) değerlerini ayrıştırıp mesaj meta verisinde ve isteğe bağlı ince alt satırda göster.

### 3.2 Tipli Hata Yönetimi (`AiError.kt`)
- `ai/AiError.kt` oluştur (`<= 180` satır): `AuthError (401/403)`, `RateLimit (429, retryAfterMs)`, `ContextOverflow (400/413)`, `ModelNotFound (404)`, `NetworkError`, `ServerError (5xx)`, `Cancelled`, `Unknown` sealed hierarchy.
- `429` ve geçici `5xx` hatalarında `Retry-After` başlığına saygı duyan en fazla **2 adımlı** üstel geri çekilme (exponential backoff) uygula.
- Kullanıcıya ham JSON veya stack trace yerine anlaşılır Türkçe hata + doğrudan aksiyon önerisi göster.

### 3.3 `AiClient.kt` Protokol Ayrıştırması
- Monolitik `ai/AiClient.kt` dosyasını ortak `ChatProtocol` arayüzü altında böl (her dosya `<= 350` satır):
  - `ai/ChatProtocol.kt` (ortak istek/akış/araç çağrısı olayları)
  - `ai/OpenAiProtocol.kt` (OpenRouter, OpenAI, DeepSeek, xAI, Groq, Mistral, Perplexity, Together, Fireworks, Ollama)
  - `ai/GeminiProtocol.kt` (`generativelanguage.googleapis.com/v1beta`)
  - `ai/AnthropicProtocol.kt` (`api.anthropic.com/v1`, `anthropic-version: 2023-06-01`)
  - `ai/AiClient.kt` ince orkestratör olarak kalsın.

### 3.4 SQLite Performans, FTS5 Arama ve Dışa Aktarma
- `data/ChatDatabase.kt` (v3 migration):
  - `messages(session_id, created_at)` bileşik indeksi ekle.
  - Mesaj içerikleri için `FTS5` sanal tablosu + trigger'lar kur; `SplitNavigationDrawer.kt` içindeki arama kutusu hem sohbet başlıklarında hem mesaj içeriklerinde hızlı arama yapsın.
  - Streaming sırasında her token'da DB yazma; yalnızca akış tamamlandığında, kesildiğinde veya iptal edildiğinde tek seferde yaz.
- Aktif sohbeti **Markdown (.md)** veya **JSON (.json)** olarak paylaşma/dışa aktarma (`Intent.ACTION_SEND`) ekle.

## 4. Faz 3 — Gerçek Araç Çağırma Çekirdeği ve Streamable HTTP MCP (Stratejik Çekirdek)

### 4.1 Tek `ToolContract` ve `AgentLoop`
- `ai/ToolContract.kt` oluştur (`<= 180` satır):
  - `AppTool` arayüzü (`name`, `description`, `parametersJsonSchema`, `suspend fun execute(args: JsonObject): ToolResult`).
  - `ToolCall` ve `ToolResult` veri modelleri.
- `ai/AgentLoop.kt` oluştur (`<= 280` satır):
  - Modelden `tool_calls` (OpenAI), `functionCall` (Gemini) veya `tool_use` (Anthropic) geldiğinde ilgili `AppTool`'u çalıştır, sonucu standart tool-result mesajı olarak modele geri ver ve döngüyü **`maxSteps = 6`** sınırıyla yönet.
  - Her araç adımını `ThinkingInlineRow.kt` üzerinden kutusuz, açılır/kapanır satır içi durum olarak (`Araştırılıyor... >`, `GitHub okunuyor... >`, `MCP: <sunucu>... >`) gerçek zamanlı göster.

### 4.2 Gerçek Streamable HTTP JSON-RPC 2.0 MCP İstemcisi (`McpJsonRpcClient.kt`)
- **Sahte MCP sistem prompt enjeksiyonunu tamamen kaldır.** Sistem promptuna artık "şu MCP sunucuları var" diye düz metin yazma.
- `ai/McpJsonRpcClient.kt` oluştur (`<= 320` satır):
  - Streamable HTTP (`POST` + `Accept: application/json, text/event-stream`, `Mcp-Session-Id` başlık yönetimi) üzerinden gerçek **JSON-RPC 2.0** akışını uygula:
    1. `initialize` (+ `notifications/initialized`)
    2. `tools/list` (keşfedilen araçları dinamik `AppTool` sarmalayıcılarına dönüştür)
    3. `tools/call` (zaman aşımı ve hata yakalama ile)
  - Her MCP sunucusu için isteğe bağlı **Bearer Token** alanını `KeystoreVault.kt` içinde şifreli sakla; `screens/McpSkillsScreen.kt` ve `screens/McpSkillsDialogs.kt` üzerinde bağlantı testi + keşfedilen araç sayısı rozetini göster.

### 4.3 Dahili Araçları `AppTool`'a Dönüştür
- `ai/GitHubRepoInspector.kt` → `github_repo_tree` ve `github_read_file` gerçek `AppTool` uygulamalarına dönüştür (model hangi dosyayı okumak istediğine kendi karar versin; anahtar `KeystoreVault`'taki şifreli GitHub PAT ile çalışsın).
- `ai/WebSearcher.kt` → `web_search` gerçek `AppTool` olarak bağla; döndürülen sonuçlarda başlık, özet ve tıklanabilir kaynak URL'si bulunsun.

## 5. Faz 4 — Markdown/UX Cilası, Testler ve CI Kalite Kapısı (P1/P2)

### 5.1 Markdown ve Mesaj Etkileşimi
- `components/MarkdownText.kt`:
  - `LinkAnnotation.Url` ile **tıklanabilir bağlantılar** ekle (tarayıcıda güvenli açılış).
  - Tablo sütunlarını ekran genişliğine göre duyarlı (responsive) ve yatay kaydırılabilir yap.
- `components/CodeHighlighter.kt` oluştur (`<= 180` satır): Kotlin, Python, JavaScript/TypeScript, JSON, Bash, SQL ve XML için hafif regex tabanlı sözdizimi renklendirmesi (harici ağır kütüphane eklemeden) + kopyala butonu.
- `components/ChatMessageViews.kt`:
  - Tüm etkileşimli butonlarda en az **`48.dp`** dokunma hedefi sağla.
  - Mesaj aksiyonları ekle: **Kopyala**, **Düzenle ve Yeniden Gönder** (kullanıcı mesajı), **Yeniden Üret** (asistan mesajı), **Paylaş**, **Sil**.

### 5.2 Birim Testleri (6 JUnit Test Paketi)
`app/src/test/java/com/titaniumai/app/` altında gerçek birim testleri yaz:
1. `JsonSafeTest.kt` — bozuk/eksik JSON, tip uyuşmazlıkları, iç içe nesne güvenliği.
2. `ContextWindowManagerTest.kt` — bütçe hesabı, %80 kırpma/özetleme, sistem promptu koruma.
3. `AiErrorTest.kt` — HTTP durum kodları, `Retry-After` ayrıştırma, Türkçe mesaj eşlemesi.
4. `McpJsonRpcClientTest.kt` — `initialize`, `tools/list`, `tools/call` JSON-RPC istek/yanıt ve hata senaryoları (mock HTTP).
5. `AgentLoopTest.kt` — çok adımlı araç çağırma, `maxSteps = 6` sınırı, bilinmeyen araç hatası yönetimi.
6. `AttachmentProcessorTest.kt` — 5 MB sınır kontrolü, binary dosya reddi, vision kontrolü.

### 5.3 Sürüm Yükseltme ve CI Kapısı
- `app/build.gradle.kts`: `versionCode = 3`, `versionName = "3.0.0"`.
- `.github/workflows/build-apk.yml`: APK derlemesinden önce `./gradlew testDebugUnitTest lintDebug` adımlarını zorunlu kapı olarak ekle.

## 6. Zorunlu Doğrulama Kapıları (Teslim Öncesi)

İşini bitirmeden önce aşağıdaki tüm kontrolleri çalıştır ve çıktıları raporla:
1. `./gradlew testDebugUnitTest` → %100 yeşil.
2. `./gradlew lintDebug` → kritik/hata sıfır.
3. `./gradlew assembleDebug` → hatasız APK üretimi.
4. Statik denetim betiği ile doğrula:
   - `> 350` satır `.kt` dosyası sayısı: **0**
   - `JsonSafe.kt` dışında `.jsonObject` / `.jsonArray` / `.jsonPrimitive` kullanımı: **0**
   - UI dosyalarında Unicode emoji sayısı: **0**
   - `AndroidManifest.xml` içinde `allowBackup="false"` ve `networkSecurityConfig` mevcut.
   - `LICENSE` dosyası mevcut ve `docs/build-apk.yml` kaldırılmış.

Her fazı temiz, atomik commit'lerle ilerlet ve sonunda değişen dosyaların kısa özetini + test/derleme sonuçlarını raporla.
