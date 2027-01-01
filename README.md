# Titanium AI

Sade, hızlı ve çoklu-model destekli Android AI uygulaması (**Kotlin + Jetpack Compose**).

## v3.5.0 Özellikleri

- **Gemini `thoughtSignature` & `providerCallId` Round-Trip:** Gemini 3/3.5/4 SSE yanıtlarında `functionCall` parçasıyla kardeş `thoughtSignature` (`thought_signature`) ve varsa gerçek `id` değeri yakalanır. Sonraki turda `GeminiHistoryBuilder` imzayı `functionCall` nesnesinin içine değil, `part` düzeyinde kardeş alan olarak geri gönderir ve sahte `gemini_call_N` kimliğini `functionResponse.id` alanına yazmaz.
- **GLM / OpenRouter Boş Yanıt & Kapanmayan `<think>` Kurtarma:** `OpenAiProtocol` boş `reasoning_content: ""` gölgelemesini engeller ve `reasoning_details` (`text`/`summary`) bloklarını okur. Kapanmamış `<think>` akışlarında hiç normal metin üretilmediyse `ThinkTagSplitter.flush()` içeriği metin olarak kurtarır. Reasoning-only/boş yanıtlarda `AgentLoop` 1 kez otomatik araçsız ve düşünmesiz kurtarma turu çalıştırır; sonuç hâlâ boşsa `"Yanıt alınamadı."` yerine `isError = true` ile yeniden denenebilir hata kaydeder. `AiClient` `emittedAnyText` kilidini yalnızca `textDelta` ile kurar; `stream_options`, cache ve reasoning fallback sayaçları bağımsızdır. Anthropic extended thinking için `max_tokens` en az `max(budget + 8192, 12288)` hesaplanır.
- **Birleşik Akış Durum Makinesi & Yapısal `TraceStep` Çipleri (DB v6):** `ProcessPhaseResolver` araç biter bitmez erken `Yanıtlanıyor...` geçişini engeller. Düşünme açık veya aktifken araç adımları tek `Düşünüyor... >` başlığı altında birleşir; düşünme kapalıyken `Araştırılıyor... >` görünür. Açılan panelde ham URL duvarı yerine `TraceStepRenderer` (14dp Material ikon + 1 satırlık özet + 48dp erişilebilir yatay `SourceChip` kapsülleri) çizilir. SQLite v6 (`trace_steps_json`) eski v5 `search_trace` kayıtlarını geri uyumlu okur.
- **Bildirim Yaşam Döngüsü (`NoticeScope`):** `NoticeController` kapsamlı (`TURN`, `SESSION`, `GLOBAL`) bildirimleri yönetir. Fallback uyarısı `WARNING`/`TURN` olarak yayınlanır; yeni tur, yeniden deneme ve model değişiminde `TURN` temizlenir, sohbet değişiminde `TURN`+`SESSION` temizlenir ve `INFO` bildirimleri 6 saniye sonra otomatik kapanır.
- **Agresif Token Optimizasyonu:** Tek merkezi `AgentBudgetConfig` (`6.000` karakter tek çıktı, `18.000` toplam, `4` benzersiz domain web sonucu, `180` karakter özet) hem `WebSearcher`, hem `GitHubRepoInspector` (`start_line`/`end_line` satır aralıklı ve satır numaralı okuma), hem `McpJsonRpcClient` için geçerlidir. `StaticPromptBuilder` çift MCP envanter tekrarını, `DynamicTurnContextBuilder` tekrarlı web paragrafını kaldırır. `SkillResolver` talimatları 800 karakterle sınırlar ve salt `/komut` gönderiminde ham slash metnini modele yollamaz.
- **Birleşik `activate_capability` Meta-Aracı:** Yüklenmemiş aktif MCP sunucuları ve Skill'ler tek deterministik `activate_capability(type, id)` kataloğunda toplanır; hiç aktif MCP/Skill yoksa 0 token gönderilir.
- **Önceki Çekirdek Korundu:** Soket seviyesi anında SSE iptali, `AgentTurn` birikimli token sayacı, Prompt Caching, `McpSessionManager` önbelleği, 1 MB yanıt sınırı, Android Keystore (`AES-256-GCM`), Gemini `x-goog-api-key` başlık doğrulaması, RFC1918 cleartext yasağı (`McpUrlValidator`), FTS5 arama, bağımsız Undo zamanlayıcısı ve Markdown/JSON dışa aktarma.

## Derleme ve Doğrulama

```bash
gradle testDebugUnitTest lintDebug assembleDebug --no-daemon
```

GitHub Actions iş akışı [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) hem `push` hem `pull_request` üzerinde en az ayrıcalık (`contents: read`) ile çalışır; statik kalite kapısı, birim/entegrasyon testleri (`testDebugUnitTest`) ve Android Lint (`lintDebug`) geçmeden APK üretmez.

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
