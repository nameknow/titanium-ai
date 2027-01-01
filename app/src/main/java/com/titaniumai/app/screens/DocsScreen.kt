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
        title = "Sağlayıcı Bazlı Efor, Akıl Yürütme ve Dürüst Durum",
        summary = "Her modelin gerçek akıl yürütme yeteneğine göre doğru istek parametresi gönderilir ve <think> blokları ayrıştırılır.",
        bullets = listOf(
            "Model Yetenek Katmanı: OpenRouter, Anthropic (adaptive ve legacy), Gemini 2.5/3/4, OpenAI, DeepSeek, Ollama, Groq ve özel uç noktalar için doğru efor eşlemesi yapılır.",
            "Otomatik Fallback: Reddedilen reasoning/cache parametresi 1 kez güvenle düşürülür ve oturum içinde önbelleklenir.",
            "Dürüst Durum Satırı: Araç/düşünme gelmeden yalnızca 'Yanıtlanıyor...' gösterilir; efor Kapalı iken model zorunlu düşünürse '(model varsayılanı)' notu eklenir."
        )
    ),
    DocSection(
        title = "Sade + Paneli, / Slash Komutları ve Hibrit Lazy MCP",
        summary = "Gereksiz araç şemalarını göndermeden istediğiniz MCP sunucusuna ve Skill'e anında erişin.",
        bullets = listOf(
            "Sadeleşen + Paneli: Ekler, Model, Efor (modele duyarlı) ve Web Araması tek yerde toplanır; MCP ve Skill'ler kendi ekranlarında yönetilir.",
            "/ Slash Seçici ve Chipler: Composer'da '/' yazdığınızda aktif MCP ve Skill'ler filtrelenir ve seçilenler oturum bazlı chip olarak eklenir.",
            "Hibrit Lazy MCP ve Tek Çağrı Skill: Basit sohbetlerde MCP şeması yüklenmez; model gerekirse 'activate_mcp_server' çağırır. Skill talimatları ekstra tur açmadan yalnızca ilgili turun bağlamına eklenir."
        )
    ),
    DocSection(
        title = "Prompt Caching, Bağlam Koruması ve Token Sayacı",
        summary = "Statik sistem promptu sabit kalır, geçici bağlamlar yalnızca son kullanıcı mesajına iliştirilir.",
        bullets = listOf(
            "Çoklu Sağlayıcı Caching: Anthropic ve OpenRouter Claude/Gemini için ephemeral cache_control, OpenAI için prompt_cache_key, DeepSeek ve Gemini için önbellek token okuması desteklenir.",
            "Önbellek Göstergesi: Sağlayıcı önbellek isabeti bildirdiğinde yanıt altında 'giriş (önbellek) · çıkış token' olarak gösterilir.",
            "Kontrollü Paralel Ajan: Adım, çağrı, sunucu, ardışık hata ve çıktı kırpma bütçeleri korunur; bağımsız salt-okunur araçlar en fazla 3 eşzamanlı yürütülür."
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
