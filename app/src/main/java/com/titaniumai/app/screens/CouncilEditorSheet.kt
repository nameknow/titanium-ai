package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.BrandIcon
import com.titaniumai.app.components.ModelPickerInsideSheet
import com.titaniumai.app.components.TitaniumSegmentedRow
import com.titaniumai.app.components.TitaniumSheetActions
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.components.TitaniumTextField
import com.titaniumai.app.components.resolveModelBrand
import com.titaniumai.app.data.AgentCouncil
import com.titaniumai.app.data.CouncilStrategy
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

private enum class CouncilRoleSlot(val title: String, val hint: String) {
    ROUTER("Yönlendirici / Hızlı Ajan", "Basit sorular ve ilk eleme"),
    RESEARCHER("Araştırmacı Ajan", "Web, kaynak analizi ve veri toplama"),
    SPECIALIST("Uzman Ajan", "Kod, mimari ve derin analiz"),
    SYNTHESIZER("Baş Sentezci", "Nihai yanıtı yazan lider model"),
    CRITIC("Eleştirmen / Doğrulayıcı", "Hata, eksik ve risk kontrolü")
}

@Composable
fun CouncilEditorSheet(
    initial: AgentCouncil?,
    models: List<ModelSpec>,
    onDismiss: () -> Unit,
    onSave: (AgentCouncil) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val fallbackKey = remember(models) { models.firstOrNull()?.uniqueKey ?: DefaultCatalog.models.first().uniqueKey }
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var nameError by remember { mutableStateOf(false) }
    var strategy by remember(initial?.id) { mutableStateOf(initial?.strategy ?: CouncilStrategy.SMART_ROUTE) }
    var routerKey by remember(initial?.id) { mutableStateOf(initial?.routerModelKey ?: fallbackKey) }
    var researcherKey by remember(initial?.id) { mutableStateOf(initial?.researcherModelKey ?: fallbackKey) }
    var specialistKey by remember(initial?.id) { mutableStateOf(initial?.specialistModelKey ?: fallbackKey) }
    var synthesizerKey by remember(initial?.id) { mutableStateOf(initial?.synthesizerModelKey ?: fallbackKey) }
    var criticKey by remember(initial?.id) { mutableStateOf(initial?.criticModelKey?.takeIf { it.isNotBlank() } ?: fallbackKey) }
    var criticEnabled by remember(initial?.id) { mutableStateOf(initial?.criticEnabled ?: false) }
    var pickingRole by remember { mutableStateOf<CouncilRoleSlot?>(null) }

    fun keyFor(slot: CouncilRoleSlot): String = when (slot) {
        CouncilRoleSlot.ROUTER -> routerKey
        CouncilRoleSlot.RESEARCHER -> researcherKey
        CouncilRoleSlot.SPECIALIST -> specialistKey
        CouncilRoleSlot.SYNTHESIZER -> synthesizerKey
        CouncilRoleSlot.CRITIC -> criticKey
    }

    fun assignKey(slot: CouncilRoleSlot, newKey: String) {
        when (slot) {
            CouncilRoleSlot.ROUTER -> routerKey = newKey
            CouncilRoleSlot.RESEARCHER -> researcherKey = newKey
            CouncilRoleSlot.SPECIALIST -> specialistKey = newKey
            CouncilRoleSlot.SYNTHESIZER -> synthesizerKey = newKey
            CouncilRoleSlot.CRITIC -> criticKey = newKey
        }
    }

    val previewName = name.trim().ifBlank { "Yeni Ekip" }

    TitaniumSheetSurface(
        title = if (pickingRole != null) pickingRole!!.title else if (initial == null) "Yeni Orkestra" else "Orkestrayı Düzenle",
        subtitle = if (pickingRole != null) pickingRole!!.hint else "Önizleme: Orkestra ($previewName)",
        onDismiss = onDismiss,
        scrollable = pickingRole == null
    ) {
        val activeSlot = pickingRole
        if (activeSlot != null) {
            ModelPickerInsideSheet(
                models = models,
                activeModelKey = keyFor(activeSlot),
                onBack = { pickingRole = null },
                onSelect = { selected ->
                    assignKey(activeSlot, selected.uniqueKey)
                    pickingRole = null
                }
            )
            return@TitaniumSheetSurface
        }

        TitaniumTextField(
            value = name,
            onValueChange = {
                name = it
                if (nameError && it.isNotBlank()) nameError = false
            },
            label = "Ekip Adı",
            placeholder = "Örn. Kod & Mimari",
            isError = nameError,
            supportingText = if (nameError) "Lütfen bir ekip adı girin." else null
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Strateji", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
            TitaniumSegmentedRow(
                options = CouncilStrategy.entries,
                selected = strategy,
                labelOf = { it.label },
                onSelect = { strategy = it }
            )
            Text(
                text = strategy.subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant
            )
        }

        HorizontalDivider(color = palette.outlineVariant)

        val coreSlots = listOf(
            CouncilRoleSlot.ROUTER,
            CouncilRoleSlot.RESEARCHER,
            CouncilRoleSlot.SPECIALIST,
            CouncilRoleSlot.SYNTHESIZER
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            coreSlots.forEach { slot ->
                val resolved = remember(models, keyFor(slot)) { DefaultCatalog.resolveModel(models, keyFor(slot)) }
                CouncilRolePickerRow(slot = slot, model = resolved, onClick = { pickingRole = slot })
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(value = criticEnabled, role = Role.Switch, onValueChange = { criticEnabled = it })
                .padding(vertical = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Eleştirmen / Doğrulayıcı", style = MaterialTheme.typography.bodyLarge, color = palette.onBackground)
                Text("Kod ve analizlerde ekstra kalite kontrolü", style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
            }
            Switch(
                checked = criticEnabled,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onPrimaryAction,
                    checkedTrackColor = palette.primaryAction,
                    uncheckedThumbColor = palette.onSurfaceVariant,
                    uncheckedTrackColor = palette.surfaceContainerHigh,
                    uncheckedBorderColor = palette.outlineVariant
                )
            )
        }

        if (criticEnabled) {
            val criticModel = remember(models, criticKey) { DefaultCatalog.resolveModel(models, criticKey) }
            CouncilRolePickerRow(slot = CouncilRoleSlot.CRITIC, model = criticModel, onClick = { pickingRole = CouncilRoleSlot.CRITIC })
        }

        TitaniumSheetActions(
            confirmLabel = "Kaydet",
            onCancel = onDismiss,
            onConfirm = {
                val cleanName = name.trim()
                if (cleanName.isEmpty()) {
                    nameError = true
                    return@TitaniumSheetActions
                }
                val now = System.currentTimeMillis()
                onSave(
                    (initial ?: AgentCouncil(
                        name = cleanName,
                        routerModelKey = routerKey,
                        researcherModelKey = researcherKey,
                        specialistModelKey = specialistKey,
                        synthesizerModelKey = synthesizerKey,
                        createdAt = now
                    )).copy(
                        name = cleanName,
                        strategy = strategy,
                        routerModelKey = routerKey,
                        researcherModelKey = researcherKey,
                        specialistModelKey = specialistKey,
                        synthesizerModelKey = synthesizerKey,
                        criticModelKey = if (criticEnabled) criticKey else "",
                        criticEnabled = criticEnabled,
                        updatedAt = now
                    )
                )
            }
        )
    }
}

@Composable
private fun CouncilRolePickerRow(
    slot: CouncilRoleSlot,
    model: ModelSpec,
    onClick: () -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(palette.surfaceContainerHigh)
            .titaniumCardBorder(palette, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        BrandIcon(brand = resolveModelBrand(model), size = 18.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(slot.title, style = MaterialTheme.typography.bodyMedium, color = palette.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = "${model.displayName} · ${model.provider.displayName}",
                style = MaterialTheme.typography.labelMedium,
                color = palette.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}
