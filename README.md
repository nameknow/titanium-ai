# Titanium AI

Sade, hızlı ve çoklu-model destekli Android AI uygulaması (**Kotlin + Jetpack Compose**).

## v3.1.0 Özellikleri

- **Çift Tema & Akıcı Streaming UX:** Sıcak kömür koyu (`#141413`), sıcak kâğıt açık (`#FAF8F5`) ve sistem modu; çerçevesiz Markdown akışı, önbellekli blok ayrıştırma, akıllı otomatik kaydırma (yukarı kaydırıldığında **En alta in** butonu) ve Kotlin/Java, JS/TS, Python, Bash, **JSON, SQL, YAML, HTML/XML** kod renklendirmesi.
- **Kutusuz `Düşünüyor... >` / `Araştırılıyor... >`:** Akıl yürütme, web araması, GitHub inceleme ve MCP araç adımlarını yanıtın üstünde satır içi gösterir.
- **Eşzamanlılık, Anında İptal ve Kesilme Koruması:** `generationId` yarış koruması, tek sıralı SQLite transaction ile `editAndResend`/`regenerateLast`, soket seviyesinde anında SSE iptali, boş taslak mesaj temizliği ve `max_tokens`/`length` kesilmelerinde tek dokunuş **Devam et**.
- **`AgentTurn` Sözleşmesi & Protokol Uyumu:** Çok adımlı ajan turlarında doğru birikimli token toplamı, döngü koruması, Anthropic `thinking`/`redacted_thinking` blok bütünlüğü, Gemini `x-goog-api-key` başlık doğrulaması ile özyinelemeli şema temizliği ve `user`-hizalı güven sınırlı bağlam yönetimi (**Önceki N mesaj özetlendi**).
- **MCP Güven Politikası & Oturum Önbelleği:** Sunucu bazlı **Her zaman sor** / **Güvenilen** politikası, araç çalıştırma onay paneli, oturum içi `McpSessionManager` önbelleği + elle **Araçları Yenile**, 64 karakter uyumlu çakışmasız araç adlandırma ve 1 MB yanıt sınırı.
- **Web Arama API & Güvenli Ek Yaşam Döngüsü:** Şifreli **Brave Search** / **Tavily** API anahtarı desteği (+ DuckDuckGo yedeği), gönderilmemiş taslak eklerin `cacheDir` üzerinde yönetilmesi, yetim dosya temizliği, 40.000 karakter kesilme uyarısı ve ayarlanabilir **Geçmişte Gönderilecek Görsel Sayısı** (`Son 1` / `Son 2` / `Son 3` / `Tümü`).
- **BYOK Güvenliği & FTS5 Arama:** Android Keystore (`AES-256-GCM`) şifreleme, şifre çözme hata netliği, API ekranında `FLAG_SECURE`, Ollama ham LAN IP uyarısı, `provider:id` bileşik model kimliği, SQLite v4 + FTS5 tam metin arama ve Markdown/JSON dışa aktarma.

## Derleme ve Doğrulama

```bash
gradle testDebugUnitTest lintDebug assembleDebug --no-daemon
```

GitHub Actions iş akışı [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) hem `push` hem `pull_request` üzerinde en az ayrıcalık (`contents: read`) ile çalışır; statik kalite kapısı, birim/entegrasyon testleri (`testDebugUnitTest`) ve Android Lint (`lintDebug`) geçmeden APK üretmez.

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
