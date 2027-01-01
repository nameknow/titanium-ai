# Titanium AI

Sade, hızlı ve çoklu-model destekli Android AI uygulaması (**Kotlin + Jetpack Compose**).

## v4.0.0 Özellikleri

- **Modeller Konseyi (`Orkestra (Ad)`):** Kullanıcıların farklı modelleri **Yönlendirici / Hızlı Ajan**, **Araştırmacı Ajan**, **Uzman Ajan**, **Baş Sentezci** ve isteğe bağlı **Eleştirmen / Doğrulayıcı** rollerine atayabildiği çok-modelli orkestra sistemi. Sol çekmeceden `Modeller Konseyi` ekranına erişilir; tek tıkla 3 hazır şablon (`Hızlı & Ekonomik`, `Kod & Mimari`, `Derin Konsey`) eklenebilir veya özel ekip oluşturulabilir.
  - **`Akıllı Yönlendirme`:** Sıfır-token yerel sınıflandırıcı (`CouncilTaskClassifier`) basit sohbetleri tek çağrıda hızlı ajana, güncel araştırma/fiyat sorularını en fazla 2 çağrıyla araştırmacı/sentezciye, kod ve analiz görevlerini uzman (isteğe bağlı eleştirmen + sentezci) hattına yönlendirir.
  - **`Paralel Konsey`:** Atanmış uzmanlar `coroutineScope { async { ... } }` ile paralel görüş üretir; Baş Sentezci çelişkileri belirterek tek akışlı nihai yanıtı derler. Alt ajan hatası/eksik anahtar durumunda sohbet çökmez ve yedek modele düşülür.
  - **DB v7 (`councils`):** SQLite `DB_VERSION = 7` migrasyonu yeni `councils` tablosunu ekler; aktif konsey silindiğinde varsayılan tekil modele geri dönülür.
- **Zero-Waste Akıllı Araştırma Motoru (`EvidencePacker` + `Hızlı` / `Derin` Web Araması):**
  - **`Kapalı | Hızlı | Derin` 3'lü Seçici:** `Hızlı` modda istemci sıfır LLM tokenıyla 1–2 paralel arama yapar (`SearchFirstRunner`), `EvidencePacker` ile niyeti sınıflandırıp (`PRICE_SHOPPING`, `NEWS_RECENCY`, `CODE_DOCS`, `GENERAL`) yerel olarak yeniden sıralar (perakende fiyat ve mağaza bonusu, eski lansman haberi/6+ ay cezası, lost-in-the-middle koruması için en iyi 2 kaynağın `[1]` ve `[N]` uçlarına yerleşimi) ve modele tek LLM çağrısında yanıt ürettirir. `Derin` modda `web_search` ve `web_read_page` araçları açıktır ve arama çıktıları yine `EvidencePacker` sıralamasından geçer.
  - **Doğrusal Ajan Belleği (`ToolTurnCompactor`):** Çok adımlı ajan döngüsünde son araç adımı tam korunur; daha eski 500 karakter üzeri araç çıktıları yalnızca giden istek kopyasında ~320 karakterlik yüksek-sinyalli özete sıkıştırılır (orijinal `AgentTurn` kayıtları, `thoughtSignature` ve `thinkingBlocks` dokunulmaz).
- **Tıklanabilir `[1]` Atıflar, Özyinelemeli Inline Markdown & Duyarlı Tablolar:** `MarkdownParser` kalın/italik/üstü çizili bloklar içindeki link, kod ve `[1]` atıf tokenlarını özyinelemeli ayrıştırır. `MarkdownText` eşleşen kaynakları tıklanabilir kompakt `[1]` rozeti olarak çizer. `TableView` `<= 3` sütunlu tabloları esnek `weight` düzeniyle kesmeden ekrana sığdırır, `4+` sütunlarda yatay kaydırma + `"Kaydır"` yönlendirme ipucu gösterir.
- **v3.6.0 Stabilizasyon Kilitleri:** `ProcessPhase.SYNTHESIZING` (`"Yanıt hazırlanıyor..."`), yalnızca gerçek kaynakları sayan `AgentTurn.recordToolSources`, `ChatController` içinde `activeModelId` gözlemleyerek model değişiminde `TURN` bildirimlerini temizleme, genişletilmiş `streamLength` kaydırma anahtarı, `CapabilityActivator` sunucu bazlı `Mutex` kilidi + hata izolasyonu, `AgentLoop` kurtarma/sentez `beginStep()` sayımı, eski `search_trace` Markdown kayıtları için `TraceStepCodec.fromLegacyMarkdown`, sıfır `IntrinsicSize` (`drawBehind` alıntı çizgisi).
- **Korunan Çekirdek:** Gemini `thoughtSignature` kardeş yerleşimi, GLM/kapanmayan `<think>` kurtarma, `UndoTracker`, taslak izolasyonu, Prompt Caching, `AgentBudgetConfig` (`6.000`/`18.000`), `activate_capability`, Android Keystore `AES-256-GCM`, `FLAG_SECURE`, Gemini `x-goog-api-key` başlığı, `McpUrlValidator`, FTS5 arama ve 48dp erişilebilirlik.

## Derleme ve Doğrulama

```bash
gradle testDebugUnitTest lintDebug assembleDebug --no-daemon
```

GitHub Actions iş akışı [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) hem `push` hem `pull_request` üzerinde en az ayrıcalık (`contents: read`) ile çalışır; statik kalite kapısı, birim/entegrasyon testleri (`testDebugUnitTest`) ve Android Lint (`lintDebug`) geçmeden APK üretmez.

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
