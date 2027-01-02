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
        title = "Projeler, Sabit Bilgi Kartları ve Yerel Hafıza",
        summary = "4 katmanlı prompt-cache dostu bağlam motoruyla uzun soluklu düşünme ve mimari çalışmalar yürütün.",
        bullets = listOf(
            "Projeler: Her proje için özel talimat ve açılıp kapatılabilen sabit bilgi kartları tanımlayın; proje içinden yeni sohbet başlatın veya '+' menüsünden mevcut sohbete proje bağlayın.",
            "Şeffaf Yerel Hafıza: Çalışma Tarzı, Projeler ve İlkeler kategorilerindeki tercihlerinizi cihazda tutun; istediğiniz maddeyi tek dokunuşla açıp kapatın veya asistan yanıtlarından doğrudan ekleyin.",
            "Prompt-Cache Öneki: Sistem çekirdeği, proje katmanı ve hafıza katmanı deterministik sırada kalarak sağlayıcı önbellek isabetini yüksek tutar."
        )
    ),
    DocSection(
        title = "Bağlam Müfettişi, Oturum Sıkıştırma ve Dallandırma",
        summary = "Token bütçesini canlı izleyin, uzun sohbetleri karar kaybı olmadan sıkıştırın ve alternatif dallar açın.",
        bullets = listOf(
            "Bağlam Müfettişi: Üst çubuktaki analiz simgesinden Sistem, Proje, Hafıza, Özet ve Mesajlar katmanlarının Türkçe-duyarlı token dağılımını görün.",
            "Gerçek Oturum Sıkıştırma: Alınan kararları, kesin kısıtları, mimari varsayımları ve açık soruları koruyan yapılandırılmış özet üretir; hata durumunda mevcut geçmişe dokunmaz.",
            "Mesajdan Dallandırma: Herhangi bir mesajın menüsünden 'Buradan Dallandır' diyerek ana sohbeti bozmadan alternatif analiz yolları deneyin."
        )
    ),
    DocSection(
        title = "Pasif Web İzni, Arka Plan Üretimi ve Kayıpsız Düzenleme",
        summary = "Yalnızca gerektiğinde web araması yapılır; sohbet değiştirseniz bile uzun yanıtlar arka planda sürer.",
        bullets = listOf(
            "Pasif Web İzni: Web araması '+' menüsünde pasif bir izin olarak açıktır; normal sohbet ve analizlerde sıfır arama yapar, yalnızca canlı veri/doğrulama gerektiğinde devreye girer.",
            "Ölmeyen Arka Plan Üretimi: Başka sohbete geçtiğinizde üretim durmaz; yanıtlar ~800 ms aralıklarla SQLite'a artımlı yazılır ve ForegroundService ile korunur.",
            "Kayıpsız Düzenle & Yeniden Üret: Yeni akış ağdan gelmeye başlamadan eski mesajlar silinmez; 429 veya ağ hatasında önceki yanıt otomatik geri yüklenir."
        )
    ),
    DocSection(
        title = "Güvenlik, Veri Sızdırma Koruması ve Sticky API Havuzu",
        summary = "Özel veri koruması, Keystore AES-256-GCM şifreleme ve önbellek dostu anahtar devri.",
        bullets = listOf(
            "Kirli Bağlam (Taint) Koruması: Aynı turda GitHub veya MCP ile özel veri okunduğunda, dışarıya giden web_search / web_read_page çağrıları otomatik kullanıcı onayına düşer.",
            "Sticky API Havuzu: Çalışan anahtarda kalarak prompt önbelleğini korur; yalnızca 429/402/401/502/503 hatalarında sıradaki sağlıklı anahtara geçer.",
            "Yerel Ağ (Ollama) & Keystore: Public internette HTTPS zorunludur; yerel ağda .local/.lan/.ts.net adresleri desteklenir. Tüm anahtarlar Android Keystore ile şifrelenir."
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
                    text = "Projeler, yerel hafıza, bağlam müfettişi, sıkıştırma, dallandırma, pasif web izni ve veri sızdırma koruması.",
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
