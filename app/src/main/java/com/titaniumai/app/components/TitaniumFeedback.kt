package com.titaniumai.app.components

import android.app.Activity
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.border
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

private class TitaniumFeedbackController(
    private val hostState: SnackbarHostState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback
) : TitaniumFeedback {
    private var activeJob: Job? = null
    private var activeTimerJob: Job? = null
    private var pendingCommit: (() -> Unit)? = null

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
        flushPendingCommit()
        cancelActiveJobs()
        hostState.currentSnackbarData?.dismiss()

        var finalized = false
        val commitOnce = {
            if (!finalized) {
                finalized = true
                if (pendingCommit != null) pendingCommit = null
                onTimeoutOrDismiss()
            }
        }
        pendingCommit = commitOnce

        activeJob = scope.launch {
            val timer = launch {
                delay(durationMs)
                hostState.currentSnackbarData?.dismiss()
            }
            activeTimerJob = timer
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
                timer.cancel()
                if (result == SnackbarResult.ActionPerformed && !finalized) {
                    finalized = true
                    pendingCommit = null
                    onUndo()
                } else {
                    commitOnce()
                }
            } finally {
                timer.cancel()
                if (!finalized) commitOnce()
            }
        }
    }

    private fun showStandard(message: String, isError: Boolean, duration: SnackbarDuration) {
        flushPendingCommit()
        cancelActiveJobs()
        hostState.currentSnackbarData?.dismiss()
        activeJob = scope.launch {
            hostState.showSnackbar(
                TitaniumSnackbarVisuals(
                    message = message,
                    actionLabel = null,
                    withDismissAction = false,
                    duration = duration,
                    isError = isError
                )
            )
        }
    }

    private fun cancelActiveJobs() {
        activeTimerJob?.cancel()
        activeTimerJob = null
        activeJob?.cancel()
        activeJob = null
    }

    private fun flushPendingCommit() {
        val commit = pendingCommit
        pendingCommit = null
        commit?.invoke()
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
        val borderModifier = if (!palette.isDark) {
            Modifier.border(1.dp, palette.outlineVariant, shape)
        } else {
            Modifier
        }
        Snackbar(
            shape = shape,
            containerColor = palette.surfaceContainerHigh,
            contentColor = if (isError) palette.errorText else palette.onBackground,
            actionContentColor = palette.onBackground,
            modifier = borderModifier,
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
