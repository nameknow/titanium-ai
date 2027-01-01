# Titanium AI — Tasarım Planı (v3.4.0)

Bu belge, **Titanium AI** Android uygulamasının mevcut görsel dilini, bileşen kurallarını ve ekran mimarisini tanımlar. Yalnızca kodda **şu an bulunan** özellikler mevcut mimari altında yer alır; henüz uygulanmayan fikirler ayrı olarak **Gelecek Yol Haritası** bölümünde listelenir.

## 1. Tasarım Felsefesi (Sıfır AI Slop)

Referans noktaları: **Claude Android**, **Google Gemini Android** ve açık kaynak **RikkaHub** (Material 3 / Compose).

- **Çerçevesiz akan metin:** Asistan yanıtları kutu veya ağır kart içine hapsedilmez; doğrudan zemin üzerinde nefes alan tipografiyle akar.
- **Sıcak nötr yüzeyler:** Neon parıltı, mor-mavi gradyan ve yapay bilim-kurgu süslemeleri kullanılmaz.
- **Sıfır Unicode emoji:** Tüm arayüz ikonları temiz vektör (Material Icons / VectorDrawable) olarak çizilir.
- **Tek odak & 48dp erişilebilirlik:** Tüm etkileşimli hedefler en az `48dp` yüksekliğe ve net TalkBack semantiğine sahiptir.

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
| `outlineVariant` | `#2C2B28` | İnce `1dp` ayırıcı |
| `primaryAction` | `#ECEBE6` | Gönder butonu zemini (`#141413` ikon) |

### Açık Tema — Sıcak Kâğıt
| Rol | Hex | Kullanım |
| :--- | :--- | :--- |
| `background` | `#FAF8F5` | Ana tuval ve sohbet zemini |
| `surfaceContainer` | `#FFFFFF` | Kart yüzeyleri, yüzen alt giriş kapsülü, yan menü (`titaniumCardBorder` `1dp` kenarlıklı) |
| `surfaceContainerHigh` | `#EFECE6` | Kullanıcı mesaj balonu, seçili öğe |
| `codeSurface` | `#F3EFE8` | Markdown kod bloğu zemini |
| `onBackground` | `#1A1917` | Ana metin ve başlıklar |
| `onSurfaceVariant` | `#6F6C65` | İkincil metin, `Düşünüyor... >` durumu |
| `outlineVariant` | `#E6E2D8` | İnce `1dp` kenarlık ve ayırıcı |
| `primaryAction` | `#1A1917` | Gönder butonu zemini (`#FAF8F5` ikon) |

## 3. Tipografi ve Markdown

- **Ölçek:** `headlineSmall` (`22sp/29sp`), `titleLarge` (`19sp/26sp`), `titleMedium` (`16sp/22sp`), `bodyLarge` (`16sp/24sp`), `bodyMedium` (`14sp/20sp`), `bodySmall` (`12sp/16sp`), `labelMedium` (`12sp/16sp`), `labelSmall` (`11sp/14sp`). Açık temada isteğe bağlı editöryal serif başlıklar.
- **Markdown kapsamı:**
  - Başlıklar (`#`, `##`, `###`), kalın, italik, üstü çizili, satır içi kod.
  - Sıralı ve sırasız listeler (`widthIn(min = 24.dp)` işaretçi ile çok basamaklı sayılar kırpılmaz).
  - Kod blokları: Yumuşak köşeli (`12dp`), dil etiketi, kopyalama onay ikonu (`Check` + Snackbar), yatay kaydırma.
  - Alıntılar (`>`): Ardışık satırlar tek `MdBlock.Quote` bloğunda birleşir.
  - Tablolar: Yatay kaydırılabilir, sade satır ayırıcılı.
  - Tıklanabilir bağlantılar (hata durumunda Snackbar bildirimi).

## 4. Kutusuz Satır İçi Düşünme & Araştırma Durumu

- **Aktif durum:** Varsayılan olarak chevron'suz `Yanıtlanıyor...`; yalnızca gerçekten düşünme akışı geldiğinde `Düşünüyor... >`, gerçekten araç/web araması başladığında `Araştırılıyor... >` gösterilir.
- **Tamamlanmış durum:** `3 sn düşünüldü >`, efor `Kapalı` iken model zorunlu düşündüyse `7 sn düşünüldü (model varsayılanı) >` veya `4 kaynak araştırıldı >`.
- **Etkileşim & erişilebilirlik:** `heightIn(min = 48.dp)`, doğal ripple, `Role.Button` ve `stateDescription` (`Açık` / `Kapalı`).

## 5. Sol Yan Menü (Yarıya Bölünmüş Navigation Drawer)

```text
+-------------------------------+
|  [T] Titanium AI         [+]  |  <- Üst başlık + Yeni Sohbet
+-------------------------------+
|  SAYFALAR                     |
|  • Modeller                   |
|  • API                        |
|  • MCP & Skills               |
|  • Docs                       |
|  • Ayarlar                    |
+-------------------------------+  <- İnce 1dp yatay ayırıcı
|  SOHBETLER                    |
|  [Sohbetlerde ara...]         |  <- 250ms debounce + FTS5 + sonuç sayısı
|  • Sabitlenmiş / Son sohbetler|  <- ⋮ menüsü veya uzun basma:
|                               |     Sabitle, Yeniden Adlandır, Sil (Onay + 5sn Geri Al)
+-------------------------------+
```

- **Üst Bölüm (Sayfalar):** Modeller (arama + bağlam/yetenek etiketleri), API (`FLAG_SECURE`, async Keystore, bağlantı testi), MCP & Skills (URL doğrulama, otomatik keşif, güven onayı, Skill detay sayfası), Docs (`BuildConfig.VERSION_NAME`), Ayarlar (tema, arama sağlayıcısı, görsel limiti, sistem talimatı, dışa aktarma, kurulumu tekrar göster, ayarları sıfırla, hakkında).
- **Alt Bölüm (Sohbetler):** `imePadding()` uyumlu kaydırılabilir liste, `is_pinned DESC, updated_at DESC` sıralama, taşma menüsü ve uzun basma menüsü.

## 6. Ana Sohbet Ekranı Düzeni

- **Üst Bar:** Sol `≡` menü, orta 48dp model seçici hapı, sağ Yeni Sohbet.
- **Bildirim Bandı:** `NoticeTone` (`INFO` / `WARNING` / `ERROR`) renk ve ikon ayrımı; bağımsız zamanlayıcılı Undo snackbar'ı normal bilgi bildirimlerinden etkilenmez.
- **Boş Ekran:** Keystore kontrolü `Dispatchers.IO` üzerinde 3 durumlu (`Loading` / `Missing` / `Ready`) yüklenir; anahtar yokken **API Anahtarı Ekle** CTA butonu, anahtar varken 4 tıklanabilir örnek istem çipi sunulur.
- **Sohbet Akışı:** Oturum bazlı izole taslak/ekler ve seçili `/mcp` `/skill` chip'leri, akıllı otomatik kaydırma, önbellek isabeti olduğunda `X giriş (Y önbellek) · Z çıkış token` alt bilgisi, kullanıcı balonunda görünür `...` menü ve onaylı silme, kesilen yanıtlarda 48dp `Devam et` / `Yeniden dene` düğmeleri.
- **Alt Giriş Çubuğu (Composer):** Tek yüzen kapsül (`28dp` köşe), üstünde `/` yazıldığında açılan **`SlashCommandBar`** ve kaldırılabilir chip şeridi, sol sade `+` kontrol paneli (ekler, model arama, modele duyarlı efor seçici, web araması anahtarı), çok satırlı metin alanı ve yuvarlak Gönder / Durdur butonu.

## 7. Uygulama İkonu

- Düz 2D geometrik **T** vektörü (`ic_launcher_foreground.xml` + `ic_launcher_background.xml`).
- Zemin: Mat sıcak kömür (`#161615`), Sembol: Kırık beyaz (`#F4F2ED`).

## 8. Gelecek Yol Haritası (Henüz Uygulanmayanlar)

- Alt giriş çubuğunda sesle dikte (**mikrofon butonu**).
- Ayarlar ekranında kullanıcı kontrollü **yazı boyutu ayarı**.
- Yan menüde tarih gruplu sohbet başlıkları (**Bugün / Önceki 7 Gün**).
- Modeller ekranında **favori model sabitleme**.
- Gerçek cihaz üzerinde TalkBack, 1.5x font ölçeği ve döndürme/ağ-kesintisi otomasyon testleri.
