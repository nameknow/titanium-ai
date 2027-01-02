package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

enum class ApiKeyLoadState {
    Loading,
    Missing,
    Ready
}

private data class StarterPrompt(
    val title: String,
    val prompt: String,
    val icon: ImageVector
)

private val StarterPrompts = listOf(
    StarterPrompt(
        title = "Eleştirel İnceleme",
        prompt = "Aşağıdaki fikri veya planı eleştirel gözle incele; gizli varsayımları, zayıf noktaları ve kör noktaları açıkça ortaya koy:\n",
        icon = Icons.AutoMirrored.Outlined.FactCheck
    ),
    StarterPrompt(
        title = "Mimari Tasarım",
        prompt = "Bu sistem veya ürün için temel bileşenleri, veri akışını, ödünleşimleri ve riskleri kapsayan bir mimari tasarım çıkar:\n",
        icon = Icons.Outlined.AccountTree
    ),
    StarterPrompt(
        title = "İş Parçalama",
        prompt = "Aşağıdaki hedefi öncelikli fazlara, net teslimatlara ve ölçülebilir doğrulama adımlarına böl:\n",
        icon = Icons.Outlined.Checklist
    ),
    StarterPrompt(
        title = "Derin Araştırma",
        prompt = "Şu konuyu güncel ve birincil kaynaklarla karşılaştırmalı olarak araştır, kanıtları ve sonuçları özetle:\n",
        icon = Icons.Outlined.TravelExplore
    )
)

@Composable
fun ChatEmptyState(
    apiKeyState: ApiKeyLoadState,
    onNavigateToApi: () -> Unit,
    onSelectPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTitaniumPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        TitaniumMark(size = 42.dp, tint = palette.accent)
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Nasıl yardımcı olabilirim?",
            style = MaterialTheme.typography.headlineSmall,
            color = palette.onBackground,
            textAlign = TextAlign.Center
        )

        when (apiKeyState) {
            ApiKeyLoadState.Loading -> Unit
            ApiKeyLoadState.Missing -> {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Sohbete başlamak için bir AI sağlayıcısının API anahtarını ekleyin veya yerel Ollama adresini tanımlayın. Anahtarlarınız cihazda şifrelenir.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onNavigateToApi,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primaryAction,
                        contentColor = palette.onPrimaryAction
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("API Anahtarı Ekle")
                }
            }
            ApiKeyLoadState.Ready -> {
                Spacer(modifier = Modifier.height(20.dp))
                val shape = RoundedCornerShape(14.dp)
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    StarterPrompts.forEach { starter ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(shape)
                                .background(palette.surfaceContainer)
                                .titaniumCardBorder(palette, shape)
                                .semantics { role = Role.Button }
                                .clickable { onSelectPrompt(starter.prompt) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = starter.icon,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = starter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
