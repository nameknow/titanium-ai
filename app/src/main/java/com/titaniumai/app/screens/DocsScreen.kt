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
        title = "Çoklu API Havuzu & Modele Özel API",
        summary = "Tek sağlayıcıya birden fazla anahtar ekleyin; limit dolunca sistem otomatik devir yapar.",
        bullets = listOf(
            "Otomatik Kota Devri: 429 (hız sınırı), 402 (kota), 401/403 (yetki) veya 503 hatalarında havuzdaki bir sonraki aktif anahtara anında geçilir; hatalı anahtar dinlenmeye alınır.",
            "Modele Özel API: API ekranındaki 'Modele Özel API' sekmesinden belirli bir modele özel API anahtarı, proxy Base URL veya protokol biçimi bağlayabilirsiniz.",
            "Tam Güvenlik: Tüm anahtarlar ve model bağlantıları Android Keystore (AES-256-GCM) ile şifrelenir; API ve ayar sayfalarında ekran görüntüsü koruması (FLAG_SECURE) açıktır."
        )
    ),
    DocSection(
        title = "Çok-Kategorili Modeller ve Görsel Üretimi",
        summary = "Sohbet ve görsel modellerini tek katalogda yönetin; doğrudan veya sohbetten aracılı görsel üretin.",
        bullets = listOf(
            "Sağlayıcı Desteği: Hugging Face Inference Providers (FLUX.1-schnell, SDXL), Cloudflare Workers AI, Gemini Imagen 3 ve OpenAI Images (gpt-image-1 / DALL-E 3).",
            "Sohbetten Aracılı Üretim (generate_image): Sohbet ederken görsel istediğinizde model, Modeller ekranında yıldızladığınız varsayılan görsel modelini çağırıp görseli sohbete ekler.",
            "Kaydet, Paylaş ve Tam Ekran: Üretilen her görsel tek dokunuşla tam ekran açılır, Pictures/TitaniumAI klasörüne kaydedilir veya paylaşılır."
        )
    ),
    DocSection(
        title = "Sohbet Kontrol Menüsü ve Genişletilmiş Sağlayıcılar",
        summary = "Tek dokunuşlu '+' panelinden model, akıl yürütme çabası ve web aramasını sade kartlarla yönetin.",
        bullets = listOf(
            "Çaba Kontrolü: Destekleyen modellerde Kapalı, Düşük, Orta (Önerilen) veya Yüksek akıl yürütme düzeyini alt sayfadan seçin.",
            "Web Araması Anahtarı: Tek anahtarla otonom web araması ve sayfa okuma araçlarını açıp kapatın; aktifken sohbet çubuğunda canlı rozet görünür.",
            "20 Sağlayıcı & 55+ Hazır Model: OpenRouter, Gemini, Anthropic, OpenAI, Kimi (Moonshot), DeepSeek, xAI, Groq, Mistral, NVIDIA NIM, Qwen, Z.AI, MiniMax ve daha fazlası doğrudan desteklenir."
        )
    ),
    DocSection(
        title = "Akıllı Web Araştırması, Atıflar ve Güvenlik Kilitleri",
        summary = "Hızlı/Derin web araması, çoklu [1, 2] atıflar ve SSRF/MCP korumaları tek akışta çalışır.",
        bullets = listOf(
            "Hızlı & Derin Arama: Hızlı mod tek LLM çağrısıyla kanıt paketler; GitHub reposu veya aktif MCP varken gereksiz web aramasını otomatik atlar.",
            "Çoklu Atıflar ve Tablolar: [1, 2, 3] birleşik atıfları ayrı tıklanabilir rozetler olarak açılır; tablolar kod içi dikey çizgileri (|) korur.",
            "Güvenlik & Bütçe: WebPageReader yerel/özel IP aralıklarını (SSRF) ve güvenli olmayan yönlendirmeleri engeller; ajan tur bütçesi 8 adım / 32.000 karakterle dengelenir."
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
                    text = "Çoklu API havuzları, 20 sağlayıcı, görsel üretimi, akıllı Çaba kontrolü ve güvenlik kilitleri.",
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
