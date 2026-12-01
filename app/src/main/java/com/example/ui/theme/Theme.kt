package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
  primary = CyanPrimaryDark,
  onPrimary = OnCyanDark,
  primaryContainer = CyanContainerDark,
  onPrimaryContainer = OnCyanContainerDark,
  secondary = CobaltSecondaryDark,
  onSecondary = OnCobaltSecondaryDark,
  secondaryContainer = CobaltContainerDark,
  onSecondaryContainer = OnCobaltContainerDark,
  tertiary = AmberAccentDark,
  tertiaryContainer = AmberContainerDark,
  onTertiaryContainer = OnAmberContainerDark,
  background = SlateBackgroundDark,
  onBackground = OnSlateDark,
  surface = SlateSurfaceDark,
  onSurface = OnSlateDark,
  surfaceVariant = SlateSurfaceVariantDark,
  onSurfaceVariant = OnSlateMutedDark,
  outline = SlateOutlineDark,
  error = StatusError,
)

private val LightColorScheme = lightColorScheme(
  primary = CobaltPrimaryLight,
  onPrimary = OnCobaltLight,
  primaryContainer = CobaltContainerLight,
  onPrimaryContainer = OnCobaltContainerLight,
  secondary = SignalTealLight,
  onSecondary = OnSignalTealLight,
  secondaryContainer = SignalTealContainerLight,
  onSecondaryContainer = OnSignalTealContainerLight,
  tertiary = AmberAccentLight,
  tertiaryContainer = AmberContainerLight,
  onTertiaryContainer = OnAmberContainerLight,
  background = SlateBackgroundLight,
  onBackground = OnSlateLight,
  surface = SlateSurfaceLight,
  onSurface = OnSlateLight,
  surfaceVariant = SlateSurfaceVariantLight,
  onSurfaceVariant = OnSlateMutedLight,
  outline = SlateOutlineLight,
  error = StatusError,
)

val MiraLinkShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(24.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MiraLinkTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = when {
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
    shapes = MiraLinkShapes,
    content = content,
  )
}
