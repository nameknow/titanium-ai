# Titanium AI

Sade, hızlı ve çoklu-model destekli Android AI uygulaması (**Kotlin + Jetpack Compose**).

## Özellikler

- **Çift Tema:** Sıcak kömür koyu (`#141413`), sıcak kâğıt açık (`#FAF8F5`) ve sistem modu.
- **Çerçevesiz Markdown Sohbet:** Başlıklar, listeler, alıntılar, tablolar ve tek tıkla kopyalanabilir kod blokları.
- **Kutusuz `Düşünüyor... >` / `Araştırılıyor... >`:** Doğrudan yanıtın üstünde satır içi açılır-kapanır akıl yürütme ve web arama izi.
- **Yarıya Bölünmüş Sol Menü (`≡`):** Üstte sayfalar (`Modeller`, `API`, `MCP & Skills`, `Ayarlar`), altta aranabilir sohbet geçmişi.
- **Tek `+` Kontrol Paneli:** Görsel/Kamera/Dosya ekleme, model seçimi, düşünme eforu (`Kapalı / Düşük / Orta / Yüksek`), Web Araması ve MCP & Skills anahtarları.
- **Şifreli BYOK API Kasası:** Android Keystore (`AES-256-GCM`) ile OpenRouter, Google Gemini, OpenAI, Anthropic, DeepSeek, Groq ve özel sağlayıcı desteği.

## GitHub Actions ile APK Derleme

GitHub MCP token'ı güvenlik gereği `.github/workflows/` klasörüne doğrudan yazamadığı için hazır iş akışı [`docs/build-apk.yml`](docs/build-apk.yml) konumuna eklendi.

1. GitHub arayüzünde `docs/build-apk.yml` dosyasını açıp **Edit** butonuna basın ve dosya yolunu `.github/workflows/build-apk.yml` olarak değiştirip commit edin.
2. **Actions** sekmesinden `Build Titanium AI APK` otomatik başlar (veya **Run workflow** ile manuel tetikleyebilirsiniz).
3. Derleme bitince **Releases** sayfasından doğrudan `titanium-ai-debug.apk` dosyasını telefonunuza indirip kurabilirsiniz.
