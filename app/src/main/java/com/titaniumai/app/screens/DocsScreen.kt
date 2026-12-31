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
            "Model Seçimi: OpenRouter, Gemini, Anthropic, OpenAI, DeepSeek, xAI, Groq, Mistral, Perplexity, Together, Fireworks, Ollama ve özel sağlayıcılar arasında geçiş.",
            "Efor (Reasoning Effort): Kapalı, Düşük, Orta ve Yüksek seviyeleriyle akıl yürütme bütçesini belirler.",
            "Güvenli Ek İşleme: Görseller en uzun kenar 1536 px ve %85 JPEG olarak küçültülür; 5 MB üzeri ve PDF/ZIP/ikili dosyalar açık uyarı ile reddedilir.",
            "Vision Kontrolü: Görsel desteklemeyen bir model seçiliyken görsel ekleme/gönderme engellenir."
        )
    ),
    DocSection(
        title = "Kısmi Yanıt Koruması ve Bağlam Yönetimi",
        summary = "Ağ kesintilerinde biriken yanıt kaybolmaz; uzun sohbetlerde bağlam penceresi otomatik korunur.",
        bullets = listOf(
            "Streaming kesildiğinde mevcut metin korunur ve altında Devam et | Yeniden dene aksiyonları görünür.",
            "Bağlam kullanımınız model sınırının %80'ini aştığında eski mesajlar sıkıştırılarak kısa bağlam özeti eklenir.",
            "Yanıtların altında sağlanan gerçek giriş/çıkış token sayıları gösterilir."
        )
    ),
    DocSection(
        title = "Gerçek Tool-Calling: Web Araması ve GitHub Repo İnceleme",
        summary = "Modeller çok adımlı ajan döngüsüyle (maks. 6 adım) web ve GitHub araçlarını doğrudan çağırır.",
        bullets = listOf(
            "Sohbete https://github.com/kullanici/repo yapıştırdığınızda model github_repo_tree ile dosya ağacını görür, ardından incelemek istediği dosyaları github_read_file ile seçip okur (40.000 karakter bütçesi).",
            "Web Araması açıkken model web_search aracını çağırır; Araştırılıyor... > satırında tıklanabilir kaynak URL'leri listelenir.",
            "Özel (private) GitHub repoları için API sayfasına şifreli GitHub PAT eklemeniz yeterlidir."
        )
    ),
    DocSection(
        title = "Gerçek Streamable HTTP MCP (JSON-RPC 2.0) ve Skills",
        summary = "Eklediğiniz MCP sunucularına gerçek initialize, tools/list ve tools/call istekleri gönderilir.",
        bullets = listOf(
            "Ekli MCP sekmesinden isteğe bağlı şifreli Bearer Token girip Bağlan & Araçları Keşfet ile sunucunun araç sayısını doğrulayabilirsiniz.",
            "Keşfedilen araçlar sohbet sırasında modelin gerçek tool şemasına eklenir ve çağrıldığında canlı yürütülür.",
            "Skills sekmesinden İlk İlkeler, Eleştirel Analiz ve kendi özel talimatlarınızı açıp kapatabilirsiniz."
        )
    ),
    DocSection(
        title = "BYOK Güvenliği, FTS5 Arama ve Dışa Aktarma",
        summary = "Tüm anahtarlar cihazınızda kalır; sohbetleriniz tam metin aranabilir ve dışa aktarılabilir.",
        bullets = listOf(
            "API anahtarları, GitHub PAT ve MCP token'ları Android Keystore (AES-256-GCM) ile şifrelenir; uygulama yedeklemesi (allowBackup) kapalıdır.",
            "Genel internette HTTPS zorunludur; yerel ağdaki Ollama sunucuları için API ekranında canlı bağlantı testi sunulur.",
            "Sol çekmecedeki arama çubuğu FTS5 ile hem başlık hem mesaj içeriklerinde arama yapar; Ayarlar ekranından sohbetleri Markdown veya JSON olarak dışa aktarabilirsiniz."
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
                    text = "Titanium AI v3 Kullanım Rehberi",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Uygulamadaki gerçek araç çekirdeği, MCP JSON-RPC 2.0 istemcisi, güvenlik ve bağlam yönetimi özeti.",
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
