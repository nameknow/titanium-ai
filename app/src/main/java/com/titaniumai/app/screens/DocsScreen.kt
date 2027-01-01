package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.titaniumai.app.BuildConfig
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

private data class DocSection(
    val title: String,
    val summary: String,
    val bullets: List<String>
)

private val TitaniumDocs = listOf(
    DocSection(
        title = "Modeller Konseyi (Orkestra Sistemi)",
        summary = "Farklı modelleri rollere atayarak kendi çok-modelli ajan ekibinizi kurabilirsiniz.",
        bullets = listOf(
            "Roller: Yönlendirici / Hızlı Ajan, Araştırmacı Ajan, Uzman Ajan, Baş Sentezci ve isteğe bağlı Eleştirmen / Doğrulayıcı.",
            "Akıllı Yönlendirme: Basit soruları tek hızlı model çağrısıyla, araştırma/fiyat sorularını en fazla 2 çağrıyla, kod/analiz işlerini uzman hattıyla çözer.",
            "Paralel Konsey: Atanan uzmanlar paralel görüş üretir; Baş Sentezci çelişkileri belirtip tek yanıtı akışla yazar. Alt ajan hatasında sistem yedek modele düşer.",
            "Veritabanı v7: Orkestralar councils tablosunda saklanır; aktif orkestra silindiğinde varsayılan tekil modele geri dönülür."
        )
    ),
    DocSection(
        title = "Zero-Waste Akıllı Araştırma (Hızlı / Derin)",
        summary = "Daha az token ve çağrı ile daha güncel, yüksek sinyalli sonuçlar üretilir.",
        bullets = listOf(
            "Kapalı | Hızlı | Derin Seçici: '+' kontrol panelinde tek dokunuşla web arama modu değiştirilir.",
            "Hızlı Mod (SearchFirstRunner): 0 LLM tokenıyla 1–2 paralel arama yapılır; EvidencePacker en iyi 5 kanıtı [1]..[N] olarak paketler ve model tam 1 çağrıda yanıtlar.",
            "Yerel Yeniden Sıralama: Fiyat/mağaza sorgularında canlı TL fiyatları öne alınır, eski lansman haberleri ve 6+ ay eski sonuçlar alta itilir; en iyi 2 kaynak [1] ve [N] uçlarına konur.",
            "Derin Mod & Doğrusal Bellek: Derin modda web_search + web_read_page araçları etkindir; ToolTurnCompactor eski 500+ karakterlik araç çıktılarını ~320 karakterlik özete sıkıştırır."
        )
    ),
    DocSection(
        title = "Tıklanabilir [1] Atıflar, Markdown ve Duyarlı Tablolar",
        summary = "İç içe biçimlendirme, kaynak atıfları ve tablolar mobil ekrana tam uyum sağlar.",
        bullets = listOf(
            "Özyinelemeli Inline Ayrıştırıcı: Kalın, italik ve üstü çizili metinler içindeki bağlantılar, kodlar ve [1] atıfları kayıpsız ayrıştırılır.",
            "Tıklanabilir [1] Rozetleri: TraceStep (veya eski search_trace) kaynaklarıyla eşleşen [1], [2] atıfları doğrudan ilgili kaynağı tarayıcıda açar.",
            "Duyarlı Tablolar: 2–3 sütunlu tablolar esnek sütun genişliğiyle kesilmeden sığar; 4+ sütunda yatay kaydırma ve 'Kaydır' ipucu gösterilir."
        )
    ),
    DocSection(
        title = "Stabilizasyon, Durum Makinesi ve Token Bütçesi",
        summary = "Araç ve düşünme durumları tek akışta tutarlı ve güvenilir yönetilir.",
        bullets = listOf(
            "SYNTHESIZING Fazı: Araçlar bittikten sonra ilk yanıt metni gelene kadar 'Yanıt hazırlanıyor...' gösterilir; kaynak sayacı yalnızca gerçek URL/kaynakları sayar.",
            "Kilitler ve Geri Uyumluluk: CapabilityActivator sunucu bazlı Mutex ve hata izolasyonu kullanır; eski v5 search_trace kayıtları TraceStep çipleriyle açılır.",
            "Bildirim ve Bütçe: Model değişiminde TURN bildirimleri ChatController içinde temizlenir; tek araç çıktısı 6.000, tur toplamı 18.000 karakterle sınırlıdır."
        )
    ),
    DocSection(
        title = "BYOK Güvenliği, Protokol ve Dışa Aktarma",
        summary = "Tüm anahtarlar cihazda şifreli saklanır; protokol kurtarma ve yedekleme korunur.",
        bullets = listOf(
            "Gemini thoughtSignature kardeş yerleşimi, GLM/kapanmayan <think> kurtarma, Prompt Caching ve bağımsız 5 saniye Geri Al zamanlayıcısı etkindir.",
            "Android Keystore (AES-256-GCM) ve FLAG_SECURE koruması API, Kurulum Rehberi ve MCP token düzenleyicilerinde aktiftir.",
            "Gemini istekleri x-goog-api-key başlığı kullanır; McpUrlValidator dış ağda yalnızca https:// kabul eder."
        )
    )
)

@Composable
fun DocsScreen(onOpenDrawer: () -> Unit) {
    val palette = LocalTitaniumPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Menu, contentDescription = "Menü", tint = palette.onBackground)
            }
            Text(
                text = "Docs",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text(
                    text = "Titanium AI v${BuildConfig.VERSION_NAME} Kullanım Rehberi",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Modeller Konseyi, Hızlı/Derin web araması, tıklanabilir atıflar, güvenlik ve token optimizasyonu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }

            items(TitaniumDocs, key = { it.title }) { section ->
                val shape = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(palette.surfaceContainer)
                        .titaniumCardBorder(palette, shape)
                        .padding(16.dp)
                ) {
                    Text(section.title, style = MaterialTheme.typography.titleMedium, color = palette.onBackground)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(section.summary, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    section.bullets.forEach { bullet ->
                        Text(
                            text = "• $bullet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onBackground,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
