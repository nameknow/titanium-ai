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
        title = "Sohbet & + Kontrol Paneli",
        summary = "Tüm model, düşünme ve ek ayarları sohbet kutusunun solundaki + düğmesinde toplanır.",
        bullets = listOf(
            "Model Seçimi: Aralık 2026 güncel amiral gemisi, F/P ve ücretsiz modeller arasında tek dokunuşla geçiş.",
            "Efor (Reasoning Effort): Kapalı, Düşük, Orta ve Yüksek seviyeleriyle modelin düşünme derinliğini ayarlar.",
            "Web Araması: Açıkken model yanıt üretmeden önce canlı web kaynaklarını tarar.",
            "Görsel, Kamera ve Dosya: Fotoğraf veya metin/kod dosyalarını doğrudan sohbete ekler."
        )
    ),
    DocSection(
        title = "Düşünüyor... > ve Araştırılıyor... > Akışı",
        summary = "Modelin düşünme ve araştırma süreçleri ayrı bir kutucuk olmadan akış içi sade satır olarak görünür.",
        bullets = listOf(
            "Satıra dokunarak modelin ham akıl yürütme adımlarını veya taradığı kaynak/dosya listesini açıp kapatabilirsiniz.",
            "Yanıt tamamlandığında süre ve kaynak sayısı satır başlığında özetlenir."
        )
    ),
    DocSection(
        title = "Derin Mantık, Eleştiri ve GitHub Repo İnceleme",
        summary = "Titanium AI yalnızca sohbet etmez; fikirleri İlk İlkeler ve Pre-Mortem ile test eder, GitHub repolarını doğrudan okur.",
        bullets = listOf(
            "Sohbete bir https://github.com/kullanici/repo adresi yapıştırdığınızda uygulama otomatik olarak Araştırılıyor... > fazına geçer.",
            "Reponun dosya ağacı, README ve kritik kaynak dosyaları okunarak mimari, güvenlik ve kod eleştirisi yapılır.",
            "Kendi özel (private) repolarınız için API ekranındaki GitHub Repo Token alanına PAT eklemeniz yeterlidir."
        )
    ),
    DocSection(
        title = "MCP Katalog, Ekli MCP ve Skills",
        summary = "Üç sekmeli yapı sayesinde hazır araçları ve düşünme becerilerini anında yönetebilirsiniz.",
        bullets = listOf(
            "MCP Katalog: GitHub, Context7, DeepWiki, Firecrawl, Cloudflare, Sentry, Notion, Linear, Supabase, Tavily, Exa, Canva ve Stripe tek tıkla eklenir.",
            "Ekli MCP: Kurduğunuz sunucuları tek tek açıp kapatabilir veya silebilirsiniz.",
            "Skills: İlk İlkeler, Eleştirel Analiz & Olasılık ve GitHub Repo Eleştirisi gibi hazır becerileri veya kendi özel talimatlarınızı yönetirsiniz."
        )
    ),
    DocSection(
        title = "Çoklu Sağlayıcı ve BYOK Güvenliği",
        summary = "OpenRouter, Gemini, Anthropic, OpenAI, DeepSeek, xAI, Groq, Mistral, Perplexity, Together, Fireworks, Ollama ve özel sağlayıcılar desteklenir.",
        bullets = listOf(
            "Tüm API anahtarları ve GitHub token'ı cihazınızda Android Keystore (AES-256-GCM) ile şifrelenir.",
            "Modeller ekranının sağ üstündeki senkronizasyon ikonuyla sağlayıcınızın güncel /models listesini doğrudan çekebilirsiniz."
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
            IconButton(onClick = onOpenDrawer) {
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
                    text = "Titanium AI v2 Kullanım Rehberi",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Uygulamadaki tüm ekranların, derin analiz becerilerinin ve GitHub repo inceleme altyapısının özeti.",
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
