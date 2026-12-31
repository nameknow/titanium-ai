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
import com.titaniumai.app.ui.LocalTitaniumPalette

private data class DocSection(
    val title: String,
    val summary: String,
    val bullets: List<String>
)

private val TitaniumDocs = listOf(
    DocSection(
        title = "Sohbet, Model Seçici & + Kontrol Paneli",
        summary = "Üst çubuktaki model hapı veya alt çubuktaki + düğmesiyle model, düşünme ve ekleri tek yerden yönetin.",
        bullets = listOf(
            "Bileşik Model Seçimi (provider:id): OpenRouter, Gemini, Anthropic, OpenAI, DeepSeek, xAI, Groq, Mistral, Perplexity, Together, Fireworks, Ollama ve özel sağlayıcılarda aynı model kimlikleri çakışmadan seçilir.",
            "Efor (Reasoning Effort): Kapalı, Düşük, Orta ve Yüksek seviyeleriyle akıl yürütme bütçesini belirler.",
            "Taslak ve Güvenli Ek İşleme: Gönderilmemiş ekler geçici önbellekte tutulur; görseller 1536 px / %85 JPEG'e küçültülür, 40.000 karakter sınırı aşıldığında uyarı gösterilir ve Ayarlar'dan geçmişte gönderilecek görsel sayısı seçilebilir.",
            "Vision Kontrolü: Görsel desteklemeyen bir model seçiliyken görsel ekleme/gönderme engellenir."
        )
    ),
    DocSection(
        title = "Anında İptal, Kesilme Koruması ve Bağlam Yönetimi",
        summary = "Durdur'a basıldığında ağ akışı anında kesilir; uzunluk veya bağlantı kesintilerinde tek dokunuşla devam edilir.",
        bullets = listOf(
            "max_tokens veya ağ kesintisi durumunda biriken yanıt korunur ve altında Devam et aksiyonu sunulur.",
            "Bağlam bütçesi dolduğunda eski mesajlar user/assistant sınırından sıkıştırılır, güvenilmeyen özet sistem prompt'undan ayrı aktarılır ve 'Önceki N mesaj özetlendi' olarak gösterilir.",
            "Çok adımlı ajan turlarında tüm adımların toplam giriş/çıkış token sayısı hesaplanır."
        )
    ),
    DocSection(
        title = "Tool-Calling: Web Araması (Brave/Tavily/DDG) & GitHub",
        summary = "Modeller döngü korumalı çok adımlı ajan çekirdeğiyle (maks. 6 adım) web ve GitHub araçlarını çağırır.",
        bullets = listOf(
            "API ekranından isteğe bağlı Brave Search veya Tavily API anahtarı ekleyebilir, Ayarlar'dan arama sağlayıcısını (Otomatik / Brave / Tavily / DuckDuckGo) seçebilirsiniz.",
            "Sohbete https://github.com/kullanici/repo yapıştırdığınızda model github_repo_tree ve github_read_file ile depoyu inceler; özel repolar için şifreli GitHub PAT desteklenir.",
            "Araştırılıyor... > satırında tıklanabilir kaynak URL'leri ve araç çalışma adımları özetlenir."
        )
    ),
    DocSection(
        title = "MCP Güven Politikası, Oturum Önbelleği ve Skills",
        summary = "Streamable HTTP MCP sunucuları sunucu bazlı güven politikası, oturum önbelleği ve 1 MB yanıt korumasıyla çalışır.",
        bullets = listOf(
            "Her MCP sunucusunda 'Her zaman sor' (varsayılan) veya 'Güvenilen' modu doğrudan kart üzerinden değiştirilebilir; onay bekleyen araçlarda İzin ver / Bu sunucuya güven / Reddet seçenekleri sunulur.",
            "initialize ve tools/list keşfi oturum boyunca önbelleklenir; değişiklik olduğunda sunucu kartından 'Araçları Yenile' ile güncellenebilir.",
            "Skills sekmesinden İlk İlkeler, Eleştirel Analiz ve kendi özel talimatlarınızı yönetebilirsiniz."
        )
    ),
    DocSection(
        title = "BYOK Güvenliği, FTS5 Arama ve Dışa Aktarma",
        summary = "Tüm anahtarlar cihazınızda şifreli kalır; API ekranı ekran görüntüsüne karşı korunur.",
        bullets = listOf(
            "API anahtarları, Brave/Tavily arama anahtarları, GitHub PAT ve MCP token'ları Android Keystore (AES-256-GCM) ile şifrelenir; API sayfası açıkken FLAG_SECURE etkindir.",
            "Gemini API anahtarları URL yerine x-goog-api-key başlığıyla gönderilir; Ollama için ham LAN IP girildiğinde cleartext güvenlik uyarısı gösterilir.",
            "Sol çekmecedeki arama çubuğu FTS5 ile tam metin arama yapar; sohbetler Markdown veya JSON olarak dışa aktarılabilir."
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
                    text = "Titanium AI v3.1 Kullanım Rehberi",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Ajan çekirdeği, MCP güven politikası ve oturum önbelleği, arama API'leri, bağlam ve güvenlik özeti.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }

            items(TitaniumDocs, key = { it.title }) { section ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceContainer)
                        .padding(16.dp)
                ) {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.onBackground
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = section.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )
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
