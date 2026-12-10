package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalAgencyColors = staticCompositionLocalOf { LightAgencySemanticColors }

val MaterialTheme.agencyColors: AgencySemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalAgencyColors.current

private val DarkColorScheme =
    darkColorScheme(
        primary = DarkAccentGreen,
        onPrimary = Color(0xFF052E16),
        primaryContainer = DarkSoftSage,
        onPrimaryContainer = Color(0xFF6EE7B7),
        secondary = DarkAccentGreen,
        onSecondary = Color(0xFF052E16),
        secondaryContainer = DarkSoftSage,
        onSecondaryContainer = Color(0xFF6EE7B7),
        tertiary = DarkAlertAmber,
        onTertiary = Color(0xFF2B1702),
        tertiaryContainer = DarkAlertAmberBg,
        onTertiaryContainer = DarkAlertAmber,
        background = DarkCanvas,
        surface = DarkCard,
        onBackground = DarkInk,
        onSurface = DarkInk,
        surfaceVariant = DarkSegmentedTrack,
        onSurfaceVariant = DarkMuted,
        outline = DarkBorder,
        outlineVariant = DarkBorder,
        error = DarkCrimsonError,
        onError = Color(0xFF3F0709),
        errorContainer = DarkCrimsonErrorBg,
        onErrorContainer = DarkCrimsonError,
    )

private val LightColorScheme =
    lightColorScheme(
        primary = ForestGreen,
        onPrimary = PureWhite,
        primaryContainer = LightSoftSage,
        onPrimaryContainer = ForestGreen,
        secondary = ForestGreen,
        onSecondary = PureWhite,
        secondaryContainer = LightSoftSage,
        onSecondaryContainer = ForestGreen,
        tertiary = LightAlertAmber,
        onTertiary = PureWhite,
        tertiaryContainer = LightAlertAmberBg,
        onTertiaryContainer = LightAlertAmber,
        background = LightCanvas,
        surface = LightCard,
        onBackground = LightInk,
        onSurface = LightInk,
        surfaceVariant = LightSegmentedTrack,
        onSurfaceVariant = LightMuted,
        outline = LightBorder,
        outlineVariant = LightBorder,
        error = LightCrimsonError,
        onError = PureWhite,
        errorContainer = LightCrimsonErrorBg,
        onErrorContainer = LightCrimsonError,
    )

val AgencyShapes =
    Shapes(
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(20.dp),
    )

/**
 * Primary VJ Agency Theme supporting [ThemeMode.SYSTEM], [ThemeMode.LIGHT], and [ThemeMode.DARK],
 * safe system font-scale clamping (0.85f..1.15f), semantic WCAG AA palettes, and dynamic system bar contrast.
 */
@Composable
fun VJAgencyTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val semanticColors = if (isDarkTheme) DarkAgencySemanticColors else LightAgencySemanticColors
    if (ActiveAgencyPaletteState.value != semanticColors) {
        ActiveAgencyPaletteState.value = semanticColors
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (isDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDarkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity()
            val window = activity?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightNavigationBars = !isDarkTheme
                controller.isAppearanceLightStatusBars = false
            }
        }
    }

    // Clamp extreme OEM/accessibility font scaling safely so cards & action buttons never clip or merge.
    val currentDensity = LocalDensity.current
    val clampedDensity = remember(currentDensity.density, currentDensity.fontScale) {
        Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale.coerceIn(0.85f, 1.15f)
        )
    }

    CompositionLocalProvider(
        LocalDensity provides clampedDensity,
        LocalAgencyColors provides semanticColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AgencyShapes,
            content = content,
        )
    }
}

/**
 * Compatibility wrapper preserving existing [MyApplicationTheme] call sites and tests
 * while delegating directly to [VJAgencyTheme].
 */
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    themeMode: ThemeMode? = null,
    content: @Composable () -> Unit,
) {
    val resolvedMode = themeMode ?: if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT
    VJAgencyTheme(
        themeMode = resolvedMode,
        dynamicColor = dynamicColor,
        content = content
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Centralized High-Contrast Input Styling Utility.
 * Adapts automatically to Light and Dark [MaterialTheme.colorScheme] with WCAG AA contrast.
 */
object AgencyInputDefaults {

    @Composable
    fun inputColors(
        containerColor: Color = MaterialTheme.colorScheme.surface,
        textColor: Color = MaterialTheme.colorScheme.onSurface,
        placeholderColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        borderColor: Color = MaterialTheme.colorScheme.outline,
        focusedBorderColor: Color = MaterialTheme.colorScheme.primary,
    ): TextFieldColors {
        val isDark = MaterialTheme.agencyColors.isDark
        val resolvedContainer = if (isDark && containerColor == PureWhite) {
            MaterialTheme.colorScheme.surface
        } else {
            containerColor
        }
        val resolvedFocused = if (isDark && focusedBorderColor == ForestGreen) {
            MaterialTheme.colorScheme.primary
        } else {
            focusedBorderColor
        }
        return OutlinedTextFieldDefaults.colors(
            focusedTextColor = textColor,
            unfocusedTextColor = textColor,
            focusedPlaceholderColor = placeholderColor,
            unfocusedPlaceholderColor = placeholderColor,
            focusedLabelColor = resolvedFocused,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedContainerColor = resolvedContainer,
            unfocusedContainerColor = resolvedContainer,
            cursorColor = resolvedFocused,
            focusedBorderColor = resolvedFocused,
            unfocusedBorderColor = borderColor,
        )
    }

    @Composable
    fun gridInputColors(
        textColor: Color = MaterialTheme.colorScheme.onSurface,
        containerColor: Color = MaterialTheme.colorScheme.surface,
        borderColor: Color = MaterialTheme.colorScheme.outline,
        focusedBorderColor: Color = MaterialTheme.colorScheme.primary,
    ): TextFieldColors {
        val isDark = MaterialTheme.agencyColors.isDark
        val resolvedContainer = if (isDark && containerColor == PureWhite) {
            MaterialTheme.colorScheme.surface
        } else {
            containerColor
        }
        val resolvedFocused = if (isDark && focusedBorderColor == ForestGreen) {
            MaterialTheme.colorScheme.primary
        } else {
            focusedBorderColor
        }
        return OutlinedTextFieldDefaults.colors(
            focusedTextColor = textColor,
            unfocusedTextColor = textColor,
            focusedContainerColor = resolvedContainer,
            unfocusedContainerColor = resolvedContainer,
            cursorColor = resolvedFocused,
            focusedBorderColor = resolvedFocused,
            unfocusedBorderColor = borderColor,
        )
    }
}
