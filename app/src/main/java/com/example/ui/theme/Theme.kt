package com.example.ui.theme

import android.os.Build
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme =
  darkColorScheme(
    primary = ForestGreenLight,
    onPrimary = PrimaryInk,
    primaryContainer = ForestGreen,
    onPrimaryContainer = PureWhite,
    secondary = ForestGreenLight,
    onSecondary = PureWhite,
    background = WarmOffWhite,
    surface = PureWhite,
    onBackground = PrimaryInk,
    onSurface = PrimaryInk,
    surfaceVariant = WarmOffWhite,
    onSurfaceVariant = SecondaryMuted,
    outline = HairlineBorder,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = ForestGreen,
    onPrimary = PureWhite,
    primaryContainer = SoftSage,
    onPrimaryContainer = ForestGreen,
    secondary = ForestGreen,
    onSecondary = PureWhite,
    secondaryContainer = SoftSage,
    onSecondaryContainer = ForestGreen,
    background = WarmOffWhite,
    surface = PureWhite,
    onBackground = PrimaryInk,
    onSurface = PrimaryInk,
    surfaceVariant = WarmOffWhite,
    onSurfaceVariant = SecondaryMuted,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder,
    error = CrimsonError,
    onError = PureWhite,
  )

val AgencyShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
  )

/**
 * Universal Theme for VJ Agency Distribution App.
 *
 * Calm Dairy & Financial Clarity palette with Warm Off-White (#F7F6F2) surfaces,
 * Pure White (#FFFFFF) bordered cards, and Forest Green (#1D5B37) primary accents.
 */
@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = false,
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = AgencyShapes,
    content = content,
  )
}

/**
 * Centralized High-Contrast Input Styling Utility.
 */
object AgencyInputDefaults {

  @Composable
  fun inputColors(
    containerColor: Color = PureWhite,
    textColor: Color = PrimaryInk,
    placeholderColor: Color = SecondaryMuted,
    borderColor: Color = HairlineBorder,
    focusedBorderColor: Color = ForestGreen,
  ): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
      focusedTextColor = textColor,
      unfocusedTextColor = textColor,
      focusedPlaceholderColor = placeholderColor,
      unfocusedPlaceholderColor = placeholderColor,
      focusedLabelColor = ForestGreen,
      unfocusedLabelColor = SecondaryMuted,
      focusedContainerColor = containerColor,
      unfocusedContainerColor = containerColor,
      cursorColor = ForestGreen,
      focusedBorderColor = focusedBorderColor,
      unfocusedBorderColor = borderColor,
    )

  @Composable
  fun gridInputColors(
    textColor: Color = PrimaryInk,
    containerColor: Color = PureWhite,
    borderColor: Color = HairlineBorder,
    focusedBorderColor: Color = ForestGreen,
  ): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
      focusedTextColor = textColor,
      unfocusedTextColor = textColor,
      focusedContainerColor = containerColor,
      unfocusedContainerColor = containerColor,
      cursorColor = ForestGreen,
      focusedBorderColor = focusedBorderColor,
      unfocusedBorderColor = borderColor,
    )
}
