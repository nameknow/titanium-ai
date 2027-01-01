# Titanium AI

Sade, hızlı ve çoklu-model destekli Android AI uygulaması (**Kotlin + Jetpack Compose**).

## v3.4.0 Özellikleri

- **Sağlayıcı Bazlı Gerçek Efor / Reasoning ve `<think>` Ayrıştırma:** 3 katmanlı `ReasoningContract` (`NONE`, `OPTIONAL`, `MANDATORY`, `ADAPTIVE`), OpenRouter `reasoning` nesnesi keşfi ve Ollama `/api/show` desteği, sağlayıcıya özel `ReasoningRequestMapper` (OpenRouter, Anthropic adaptive/legacy, Gemini 2.5/3/4, OpenAI, DeepSeek, Ollama, Groq, Together/Fireworks/Custom), tek seferlik HTTP 400/422 otomatik fallback + oturum içi `CapabilityFallbackCache`, parçalı chunk'ları güvenle ayıran `ThinkTagSplitter` ve dürüst `Yanıtlanıyor...` / `(model varsayılanı)` durum satırı.
- **Sadeleşen `+` Paneli, `/` Slash Autocomplete ve Hibrit Lazy MCP:** `+` kontrol panelinden global `MCP & Skills` anahtarı kaldırıldı; yalnızca Ekler, Model, Efor ve Web Araması yer alır. Composer'da `/` yazıldığında klavye kapanmadan açılan `SlashCommandBar` ve chip şeridiyle aktif MCP veya Skill seçilir. `McpToolSelector` basit sohbetlerde 0 MCP araç şeması gönderip yalnızca hafif `activate_mcp_server` meta-aracını sunar; `/` veya doğal dil eşleşmesinde yalnızca ilgili sunucuyu önceden yükler.
- **Tek Çağrıda Skill Çözümleme:** `load_skill` ek API turu kaldırıldı ve yerleşik 6 Skill varsayılan olarak kapalı başlatılır. `SkillResolver` yalnızca ilgili `/skill` veya açık niyet eşleşmesinin talimatını o turun dinamik bağlamına ekler; statik sistem promptuna Skill envanteri yazılmaz.
- **Statik / Dinamik Prompt Ayrımı, Prompt Caching ve DB v5:** `StaticPromptBuilder` sohbet boyunca byte-birebir sabit kalırken geçici bağlamlar (`DynamicTurnContextBuilder`) yalnızca son kullanıcı mesajına iliştirilir. Anthropic `cache_control`, OpenRouter Claude/Gemini `cache_control`, OpenAI `prompt_cache_key`, DeepSeek `prompt_cache_hit_tokens` ve Gemini `cachedContentTokenCount` desteklenir. SQLite v5 (`cached_input_tokens`, `thinking_forced`, `custom_models.reasoning_mode`) ile yanıt altında önbellek token sayısı gösterilir.
- **Kontrollü Özerklik ve Paralel Salt-Okunur `AgentLoop`:** `AgentBudget` (adım, toplam çağrı, sunucu başına çağrı, ardışık 2 hata kesicisi, tek/toplam çıktı kırpma sınırı) ve `ParallelToolExecutor` (bağımsız salt-okunur ve onay gerektirmeyen araçlarda en fazla 3 eşzamanlı yürütme) eklendi.
- **v3.3.0 Regresyon Düzeltmeleri:** Bağımsız zamanlayıcılı `PendingUndoTracker` (normal bilgi bildirimi bekleyen silmeyi erken commit etmez), aktif sohbete zorlamayan Undo + taslak koruma, `selectSession` stale-result yarışı koruması, `continueInterrupted` bağlam koruma, `deleteMessage` üretim sırası uyarısı, async 3 durumlu Keystore başlangıç kontrolü, `ToolApprovalSheet` kaydırma + `imePadding`, `DrawerSessionSheet` kontrast/boş ad doğrulaması ve `IntegrationTester` dostça Türkçe hata mesajları.
- **Çekirdek Korundu:** Soket seviyesi anında SSE iptali, `AgentTurn` birikimli token sayacı, `McpSessionManager` önbelleği, 1 MB yanıt sınırı, Android Keystore (`AES-256-GCM`), Gemini `x-goog-api-key` başlık doğrulaması, RFC1918 cleartext yasağı (`McpUrlValidator`), FTS5 arama ve Markdown/JSON dışa aktarma.

## Derleme ve Doğrulama

```bash
gradle testDebugUnitTest lintDebug assembleDebug --no-daemon
```

GitHub Actions iş akışı [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) hem `push` hem `pull_request` üzerinde en az ayrıcalık (`contents: read`) ile çalışır; statik kalite kapısı, birim/entegrasyon testleri (`testDebugUnitTest`) ve Android Lint (`lintDebug`) geçmeden APK üretmez.

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
