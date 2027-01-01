# Titanium AI — Tasarım Planı (v3.5.0)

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
| `surfaceContainerHigh` | `#262624` | Kullanıcı mesaj balonu, seçili öğe, kaynak çipi |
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
| `surfaceContainerHigh` | `#EFECE6` | Kullanıcı mesaj balonu, seçili öğe, kaynak çipi |
| `codeSurface` | `#F3EFE8` | Markdown kod bloğu zemini |
| `onBackground` | `#1A1917` | Ana metin ve başlıklar |
| `onSurfaceVariant` | `#6F6C65` | İkincil metin, `Düşünüyor... >` durumu |
| `outlineVariant` | `#E6E2D8` | İnce `1dp` kenarlık ve ayırıcı |
| `primaryAction` | `#1A1917` | Gönder butonu zemini (`#FAF8F5` ikon) |

## 3. Tipografi ve Markdown

- **Ölçek:** `headlineSmall` (`22sp/29sp`), `titleLarge` (`19sp/26sp`), `titleMedium` (`16sp/22sp`), `bodyLarge` (`16sp/24sp`), `bodyMedium` (`14sp/20sp`), `bodySmall` (`12sp/16sp`), `labelMedium` (`12sp/16sp`), `labelSmall` (`11sp/14sp`). Açık temada isteğe bağlı editöryal serif başlıklar.
- **Markdown kapsamı:** Başlıklar (`#`, `##`, `###`), kalın, italik, üstü çizili, satır içi kod, sıralı/sırasız listeler, yumuşak köşeli kod blokları (`Check` + Snackbar kopyalama), birleşik alıntılar (`>`), yatay kaydırılabilir tablolar ve tıklanabilir bağlantılar.

## 4. Birleşik Satır İçi Düşünme & Yapısal `TraceStep` Çipleri

- **Tek durum makinesi (`ProcessPhaseResolver`):**
  - Efor `Kapalı` iken ve aktif düşünme yokken: araç/web araması sırasında **`Araştırılıyor... >`**, tamamlandığında **`4 kaynak araştırıldı >`** (veya araç özeti).
  - Efor açıkken veya model aktif düşünüyorken: ayrı bir `Araştırılıyor...` başlığı gösterilmez; başlık birleşik **`Düşünüyor... >`** olarak kalır (tamamlandığında **`N sn düşünüldü >`** veya **`4 kaynak · N sn düşünüldü >`**). Yürütülen web, GitHub, MCP ve yetenek adımları bu tek açılır panelin içinde yer alır.
  - **`Yanıtlanıyor...`** yalnızca hiç araç ve hiç düşünme yokken ilk `textDelta` gelmeden önce gösterilir (chevron gizlidir). Araç tamamlandıktan sonra faz asla erken `RESPONDING` olmaz.
- **Yapısal `TraceStepRenderer`:**
  - Açılan panelde ham URL duvarı yerine her adım için 14dp Material ikon + 1 satırlık sade başlık/özet gösterilir.
  - Kaynaklar altında yatay kaydırılabilir (`LazyRow`) kompakt **`SourceChip`** kapsülleri (varsayılan en fazla 4 çip + `+N` genişletme, dış 48dp dokunma alanı) yer alır. Düşünme metni varsa adımların altında ince `HorizontalDivider` sonrası küçük puntolu (`bodySmall`) sakin metinle çizilir.
  - Eski SQLite v5 mesajları (`trace_steps_json` boş, `search_trace` dolu) güvenli Markdown fallback olarak okunur.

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

## 6. Ana Sohbet Ekranı ve Bildirim Yaşam Döngüsü

- **Üst Bar:** Sol `≡` menü, orta 48dp model seçici hapı, sağ Yeni Sohbet.
- **Kapsamlı Bildirim Bandı (`NoticeController` + `NoticeScope`):**
  - `TURN`: reasoning fallback (`WARNING`), bağlam kısaltma (`INFO`) ve tek turluk hatalar; yeni tur, yeniden deneme, devam etme ve model değişiminde otomatik temizlenir.
  - `SESSION`: sohbet veya yeni sohbet geçişinde `TURN` ile birlikte temizlenir.
  - `GLOBAL`: sohbet geri yükleme gibi çapraz durum bildirimleri.
  - `INFO` bildirimleri 6 saniye sonra iptal-korumalı zamanlayıcıyla otomatik kapanır; `WARNING` ve `ERROR` kullanıcı kapatana veya yaşam döngüsü sınırına kadar kalır.
- **Boş Ekran, Akış & Composer:** 3 durumlu async Keystore kontrolü, oturum bazlı izole taslak ve `/mcp` `/skill` chip'leri, akıllı kaydırma, önbellek token alt bilgisi, sade `+` paneli ve `/` slash otomatik tamamlama.

## 7. Uygulama Mimarisi & v3.5.0 İyileştirmeleri

- **Gemini `thoughtSignature` & `providerCallId`:** `GeminiHistoryBuilder`, imzayı `part` düzeyinde `functionCall` ile kardeş olarak geri gönderir ve sentetik ID üretip `functionResponse.id`'ye yazmaz.
- **GLM / Boş Yanıt Kurtarma:** `OpenAiProtocol` boş `reasoning_content` gölgelemesini ve `reasoning_details` okumasını düzeltir; `ThinkTagSplitter` kapanmamış `<think>` içeriğini metin olarak kurtarır; `AgentLoop` 1 otomatik araçsız/düşünmesiz kurtarma turu çalıştırır ve hâlâ boşsa `isError = true` kaydeder.
- **Token Bütçesi & Birleşik `activate_capability`:** Merkezi `AgentBudgetConfig` (`6.000`/`18.000`/`4` web/`180` özet), GitHub `start_line`/`end_line`, çift MCP listesi kaldırılmış `StaticPromptBuilder`, `800` karakter Skill sınırı, salt `/komut` yönlendirmesi ve tek `activate_capability(type, id)` meta-aracı.

## 8. Gelecek Yol Haritası (Henüz Uygulanmayanlar)

- Alt giriş çubuğunda sesle dikte (**mikrofon butonu**).
- Ayarlar ekranında kullanıcı kontrollü **yazı boyutu ayarı**.
- Yan menüde tarih gruplu sohbet başlıkları (**Bugün / Önceki 7 Gün**).
- Modeller ekranında **favori model sabitleme**.
- Gerçek cihaz üzerinde TalkBack, 1.5x font ölçeği ve döndürme/ağ-kesintisi otomasyon testleri.
