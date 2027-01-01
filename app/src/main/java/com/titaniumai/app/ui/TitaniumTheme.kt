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
    val errorText: Color,
    val useSerifHeadings: Boolean
)

private val DarkPalette = TitaniumPalette(
    isDark = true,
    background = Color(0xFF141413),
    surfaceContainer = Color(0xFF1E1E1C),
    surfaceContainerHigh = Color(0xFF262624),
    codeSurface = Color(0xFF1A1A18),
    onBackground = Color(0xFFECEBE6),
    onSurfaceVariant = Color(0xFF9E9C94),
    outlineVariant = Color(0xFF2C2B28),
    primaryAction = Color(0xFFECEBE6),
    onPrimaryAction = Color(0xFF141413),
    errorText = Color(0xFFE57373),
    useSerifHeadings = false
)

private val LightPalette = TitaniumPalette(
    isDark = false,
    background = Color(0xFFFAF8F5),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEFECE6),
    codeSurface = Color(0xFFF3EFE8),
    onBackground = Color(0xFF1A1917),
    onSurfaceVariant = Color(0xFF6F6C65),
    outlineVariant = Color(0xFFE6E2D8),
    primaryAction = Color(0xFF1A1917),
    onPrimaryAction = Color(0xFFFAF8F5),
    errorText = Color(0xFFB3261E),
    useSerifHeadings = true
)

val LocalTitaniumPalette = staticCompositionLocalOf { DarkPalette }

fun Modifier.titaniumCardBorder(palette: TitaniumPalette, shape: Shape): Modifier =
    if (!palette.isDark) border(1.dp, palette.outlineVariant, shape) else this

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
        DarkPalette
    } else {
        LightPalette.copy(useSerifHeadings = serifHeadingsInLight)
    }

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.primaryAction,
            onPrimary = palette.onPrimaryAction,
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

    val headingFamily = if (!isDark && serifHeadingsInLight) FontFamily.Serif else FontFamily.SansSerif
    val typography = Typography(
        headlineSmall = TextStyle(
            fontFamily = headingFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 29.sp
        ),
        titleLarge = TextStyle(
            fontFamily = headingFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 19.sp,
            lineHeight = 26.sp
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
