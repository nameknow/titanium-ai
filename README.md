# Titanium AI

Sade, hızlı ve çoklu-model destekli Android AI uygulaması (**Kotlin + Jetpack Compose**).

## v3.0.0 Özellikleri

- **Çift Tema:** Sıcak kömür koyu (`#141413`), sıcak kâğıt açık (`#FAF8F5`) ve sistem modu; çerçevesiz (borderless) Markdown akışı.
- **Kutusuz `Düşünüyor... >` / `Araştırılıyor... >`:** Akıl yürütme, web araması, GitHub inceleme ve MCP araç adımlarını doğrudan yanıtın üstünde satır içi gösterir.
- **Streaming Kısmi Yanıt Koruması:** Bağlantı kesildiğinde veya durdurulduğunda biriken metin silinmez; doğrudan **Devam et** veya **Yeniden dene** aksiyonları sunulur.
- **Güvenli Ek İşleme ve Vision Kontrolü:** Görseller belleği şişirmeden en uzun kenar `1536 px` ve `%85` JPEG olarak küçültülür, `> 5 MB` ve ikili (PDF/ZIP/binary) dosyalar açık uyarı ile reddedilir, ekler takip turlarında da modele aktarılır ve `supportsVision == false` modellerde görsel engellenir.
- **Gerçek Tool-Calling ve Streamable HTTP MCP:** OpenAI, Gemini ve Anthropic protokolleri üzerinden çok adımlı (`maxSteps = 6`) araç çağrısı, gerçek JSON-RPC 2.0 MCP istemcisi (`initialize`, `tools/list`, `tools/call`, şifreli Bearer Token) ve dahili `web_search`, `github_repo_tree`, `github_read_file` araçları.
- **Bağlam Penceresi ve Token Takibi:** Model bağlam sınırının `%80`'i aşıldığında otomatik bağlam optimizasyonu ve yanıt altı giriş/çıkış token gösterimi.
- **Şifreli BYOK Kasası ve Bağlantı Testi:** Android Keystore (`AES-256-GCM`) ile tüm sağlayıcı anahtarları, GitHub PAT ve MCP token'ları cihazda şifrelenir; her sağlayıcı kartında canlı bağlantı testi ve ilk açılış kurulum rehberi bulunur.
- **Tam Metin Arama (FTS5) ve Dışa Aktarma:** Sol çekmecedeki arama çubuğu hem sohbet başlıklarında hem mesaj içeriklerinde arama yapar; sohbetler Markdown veya JSON olarak paylaşılabilir.
- **Ağ ve Yedekleme Güvenliği:** `android:allowBackup="false"` ve genel internette HTTPS zorunlu kılan `network_security_config.xml` (yalnızca yerel ağ / mDNS cleartext izni).

## Derleme ve Doğrulama

```bash
gradle testDebugUnitTest lintDebug assembleDebug --no-daemon
```

GitHub Actions iş akışı [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) üzerinde çalışır; birim testleri (`testDebugUnitTest`) ve lint (`lintDebug`) geçmeden APK üretmez.

## Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.
