package com.titaniumai.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.components.ConfirmDestructiveDialog
import com.titaniumai.app.components.LocalTitaniumFeedback
import com.titaniumai.app.components.TitaniumSheetSurface
import com.titaniumai.app.data.SkillItem
import com.titaniumai.app.ui.LocalTitaniumPalette

@Composable
internal fun SkillsList(
    skills: List<SkillItem>,
    onToggle: (SkillItem, Boolean) -> Unit,
    onDelete: (String) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val feedback = LocalTitaniumFeedback.current
    var inspectingSkill by remember { mutableStateOf<SkillItem?>(null) }
    var deletingSkill by remember { mutableStateOf<SkillItem?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (skills.isEmpty()) {
            item(key = "empty_skills") {
                Text(
                    text = "Henüz skill eklenmemiş. Sağ üstteki + düğmesiyle özel talimat ekleyebilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        } else {
            items(skills, key = { it.id }) { skill ->
                val shape = RoundedCornerShape(14.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(shape)
                        .background(palette.surfaceContainer)
                        .then(
                            if (!palette.isDark) Modifier.border(1.dp, palette.outlineVariant, shape)
                            else Modifier
                        )
                        .clickable { inspectingSkill = skill }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = skill.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = skill.instruction,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(checked = skill.enabled, onCheckedChange = { onToggle(skill, it) })
                    IconButton(onClick = { deletingSkill = skill }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "${skill.name} sil",
                            tint = palette.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    inspectingSkill?.let { skill ->
        TitaniumSheetSurface(
            title = skill.name,
            subtitle = if (skill.enabled) "Durum: Etkin" else "Durum: Kapalı",
            onDismiss = { inspectingSkill = null }
        ) {
            Text(
                text = skill.instruction,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackground
            )
            TextButton(
                onClick = { inspectingSkill = null },
                modifier = Modifier
                    .align(Alignment.End)
                    .heightIn(min = 48.dp)
            ) {
                Text("Kapat", color = palette.onBackground)
            }
        }
    }

    deletingSkill?.let { target ->
        ConfirmDestructiveDialog(
            title = "Skill silinsin mi?",
            message = "\"${target.name}\" talimatı kalıcı olarak silinecek.",
            confirmLabel = "Sil",
            onDismiss = { deletingSkill = null },
            onConfirm = {
                deletingSkill = null
                onDelete(target.id)
                feedback.showInfo("${target.name} silindi", haptic = true)
            }
        )
    }
}
