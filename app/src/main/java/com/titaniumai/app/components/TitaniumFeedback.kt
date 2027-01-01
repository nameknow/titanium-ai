package com.titaniumai.app.components

import android.app.Activity
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titaniumai.app.ui.LocalTitaniumPalette
import com.titaniumai.app.ui.titaniumCardBorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.WeakHashMap

interface TitaniumFeedback {
    fun showInfo(message: String, haptic: Boolean = false)
    fun showError(message: String, haptic: Boolean = true)
    fun showUndo(
        message: String,
        actionLabel: String = "Geri Al",
        durationMs: Long = 5_000L,
        onUndo: () -> Unit,
        onTimeoutOrDismiss: () -> Unit = {}
    )
}

object NoOpTitaniumFeedback : TitaniumFeedback {
    override fun showInfo(message: String, haptic: Boolean) = Unit
    override fun showError(message: String, haptic: Boolean) = Unit
    override fun showUndo(
        message: String,
        actionLabel: String,
        durationMs: Long,
        onUndo: () -> Unit,
        onTimeoutOrDismiss: () -> Unit
    ) {
        onTimeoutOrDismiss()
    }
}

val LocalTitaniumFeedback = staticCompositionLocalOf<TitaniumFeedback> { NoOpTitaniumFeedback }

private class TitaniumSnackbarVisuals(
    override val message: String,
    override val actionLabel: String?,
    override val withDismissAction: Boolean,
    override val duration: SnackbarDuration,
    val isError: Boolean
) : SnackbarVisuals

internal class TitaniumFeedbackController(
    private val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    internal val undoTracker: PendingUndoTracker = PendingUndoTracker(scope)
) : TitaniumFeedback {
    private var visualJob: Job? = null
    private var activeVisualUndoId: String? = null

    override fun showInfo(message: String, haptic: Boolean) {
        if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        showStandard(message, isError = false, duration = SnackbarDuration.Short)
    }

    override fun showError(message: String, haptic: Boolean) {
        if (haptic) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        showStandard(message, isError = true, duration = SnackbarDuration.Long)
    }

    override fun showUndo(
        message: String,
        actionLabel: String,
        durationMs: Long,
        onUndo: () -> Unit,
        onTimeoutOrDismiss: () -> Unit
    ) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val undoId = undoTracker.register(
            message = message,
            actionLabel = actionLabel,
            durationMs = durationMs,
            onUndo = onUndo,
            onCommit = onTimeoutOrDismiss,
            onExpiredVisual = { expiredId ->
                if (activeVisualUndoId == expiredId) {
                    activeVisualUndoId = null
                    hostState.currentSnackbarData?.dismiss()
                }
            }
        )
        displayUndoSnackbar(undoId, message, actionLabel)
    }

    private fun displayUndoSnackbar(undoId: String, message: String, actionLabel: String) {
        visualJob?.cancel()
        hostState.currentSnackbarData?.dismiss()
        activeVisualUndoId = undoId
        visualJob = scope.launch {
            try {
                val result = hostState.showSnackbar(
                    TitaniumSnackbarVisuals(
                        message = message,
                        actionLabel = actionLabel,
                        withDismissAction = false,
                        duration = SnackbarDuration.Indefinite,
                        isError = false
                    )
                )
                if (activeVisualUndoId == undoId) activeVisualUndoId = null
                if (result == SnackbarResult.ActionPerformed) {
                    undoTracker.triggerUndo(undoId)
                }
            } finally {
                if (activeVisualUndoId == undoId) activeVisualUndoId = null
            }
        }
    }

    private fun showStandard(message: String, isError: Boolean, duration: SnackbarDuration) {
        visualJob?.cancel()
        activeVisualUndoId = null
        hostState.currentSnackbarData?.dismiss()
        visualJob = scope.launch {
            hostState.showSnackbar(
                TitaniumSnackbarVisuals(
                    message = message,
                    actionLabel = null,
                    withDismissAction = false,
                    duration = duration,
                    isError = isError
                )
            )
            // Restore the latest still-active undo snackbar visually after transient notice
            val pending = undoTracker.latestPending()
            if (pending != null) {
                displayUndoSnackbar(pending.id, pending.message, pending.actionLabel)
            }
        }
    }
}

@Composable
fun rememberTitaniumFeedback(hostState: SnackbarHostState): TitaniumFeedback {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    return remember(hostState, scope, haptics) {
        TitaniumFeedbackController(hostState, scope, haptics)
    }
}

@Composable
fun TitaniumSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val palette = LocalTitaniumPalette.current
    val shape = RoundedCornerShape(14.dp)
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val isError = (data.visuals as? TitaniumSnackbarVisuals)?.isError == true
        Snackbar(
            shape = shape,
            containerColor = palette.surfaceContainerHigh,
            contentColor = if (isError) palette.errorText else palette.onBackground,
            actionContentColor = palette.onBackground,
            modifier = Modifier.titaniumCardBorder(palette, shape),
            action = data.visuals.actionLabel?.let { label ->
                {
                    TextButton(
                        onClick = { data.performAction() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.onBackground
                        )
                    }
                }
            }
        ) {
            Text(
                text = data.visuals.message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) palette.errorText else palette.onBackground
            )
        }
    }
}

@Composable
fun ConfirmDestructiveDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelLabel: String = "İptal"
) {
    val palette = LocalTitaniumPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceContainer,
        titleContentColor = palette.onBackground,
        textContentColor = palette.onSurfaceVariant,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = confirmLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.errorText
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = cancelLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant
                )
            }
        }
    )
}

private data class WindowSecureState(var count: Int = 0, var externallySecured: Boolean = false)
private val windowSecureStates = WeakHashMap<Window, WindowSecureState>()

@Composable
fun SecureScreenEffect(enabled: Boolean = true) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val window = (view.context as? Activity)?.window ?: return@DisposableEffect onDispose {}
        synchronized(windowSecureStates) {
            val state = windowSecureStates.getOrPut(window) { WindowSecureState() }
            if (state.count == 0) {
                val hadFlag = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
                state.externallySecured = hadFlag
                if (!hadFlag) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            state.count++
        }
        onDispose {
            synchronized(windowSecureStates) {
                val state = windowSecureStates[window] ?: return@synchronized
                state.count = (state.count - 1).coerceAtLeast(0)
                if (state.count == 0) {
                    if (!state.externallySecured) {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    windowSecureStates.remove(window)
                }
            }
        }
    }
}
