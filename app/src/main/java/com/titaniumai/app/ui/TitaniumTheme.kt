package com.titaniumai.app.ui

import android.app.Activity
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.titaniumai.app.data.ThemeMode

@Immutable
data class TitaniumPalette(
    val isDark: Boolean,
    val background: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val codeSurface: Color,
    val onBackground: Color,
    val onSurfaceVariant: Color,
    val outlineVariant: Color,
    val primaryAction: Color,
    val onPrimaryAction: Color,
    val accent: Color,
    val errorText: Color,
    val useSerifHeadings: Boolean
)

private val DarkPalette = TitaniumPalette(
    isDark = true,
    background = Color(0xFF1B1A18),
    surfaceContainer = Color(0xFF242320),
    surfaceContainerHigh = Color(0xFF2E2C28),
    codeSurface = Color(0xFF1F1E1B),
    onBackground = Color(0xFFF0EFEA),
    onSurfaceVariant = Color(0xFFA6A39B),
    outlineVariant = Color(0xFF33312C),
    primaryAction = Color(0xFFDE7E5B),
    onPrimaryAction = Color(0xFF1B1A18),
    accent = Color(0xFFDE7E5B),
    errorText = Color(0xFFE57373),
    useSerifHeadings = true
)

private val LightPalette = TitaniumPalette(
    isDark = false,
    background = Color(0xFFFAF9F5),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEFECE5),
    codeSurface = Color(0xFFF3F0E8),
    onBackground = Color(0xFF1F1E1C),
    onSurfaceVariant = Color(0xFF6B6860),
    outlineVariant = Color(0xFFE6E2D8),
    primaryAction = Color(0xFFA84826),
    onPrimaryAction = Color(0xFFFFFFFF),
    accent = Color(0xFFA84826),
    errorText = Color(0xFFB3261E),
    useSerifHeadings = true
)

val LocalTitaniumPalette = staticCompositionLocalOf { DarkPalette }

fun Modifier.titaniumCardBorder(palette: TitaniumPalette, shape: Shape): Modifier =
    border(1.dp, palette.outlineVariant, shape)

@Composable
fun TitaniumTheme(
    themeMode: ThemeMode,
    serifHeadingsInLight: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val palette = if (isDark) {
        DarkPalette.copy(useSerifHeadings = serifHeadingsInLight)
    } else {
        LightPalette.copy(useSerifHeadings = serifHeadingsInLight)
    }

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.primaryAction,
            onPrimary = palette.onPrimaryAction,
            secondary = palette.accent,
            onSecondary = palette.onPrimaryAction,
            background = palette.background,
            onBackground = palette.onBackground,
            surface = palette.background,
            onSurface = palette.onBackground,
            surfaceContainer = palette.surfaceContainer,
            surfaceContainerHigh = palette.surfaceContainerHigh,
            onSurfaceVariant = palette.onSurfaceVariant,
            outlineVariant = palette.outlineVariant,
            error = palette.errorText
        )
    } else {
        lightColorScheme(
            primary = palette.primaryAction,
            onPrimary = palette.onPrimaryAction,
            secondary = palette.accent,
            onSecondary = palette.onPrimaryAction,
            background = palette.background,
            onBackground = palette.onBackground,
            surface = palette.background,
            onSurface = palette.onBackground,
            surfaceContainer = palette.surfaceContainer,
            surfaceContainerHigh = palette.surfaceContainerHigh,
            onSurfaceVariant = palette.onSurfaceVariant,
            outlineVariant = palette.outlineVariant,
            error = palette.errorText
        )
    }

    val headingFamily = if (palette.useSerifHeadings) FontFamily.Serif else FontFamily.SansSerif
    val typography = Typography(
        headlineSmall = TextStyle(
            fontFamily = headingFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 23.sp,
            lineHeight = 30.sp
        ),
        titleLarge = TextStyle(
            fontFamily = headingFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 27.sp
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 16.sp,
            lineHeight = 22.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 24.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelSmall = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp
        )
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(LocalTitaniumPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
