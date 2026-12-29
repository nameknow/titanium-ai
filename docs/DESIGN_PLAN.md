# Titanium AI — Tasarım Planı

Bu belge, **Titanium AI** Android uygulamasının görsel dilini, bileşen kurallarını ve ekran mimarisini tanımlar. Kodlama aşamasına geçmeden önce tüm ekranlar için tek referans kaynağıdır.

## 1. Tasarım Felsefesi (Sıfır AI Slop)

Referans noktaları: **Claude Android**, **Google Gemini Android** ve açık kaynak **RikkaHub** (Material 3 / Compose).

- **Çerçevesiz akan metin:** Asistan yanıtları kutu veya ağır kart içine hapsedilmez; doğrudan zemin üzerinde nefes alan tipografiyle akar.
- **Sıcak nötr yüzeyler:** Neon parıltı, mor-mavi gradyan ve yapay bilim-kurgu süslemeleri kullanılmaz.
- **Sıfır Unicode emoji:** Tüm arayüz ikonları temiz vektör (Material Icons / özel Compose Vector) olarak çizilir.
- **Tek odak:** Her ekranda gözün nereye bakacağı ilk saniyede bellidir.

## 2. Renk Sistemi (Koyu + Açık + Sistem)

### Koyu Tema — Sıcak Kömür (Varsayılan)
| Rol | Hex | Kullanım |
| :--- | :--- | :--- |
| `background` | `#141413` | Ana tuval ve sohbet zemini |
| `surfaceContainer` | `#1E1E1C` | Alt giriş kapsülü, yan menü zemini |
| `surfaceContainerHigh` | `#262624` | Kullanıcı mesaj balonu, seçili öğe |
| `codeSurface` | `#1A1A18` | Markdown kod bloğu zemini |
| `onBackground` | `#ECEBE6` | Ana metin ve başlıklar |
| `onSurfaceVariant` | `#9E9C94` | İkincil metin, `Düşünüyor... >` durumu |
| `outlineVariant` | `#2C2B28` | Yalnızca gerekli yerlerde ince `1dp` ayırıcı |
| `primaryAction` | `#ECEBE6` | Gönder butonu zemini (`#141413` ikon) |

### Açık Tema — Sıcak Kâğıt
| Rol | Hex | Kullanım |
| :--- | :--- | :--- |
| `background` | `#FAF8F5` | Ana tuval ve sohbet zemini |
| `surfaceContainer` | `#FFFFFF` | Yüzen alt giriş kapsülü, yan menü |
| `surfaceContainerHigh` | `#EFECE6` | Kullanıcı mesaj balonu, seçili öğe |
| `codeSurface` | `#F3EFE8` | Markdown kod bloğu zemini |
| `onBackground` | `#1A1917` | Ana metin ve başlıklar |
| `onSurfaceVariant` | `#6F6C65` | İkincil metin, `Düşünüyor... >` durumu |
| `outlineVariant` | `#E6E2D8` | İnce `1dp` ayırıcı |
| `primaryAction` | `#1A1917` | Gönder butonu zemini (`#FAF8F5` ikon) |

## 3. Tipografi ve Markdown

- **Gövde metni:** `16sp`, satır aralığı `24sp`, paragraflar arası `12dp` boşluk.
- **Başlıklar:** `H1` (`22sp`), `H2` (`19sp`), `H3` (`17sp`) — açık temada isteğe bağlı editöryal serif başlık desteği.
- **Markdown kapsamı:**
  - Başlıklar (`#`, `##`, `###`), kalın, italik, üstü çizili, satır içi kod.
  - Sıralı ve sırasız listeler (iç içe girintili).
  - Kod blokları: Yumuşak köşeli (`12dp`) sade blok, üstte dil etiketi ve tek tıkla kopyala ikonu, yatay kaydırma.
  - Alıntılar (`>`): İnce sol dikey çizgiyle sade girinti.
  - Tablolar: Yatay kaydırılabilir, sade satır ayırıcılı.
  - Tıklanabilir bağlantılar.

## 4. Kutusuz Satır İçi Düşünme & Araştırma Durumu

Model akıl yürütürken veya web/araç araştırması yaparken ayrı bir kart/kutucuk **gösterilmez**. Doğrudan yanıtın üstünde sade akış metni olarak yer alır:

- **Aktif durum:**
  - `Düşünüyor... >` (yumuşak opaklık geçişli)
  - `Araştırılıyor... >`
- **Tamamlanmış durum:**
  - `3 sn düşünüldü >`
  - `4 kaynak araştırıldı >`
- **Etkileşim:**
  - Satıra tıklandığında `>` ikonu yumuşak şekilde aşağı döner (`v`) ve düşünme süreci veya araştırma adımları hemen altında ince bir sol dikey çizgi (`2dp`, `%25` opaklık) ile soluk ikincil metin olarak açılır.
  - Tekrar tıklandığında akıcı bir şekilde kapanır.

## 5. Sol Yan Menü (Yarıya Bölünmüş Navigation Drawer)

Sol üstteki 3 çizgi (`≡`) butonuna dokunarak veya soldan sağa kaydırarak açılır (`ModalNavigationDrawer`, genişlik ~%80, maks `320dp`).

```text
+-------------------------------+
|  [T] Titanium AI         [+]  |  <- Üst başlık + Yeni Sohbet
+-------------------------------+
|  SAYFALAR (Üst Bölüm ~%42)    |
|  • Modeller                   |
|  • API                        |
|  • MCP & Skills               |
|  • Ayarlar                    |
+-------------------------------+  <- İnce 1dp yatay ayırıcı
|  SOHBETLER (Alt Bölüm ~%58)   |
|  [Sohbetlerde ara...]         |
|  Bugün                        |
|   - Kotlin StateFlow farkı    |
|   - Düzce yürüyüş rotaları    |
|  Önceki 7 Gün                 |
|   - Android Compose mimari    |
+-------------------------------+
```

- **Üst Bölüm (Sayfalar):** Sabit ve her zaman ilk bakışta erişilebilir.
  1. **Modeller:** Sağlayıcı bazlı model listesi, favori sabitleme, bağlam/özellik etiketleri.
  2. **API:** Şifreli API anahtarı ekleme/düzenleme, özel Base URL ve bağlantı testi.
  3. **MCP & Skills:** MCP sunucu ekleme/açma-kapama ve yerleşik beceri/araç yönetimi.
  4. **Ayarlar:** Tema (Sistem / Koyu / Açık), yazı boyutu, sistem talimatı, veri temizleme/dışa aktarma.
- **Alt Bölüm (Sohbetler):** Kendi içinde bağımsız kaydırılabilir geçmiş listesi; uzun basıldığında yeniden adlandır, sabitle veya sil seçenekleri.

## 6. Ana Sohbet Ekranı Düzeni

- **Üst Bar (TopAppBar):**
  - Sol: `≡` menü butonu
  - Orta: Sessiz model seçici (`Titanium · Model Adı v`) — dokununca alttan hızlı model değiştirme sayfası (BottomSheet) açılır
  - Sağ: Yeni sohbet ikonu
- **Sohbet Akışı:**
  - Kullanıcı mesajı: Sağda, yumuşak köşeli (`20dp`) sade tonlu balon.
  - Asistan mesajı: Tam genişlikte, çerçevesiz, üstte varsa `Düşünüyor... >` / `Araştırılıyor... >` satırı, altında Markdown yanıtı ve en altta küçük sade aksiyon ikonları (Kopyala, Yeniden Üret, Paylaş).
- **Alt Giriş Çubuğu (Composer):**
  - Tek yüzen kapsül (`28dp` köşe), sol `+` (görsel/dosya ekleme), çok satırlı otomatik büyüyen metin alanı (`Titanium ile konuş...`), sağda mikrofon ve yuvarlak Gönder / Durdur butonu.

## 7. Uygulama İkonu

- Düz 2D geometrik **T** vektörü (`ic_launcher_foreground.xml` + `ic_launcher_background.xml`).
- Zemin: Mat sıcak kömür (`#161615`), Sembol: Kırık beyaz (`#F4F2ED`), diyagonal kesimli sade mimari form.
