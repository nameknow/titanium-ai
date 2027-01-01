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
        title = "Protokol Güvenilirliği, Gemini İmza ve Boş Yanıt Kurtarma",
        summary = "Araç çağrısı imzaları ve kapanmayan düşünme akışları kayıpsız yönetilir.",
        bullets = listOf(
            "Gemini İmza Round-Trip: Gemini 3/3.5/4 tool çağrılarındaki thoughtSignature alanı part düzeyinde functionCall ile kardeş olarak geri gönderilir; sahte ID functionResponse içine yazılmaz.",
            "GLM / OpenRouter Kurtarma: Boş reasoning_content alanı reasoning bilgisini gölgelemez; reasoning_details okunur. Kapanmayan <think> bloğu metin olarak kurtarılır ve boş yanıt için 1 otomatik araçsız kurtarma turu çalışır.",
            "Bağımsız Fallback ve Anthropic Bütçesi: stream_options, cache ve reasoning fallback sayaçları ayrıdır; extended thinking açıkken max_tokens en az max(budget + 8192, 12288) olarak ayarlanır."
        )
    ),
    DocSection(
        title = "Birleşik Durum Makinesi, TraceStep Çipleri ve Bildirimler",
        summary = "Araç ve düşünme adımları sade, tek satırlı yapısal iz ve kaynak çipleriyle gösterilir.",
        bullets = listOf(
            "Birleşik Faz Akışı: Düşünme açık veya aktifken araç adımları tek 'Düşünüyor... >' panelinde toplanır; düşünme kapalıyken 'Araştırılıyor... >' görünür. Araç bitince erken 'Yanıtlanıyor...' geçişi yapılmaz.",
            "Yapısal TraceStep ve DB v6: Ham URL listesi yerine 14dp Material ikon, 1 satır özet ve 48dp dokunma alanlı yatay kaynak çipleri çizilir. Eski v5 search_trace kayıtları geri uyumlu okunur.",
            "Kapsamlı Bildirimler: Fallback uyarısı WARNING/TURN olarak gösterilir; yeni tur veya model değişiminde TURN bildirimleri temizlenir, INFO bildirimleri 6 saniye sonra kapanır."
        )
    ),
    DocSection(
        title = "Token Bütçesi, Prompt Caching ve activate_capability",
        summary = "Tek merkezi bütçe ve tekrarsız prompt yapısı her turda token kullanımını düşürür.",
        bullets = listOf(
            "Merkezi Bütçe: Tek araç çıktısı 6.000, tur toplamı 18.000 karakterle sınırlıdır. Web araması benzersiz domainlerden en fazla 4 sonuç (180 karakter özet) döndürür; GitHub dosya okuması start_line/end_line destekler.",
            "Birleşik activate_capability: Yüklenmemiş aktif MCP sunucuları ve Skill'ler tek deterministik katalogda sunulur; hiçbiri yoksa 0 token gönderilir. Skill gövdesi 800 karakterle sınırlanır.",
            "Prompt Caching ve Paralel Ajan: Statik sistem promptunda çift MCP listesi ve dinamik bağlamda tekrarlı web paragrafı bulunmaz; bağımsız salt-okunur araçlar en fazla 3 eşzamanlı yürütülür."
        )
    ),
    DocSection(
        title = "Çekmece Yönetimi, Bağımsız Geri Al ve Taslak İzolasyonu",
        summary = "Sohbet geçmişinizi güvenle yönetin; başka bildirime geçseniz bile Geri Al süresi bozulmaz.",
        bullets = listOf(
            "Bağımsız 5 Saniye Undo: Kopyalama veya bilgi bildirimi bekleyen sohbet silmesini erken kalıcılaştırmaz; başka sohbete geçtiyseniz geri yükleme aktif ekranı değiştirmez ve taslağı korur.",
            "FTS5 Arama ve Menüler: 250 ms debounce arama, sabitlenmiş sohbet sıralaması, görünür 48dp taşma menüsü ve boş ad doğrulaması bulunur.",
            "Hızlı ve Güvenli Başlangıç: API anahtarı kontrolü arka planda yüklenir; üretim sürerken mesaj silme uyarıyla engellenir."
        )
    ),
    DocSection(
        title = "BYOK Güvenliği, MCP Onayı ve Dışa Aktarma",
        summary = "Tüm anahtarlar cihazda şifreli saklanır; dış ağ MCP bağlantıları TLS ile korunur.",
        bullets = listOf(
            "Android Keystore (AES-256-GCM) ve FLAG_SECURE koruması API, Kurulum Rehberi ve MCP token düzenleyicilerinde etkindir.",
            "McpUrlValidator dış ağda yalnızca https:// kabul eder; yerel ağda .local (mDNS) veya https:// kullanılması önerilir.",
            "GitHub PAT ve Brave/Tavily testleri dostça Türkçe hata mesajları döndürür; dışa aktarma yalnızca metin sohbetlerini ve ek dosya adlarını içerir."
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
                    text = "Taslak izolasyonu, onaylı yönetim, MCP güven politikası, arama API'leri ve güvenlik özeti.",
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
