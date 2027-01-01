package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

private data class DocSection(
    val title: String,
    val summary: String,
    val bullets: List<String>
)

private val TitaniumDocs = listOf(
    DocSection(
        title = "Sohbet, Taslak İzolasyonu ve + Kontrol Paneli",
        summary = "Üst çubuktaki model hapı veya alt çubuktaki + düğmesiyle model, düşünme ve ekleri tek yerden yönetin.",
        bullets = listOf(
            "Oturumlar Arası Taslak İzolasyonu: Her sohbet kendi taslak metin ve dosya eklerini bağımsız saklar; bir sohbete eklenen dosya başka sohbete taşınmaz.",
            "Akıllı Kaydırma ve Boş Ekran: Geçmiş okurken otomatik kaydırma zorlamaz; anahtar yokken doğrudan API kurulumu, anahtar varken örnek istem çipleri sunulur.",
            "Bileşik Model Seçimi ve Arama: Modeller ekranı ve + panelinde model adı, kimlik veya sağlayıcıya göre arama yapabilir, bağlam penceresi ve Vision/Akıl Yürütme etiketlerini görebilirsiniz.",
            "Vision Kontrolü: Görsel desteklemeyen model seçiliyken Görsel ve Kamera kutuları devre dışı bırakılır."
        )
    ),
    DocSection(
        title = "Çekmece Yönetimi, Onaylı Silme ve Geri Alma",
        summary = "Sohbet geçmişinizi güvenle düzenleyin; yıkıcı işlemler yanlışlıkla tek dokunuşla tetiklenmez.",
        bullets = listOf(
            "Sabitleme ve Yeniden Adlandırma: Sohbet satırındaki menüden veya uzun basarak sohbeti sabitleyebilir, yeniden adlandırabilir veya silebilirsiniz.",
            "Onay ve 5 Saniye Geri Al: Sohbet silmede onay diyalogu açılır ve ardından 5 saniyelik Geri Al bildirimi gösterilir; mesaj, model, MCP ve Skill silme işlemleri de onaylıdır.",
            "FTS5 Arama: Çekmecedeki arama alanı 250 ms debounce ve klavye uyumuyla çalışır, sonuç sayısını gösterir."
        )
    ),
    DocSection(
        title = "Anında İptal, Kesilme Koruması ve Bağlam Yönetimi",
        summary = "Durdur'a basıldığında ağ akışı anında kesilir; uzunluk veya bağlantı kesintilerinde tek dokunuşla devam edilir.",
        bullets = listOf(
            "max_tokens veya ağ kesintisi durumunda biriken yanıt korunur ve altında 48dp erişilebilir Devam et / Yeniden dene düğmeleri sunulur.",
            "Çok adımlı ajan turlarında tüm adımların toplam giriş/çıkış token sayısı hesaplanır.",
            "Bağlam bütçesi dolduğunda eski mesajlar sıkıştırılır ve 'Önceki N mesaj özetlendi' bilgisi gösterilir."
        )
    ),
    DocSection(
        title = "MCP Güven Onayı, Otomatik Keşif ve Skills",
        summary = "Harici araç çağrıları şeffaf özet, kaydırılabilir parametre önizlemesi ve çift kademeli güven onayıyla korunur.",
        bullets = listOf(
            "Araç Onay Paneli: Sunucu ve araç adını sade dille açıklar; 'Bu sunucuya güven' seçeneği ikinci bir onay diyaloguyla korunur.",
            "URL Doğrulama ve Otomatik Keşif: Özel MCP adreslerinde dış ağda yalnızca https:// kabul edilir; katalogdan eklenen sunucular otomatik keşfe geçer.",
            "Skills Sekmesi: Uzun talimatlar 2 satırla özetlenir, karta dokununca tam metin açılır."
        )
    ),
    DocSection(
        title = "BYOK Güvenliği, Doğrulama ve Dışa Aktarma",
        summary = "Tüm anahtarlar cihazda şifreli kalır; hassas ekranlarda ekran görüntüsü koruması aktiftir.",
        bullets = listOf(
            "API anahtarları, GitHub PAT, Brave/Tavily ve MCP token'ları Android Keystore (AES-256-GCM) ile arka planda (UI dışı thread) işlenir.",
            "FLAG_SECURE koruması API ekranında, Kurulum Rehberinde ve MCP Bearer token düzenleyicileri açıkken etkindir.",
            "GitHub PAT ve Brave/Tavily anahtarları API ekranından doğrudan test edilebilir; dışa aktarma yalnızca metin sohbetlerini ve ek dosya adlarını içerir."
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
                        .then(
                            if (!palette.isDark) Modifier.border(1.dp, palette.outlineVariant, shape)
                            else Modifier
                        )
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
