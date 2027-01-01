# Titanium AI

Sade, hızlı ve çoklu-model destekli Android AI uygulaması (**Kotlin + Jetpack Compose**).

## v3.3.0 Özellikleri

- **Yaşam Döngüsü ve Navigasyon Güvenliği:** `Application` kapsamlı `AppContainer` (`TitaniumApplication`) ile ekran döndürmede aktif SSE akışı korunur; `rememberSaveable` ekran durumu ve `BackHandler` ile çekmece / alt ekran geri navigasyonu düzgün çalışır.
- **Oturumlar Arası Taslak İzolasyonu & Akıllı Akış:** Her sohbet kendi taslak metin ve dosya eklerini `ChatDraftStore` üzerinden bağımsız saklar; akıllı otomatik kaydırma geçmiş okurken zorla dibe çekmez; `NoticeTone` (`INFO` / `WARNING` / `ERROR`) ile bildirim tonları ayrışır; boş ekranda anahtar yokken doğrudan **API Anahtarı Ekle** çağrısı, anahtar varken örnek istem çipleri sunulur.
- **Çekmece Sohbet Yönetimi & Geri Alma:** `is_pinned` sabitlenme desteği, yeniden adlandırma, `ConfirmDestructiveDialog` onaylı silme + **5 saniyelik Geri Al (Undo)** Snackbar bildirimi, 250 ms debounce FTS5 arama ve `imePadding` klavye uyumu.
- **MCP Güven Onayı & URL Doğrulama:** `ToolApprovalSheet` sade Türkçe eylem özeti, kaydırılabilir parametre önizlemesi ve `"Bu sunucuya güven"` için ikinci onay diyalogu içerir; `McpUrlValidator` dış ağda yalnızca `https://` kabul eder; katalogdan ekleme otomatik keşif tetikler; MCP Bearer token düzenleyicileri `FLAG_SECURE` ile korunur.
- **Onboarding, API, Modeller ve Ayarlar Cilası:** `Dispatchers.IO` üzerinde arka plan Keystore yüklemesi, açık silme/kaldırma aksiyonları, GitHub PAT ve Tavily/Brave bağlantı testleri, kurulum rehberi bağlantıları ve tekrar gösterme seçeneği, model arama + bağlam/yetenek etiketleri, `BuildConfig.VERSION_NAME` sürüm eşitlemesi ve **Ayarları Sıfırla** / **Hakkında** bölümleri.
- **Açık Tema Kontrastı & 48dp Erişilebilirlik:** Ortak `titaniumCardBorder` kenarlık hiyerarşisi, `MONOCHROME_ADAPTIVE` Together AI ikonu, tamamlanmış `bodySmall`/`labelSmall` tipografi ölçeği, evrensel 48dp dokunma hedefleri ve TalkBack `Role` / `selected` / `stateDescription` semantiği.
- **Mevcut Çekirdek Korundu:** Soket seviyesi anında SSE iptali, `AgentTurn` birikimli token sayacı, `McpSessionManager` önbelleği, 1 MB yanıt sınırı, Android Keystore (`AES-256-GCM`), Gemini `x-goog-api-key` başlık doğrulaması, SQLite v4 + FTS5 ve Markdown/JSON dışa aktarma.

## Derleme ve Doğrulama

```bash
gradle testDebugUnitTest lintDebug assembleDebug --no-daemon
```

GitHub Actions iş akışı [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) hem `push` hem `pull_request` üzerinde en az ayrıcalık (`contents: read`) ile çalışır; statik kalite kapısı, birim/entegrasyon testleri (`testDebugUnitTest`) ve Android Lint (`lintDebug`) geçmeden APK üretmez.

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
