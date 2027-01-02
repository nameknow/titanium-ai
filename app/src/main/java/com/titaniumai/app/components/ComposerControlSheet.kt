package com.titaniumai.app.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ai.capabilities.ReasoningMode
import com.titaniumai.app.data.AppSettings
import com.titaniumai.app.data.DefaultCatalog
import com.titaniumai.app.data.ModelCategory
import com.titaniumai.app.data.ModelSpec
import com.titaniumai.app.data.ProjectItem
import com.titaniumai.app.data.ReasoningEffort
import com.titaniumai.app.data.WebSearchMode
import com.titaniumai.app.ui.LocalTitaniumPalette

enum class ComposerSheetStep {
    MAIN,
    MODEL,
    EFFORT,
    PROJECT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposerControlSheet(
    settings: AppSettings,
    models: List<ModelSpec>,
    initialStep: ComposerSheetStep = ComposerSheetStep.MAIN,
    projects: List<ProjectItem> = emptyList(),
    activeProjectId: String? = null,
    onDismiss: () -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit,
    onVisionUnsupported: (String) -> Unit,
    onSelectModel: (ModelSpec) -> Unit,
    onSelectEffort: (ReasoningEffort) -> Unit,
    onSelectProject: (String?) -> Unit = {},
    onToggleWebSearch: (Boolean) -> Unit
) {
    val palette = LocalTitaniumPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var step by remember(initialStep) { mutableStateOf(initialStep) }

    val activeModel = remember(models, settings.activeModelId) {
        DefaultCatalog.resolveModel(models, settings.activeModelId)
    }
    val activeProject = remember(projects, activeProjectId) {
        projects.firstOrNull { it.id == activeProjectId }
    }
    val supportsVision = activeModel.supportsVision
    val selectionLabel = activeModel.displayName
    val caps = activeModel.reasoningCapabilities
    val supportsEffort = activeModel.category == ModelCategory.CHAT && caps.mode != ReasoningMode.NONE
    val effectiveEffort = caps.resolveEffectiveEffort(settings.reasoningEffort)
    val webSearchOn = settings.effectiveWebSearchMode != WebSearchMode.OFF

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surfaceContainer,
        contentColor = palette.onBackground,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        if (step != initialStep) {
            BackHandler { step = ComposerSheetStep.MAIN }
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                fadeIn(animationSpec = tween(160)) togetherWith fadeOut(animationSpec = tween(120))
            },
            label = "composer_sheet_step"
        ) { currentStep ->
            when (currentStep) {
                ComposerSheetStep.MODEL -> {
                    ModelPickerInsideSheet(
                        models = models,
                        activeModelKey = activeModel.uniqueKey,
                        onBack = { if (initialStep == ComposerSheetStep.MODEL) onDismiss() else step = ComposerSheetStep.MAIN },
                        onSelect = {
                            onSelectModel(it)
                            if (initialStep == ComposerSheetStep.MODEL) onDismiss() else step = ComposerSheetStep.MAIN
                        }
                    )
                }

                ComposerSheetStep.EFFORT -> {
                    EffortPickerInsideSheet(
                        capabilities = caps,
                        selectedEffort = settings.reasoningEffort,
                        onBack = { if (initialStep == ComposerSheetStep.EFFORT) onDismiss() else step = ComposerSheetStep.MAIN },
                        onSelect = { chosen ->
                            onSelectEffort(chosen)
                            if (initialStep == ComposerSheetStep.EFFORT) onDismiss() else step = ComposerSheetStep.MAIN
                        }
                    )
                }

                ComposerSheetStep.PROJECT -> {
                    ProjectPickerInsideSheet(
                        projects = projects,
                        activeProjectId = activeProjectId,
                        onBack = { if (initialStep == ComposerSheetStep.PROJECT) onDismiss() else step = ComposerSheetStep.MAIN },
                        onSelect = { chosenId ->
                            onSelectProject(chosenId)
                            if (initialStep == ComposerSheetStep.PROJECT) onDismiss() else step = ComposerSheetStep.MAIN
                        }
                    )
                }

                ComposerSheetStep.MAIN -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 20.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Kapat",
                                    tint = palette.onBackground
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Sohbete ekle",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.onBackground
                                )
                            }
                            Spacer(modifier = Modifier.size(48.dp))
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AttachmentTile(
                                label = "Kamera",
                                icon = Icons.Outlined.PhotoCamera,
                                enabled = supportsVision,
                                modifier = Modifier.weight(1f)
                            ) {
                                onDismiss()
                                if (supportsVision) onTakePhoto()
                                else onVisionUnsupported("$selectionLabel görsel desteklemiyor.")
                            }
                            AttachmentTile(
                                label = "Fotoğraflar",
                                icon = Icons.Outlined.Image,
                                enabled = supportsVision,
                                modifier = Modifier.weight(1f)
                            ) {
                                onDismiss()
                                if (supportsVision) onPickImage()
                                else onVisionUnsupported("$selectionLabel görsel desteklemiyor.")
                            }
                            AttachmentTile(
                                label = "Dosyalar",
                                icon = Icons.Outlined.Description,
                                enabled = true,
                                modifier = Modifier.weight(1f)
                            ) {
                                onDismiss()
                                onPickFile()
                            }
                        }

                        if (!supportsVision) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "$selectionLabel yalnızca metin destekler (görsel kapalı).",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SheetActionCard(
                                label = "Model",
                                icon = Icons.Outlined.Memory,
                                onClick = { step = ComposerSheetStep.MODEL }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    BrandIcon(brand = resolveModelBrand(activeModel), size = 16.dp)
                                    Text(
                                        text = selectionLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            SheetActionCard(
                                label = "Çaba",
                                icon = Icons.Outlined.AutoAwesome,
                                enabled = supportsEffort,
                                onClick = { step = ComposerSheetStep.EFFORT }
                            ) {
                                if (!supportsEffort) {
                                    Text(
                                        text = "Desteklemiyor",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.onSurfaceVariant
                                    )
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (effectiveEffort == ReasoningEffort.MEDIUM) {
                                            RecommendedPillBadge()
                                        }
                                        Text(
                                            text = effectiveEffort.label,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = palette.onBackground
                                        )
                                    }
                                }
                            }

                            SheetActionCard(
                                label = "Proje",
                                icon = Icons.Outlined.Folder,
                                onClick = { step = ComposerSheetStep.PROJECT }
                            ) {
                                Text(
                                    text = activeProject?.name ?: "Genel",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (activeProject != null) palette.onBackground else palette.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            SheetSwitchCard(
                                label = "Web araması",
                                subtitle = if (webSearchOn) "Pasif izin açık (yalnızca gerektiğinde aranır)" else "Yalnızca model bilgisi kullanılır",
                                icon = Icons.Outlined.Public,
                                checked = webSearchOn,
                                onCheckedChange = onToggleWebSearch
                            )
                        }
                    }
                }
            }
        }
    }
}
