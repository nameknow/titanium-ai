package com.titaniumai.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.tools.McpToolSelector
import com.titaniumai.app.ai.tools.SlashCommandParser
import com.titaniumai.app.data.McpServerConfig
import com.titaniumai.app.data.SkillItem
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder

private sealed interface SlashSuggestion {
    val key: String
    val slug: String
    val label: String
    val description: String

    data class Mcp(val server: McpServerConfig, override val slug: String, override val description: String) : SlashSuggestion {
        override val key: String = "mcp_${server.id}"
        override val label: String = server.name
    }

    data class Skill(val skill: SkillItem, override val slug: String) : SlashSuggestion {
        override val key: String = "skill_${skill.id}"
        override val label: String = skill.name
        override val description: String = skill.instruction
    }
}

@Composable
internal fun SlashCommandBar(
    query: String,
    enabledMcps: List<McpServerConfig>,
    enabledSkills: List<SkillItem>,
    selectedMcpIds: List<String>,
    selectedSkillIds: List<String>,
    onSelectMcp: (McpServerConfig) -> Unit,
    onSelectSkill: (SkillItem) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val normalizedQuery = remember(query) { SlashCommandParser.slugify(query) }
    val suggestions = remember(normalizedQuery, enabledMcps, enabledSkills, selectedMcpIds, selectedSkillIds) {
        val mcpItems = enabledMcps
            .filterNot { it.id in selectedMcpIds }
            .map { SlashSuggestion.Mcp(it, SlashCommandParser.slugify(it.name), McpToolSelector.serverSummary(it)) }
            .filter { normalizedQuery.isEmpty() || it.slug.contains(normalizedQuery) || it.label.lowercase().contains(normalizedQuery) }
        val skillItems = enabledSkills
            .filterNot { it.id in selectedSkillIds }
            .map { SlashSuggestion.Skill(it, SlashCommandParser.slugify(it.name)) }
            .filter { normalizedQuery.isEmpty() || it.slug.contains(normalizedQuery) || it.label.lowercase().contains(normalizedQuery) }
        mcpItems + skillItems
    }

    if (suggestions.isEmpty()) return

    val shape = RoundedCornerShape(16.dp)
    LazyColumn(
        contentPadding = PaddingValues(vertical = 4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .heightIn(max = 220.dp)
            .clip(shape)
            .background(palette.surfaceContainer)
            .titaniumCardBorder(palette, shape)
    ) {
        items(suggestions, key = { it.key }) { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { role = Role.Button }
                    .clickable {
                        when (item) {
                            is SlashSuggestion.Mcp -> onSelectMcp(item.server)
                            is SlashSuggestion.Skill -> onSelectSkill(item.skill)
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                when (item) {
                    is SlashSuggestion.Mcp -> BrandIcon(
                        brand = resolveMcpBrand(item.server.name, item.server.endpointUrl),
                        size = 18.dp
                    )
                    is SlashSuggestion.Skill -> Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = palette.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "/${item.slug}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun SelectedSlashChipsStrip(
    selectedMcps: List<McpServerConfig>,
    selectedSkills: List<SkillItem>,
    onRemoveMcp: (String) -> Unit,
    onRemoveSkill: (String) -> Unit
) {
    if (selectedMcps.isEmpty() && selectedSkills.isEmpty()) return
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(12.dp)

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
    ) {
        items(selectedMcps, key = { "chip_mcp_${it.id}" }) { server ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(palette.surfaceContainerHigh)
                    .titaniumCardBorder(palette, shape)
                    .padding(start = 10.dp, end = 2.dp)
            ) {
                BrandIcon(brand = resolveMcpBrand(server.name, server.endpointUrl), size = 15.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "/${SlashCommandParser.slugify(server.name)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onBackground,
                    maxLines = 1
                )
                IconButton(onClick = { onRemoveMcp(server.id) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, "${server.name} kaldır", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
        items(selectedSkills, key = { "chip_skill_${it.id}" }) { skill ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(palette.surfaceContainerHigh)
                    .titaniumCardBorder(palette, shape)
                    .padding(start = 10.dp, end = 2.dp)
            ) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = palette.onSurfaceVariant, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "/${SlashCommandParser.slugify(skill.name)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onBackground,
                    maxLines = 1
                )
                IconButton(onClick = { onRemoveSkill(skill.id) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, "${skill.name} kaldır", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
