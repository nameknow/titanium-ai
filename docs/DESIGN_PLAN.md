# Titanium AI — Tasarım Planı (v4.0.0)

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
| `surfaceContainer` | `#1E1E1C` | Alt giriş kapsülü, yan menü zemini, tablo/kart yüzeyi |
| `surfaceContainerHigh` | `#262624` | Kullanıcı mesaj balonu, seçili öğe, kaynak çipi |
| `codeSurface` | `#1A1A18` | Markdown kod bloğu zemini |
| `onBackground` | `#ECEBE6` | Ana metin ve başlıklar |
| `onSurfaceVariant` | `#9E9C94` | İkincil metin, `Düşünüyor... >` / `Yanıt hazırlanıyor... >` durumu |
| `outlineVariant` | `#2C2B28` | İnce `1dp` ayırıcı |
| `primaryAction` | `#ECEBE6` | Gönder butonu zemini (`#141413` ikon) |

### Açık Tema — Sıcak Kâğıt
| Rol | Hex | Kullanım |
| :--- | :--- | :--- |
| `background` | `#FAF8F5` | Ana tuval ve sohbet zemini |
| `surfaceContainer` | `#FFFFFF` | Kart yüzeyleri, tablolar, yüzen alt giriş kapsülü, yan menü (`titaniumCardBorder` `1dp` kenarlıklı) |
| `surfaceContainerHigh` | `#EFECE6` | Kullanıcı mesaj balonu, seçili öğe, kaynak çipi |
| `codeSurface` | `#F3EFE8` | Markdown kod bloğu zemini |
| `onBackground` | `#1A1917` | Ana metin ve başlıklar |
| `onSurfaceVariant` | `#6F6C65` | İkincil metin, durum satırları |
| `outlineVariant` | `#E6E2D8` | İnce `1dp` kenarlık ve ayırıcı |
| `primaryAction` | `#1A1917` | Gönder butonu zemini (`#FAF8F5` ikon) |

## 3. Tipografi, Markdown, `[1]` Atıflar ve Duyarlı Tablolar

- **Ölçek:** `headlineSmall` (`22sp/29sp`), `titleLarge` (`19sp/26sp`), `titleMedium` (`16sp/22sp`), `bodyLarge` (`16sp/24sp`), `bodyMedium` (`14sp/20sp`), `bodySmall` (`12sp/16sp`), `labelMedium` (`12sp/16sp`), `labelSmall` (`11sp/14sp`). Açık temada isteğe bağlı editöryal serif başlıklar.
- **Özyinelemeli inline ayrıştırıcı:** `MarkdownParser` kalın (`**`), italik (`*`) ve üstü çizili (`~~`) blokların içini özyinelemeli ayrıştırır; vurgu içindeki `[Başlık](URL)`, `` `kod` `` ve `[1]` atıfları kayıpsız ve tıklanabilir çalışır.
- **Tıklanabilir `[1]` rozetleri:** `MarkdownText`, mesajın `traceSteps` (veya eski `searchTrace`) kaynak listesinden eşleşen `TraceSource` için kompakt vurgulu `[1]` bağlantısı çizer.
- **Duyarlı tablolar (`TableView`):** Yuvarlatılmış `surfaceContainer` + `titaniumCardBorder` konteyner; `<= 3` sütunlarda esnek `weight` + `softWrap` (yatay kesilme yok), `4+` sütunlarda yatay kaydırma + sağ üst `"Kaydır"` vektör ipucu.
- **Sıfır `IntrinsicSize`:** Alıntı (`>`) sol çizgisi `Modifier.drawBehind { drawLine(...) }` ile çizilir.

## 4. Birleşik Durum Makinesi & Yapısal `TraceStep` Çipleri

- **`ProcessPhaseResolver` önceliği:** `IDLE` -> `THINKING` -> `SEARCHING` (`inFlightToolCount > 0`) -> **`SYNTHESIZING`** (`hasAnyToolTrace`, etiket `"Yanıt hazırlanıyor..."`) -> `RESPONDING`.
- **Geri uyumluluk:** Eski SQLite v5 `search_trace` Markdown kayıtları `TraceStepCodec.fromLegacyMarkdown(...)` ile yapısal `TraceStep` + `SourceChip` satırlarına dönüştürülerek açılır.
- **Konsey adımları:** `TraceStepType.COUNCIL`, `Icons.Outlined.Hub` ikonuyla her ajan rolünün ve modelinin canlı durumunu gösterir.

## 5. Sol Yan Menü & Modeller Konseyi (`Orkestra (Ad)`)

```text
+-------------------------------+
|  [T] Titanium AI         [+]  |  <- Üst başlık + Yeni Sohbet
+-------------------------------+
|  SAYFALAR (kaydırılabilir)    |
|  • Modeller                   |
|  • Modeller Konseyi           |
|  • API                        |
|  • MCP & Skills               |
|  • Docs                       |
|  • Ayarlar                    |
+-------------------------------+  <- İnce 1dp yatay ayırıcı
|  SOHBETLER                    |
|  [Sohbetlerde ara...]         |  <- 250ms debounce + FTS5 + sonuç sayısı
|  • Sabitlenmiş / Son sohbetler|
+-------------------------------+
```

- **`CouncilScreen`:** Kayıtlı ekipleri `Orkestra (<Ad>)` başlığı, strateji rozeti, rol başına `BrandIcon` satırları ve `48dp` Kullan / Düzenle / Sil aksiyonlarıyla listeler; boş durumda `"Hazır Şablonla Başla"` 3 hazır ekip ekler.
- **`CouncilEditorSheet`:** Ekip adı canlı önizlemesi, `Akıllı Yönlendirme` / `Paralel Konsey` seçici, 4 ana rol + opsiyonel `Eleştirmen / Doğrulayıcı` anahtarı ve arama destekli `ModelPickerInsideSheet` (açıkken `scrollable = false`).
- **Üst bar & model seçici:** Aktif seçim `COUNCIL:<id>` iken üst hapta ve `+` panelinde `Icons.Outlined.Hub` + `Orkestra (<Ad>)` gösterilir; `ModelPickerInsideSheet` üstte orkestraları, altta tekil modelleri listeler.

## 6. Zero-Waste Araştırma & Çok-Modelli Yürütme (v4.0.0)

- **`Kapalı | Hızlı | Derin` Web Araması:** `+` kontrol panelinde 3'lü `TitaniumSegmentedRow` seçici. `Hızlı` modda `SearchFirstRunner` 0 LLM tokenıyla 1–2 paralel arama yapar, `EvidencePacker` en iyi 5 kanıtı `[1]`..`[N]` (primacy/recency) olarak paketler ve model tam 1 çağrıda yanıtlar. `Derin` modda `web_search` + `web_read_page` araçları etkindir.
- **`ToolTurnCompactor`:** Çok adımlı turlarda son araç adımı tam kalır, eski 500+ karakterlik araç çıktıları yalnızca sonraki isteğin kopyasında ~320 karakterlik özete sıkıştırılır.
- **DB v7:** `councils` tablosu `ChatDatabase` (`DB_VERSION = 7`) içinde saklanır; aktif konsey silindiğinde varsayılan tekil modele geri düşülür.

## 7. Gelecek Yol Haritası (Henüz Uygulanmayanlar)

- Alt giriş çubuğunda sesle dikte (**mikrofon butonu**).
- Ayarlar ekranında kullanıcı kontrollü **yazı boyutu ayarı**.
- Yan menüde tarih gruplu sohbet başlıkları (**Bugün / Önceki 7 Gün**).
- Modeller ekranında **favori model sabitleme**.
- Gerçek cihaz üzerinde TalkBack, 1.5x font ölçeği ve döndürme/ağ-kesintisi otomasyon testleri.
