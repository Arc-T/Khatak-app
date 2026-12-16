package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.model.ThemePreference

private val KhatakLightColors = lightColorScheme(
  primary = KhatakObsidian,
  onPrimary = KhatakPureWhite,
  primaryContainer = KhatakStone,
  onPrimaryContainer = KhatakObsidian,
  secondary = PersianTurquoise,
  onSecondary = KhatakPureWhite,
  secondaryContainer = PersianTurquoiseSoft,
  onSecondaryContainer = PersianTurquoise,
  tertiary = PersianBrass,
  onTertiary = KhatakPureWhite,
  tertiaryContainer = PersianBrassSoft,
  onTertiaryContainer = PersianBrass,
  background = KhatakAlabaster,
  onBackground = KhatakObsidian,
  surface = KhatakPureWhite,
  onSurface = KhatakObsidian,
  surfaceVariant = KhatakStone,
  onSurfaceVariant = KhatakMutedInk,
  outline = KhatakOutlineLight,
)

private val KhatakDarkColors = darkColorScheme(
  primary = StudioIvory,
  onPrimary = KhatakObsidian,
  primaryContainer = StudioSurfaceElevated,
  onPrimaryContainer = StudioIvory,
  secondary = LuminousTurquoise,
  onSecondary = StudioObsidian,
  secondaryContainer = Color(0xFF0E3A47),
  onSecondaryContainer = LuminousTurquoise,
  tertiary = LuminousBrass,
  onTertiary = StudioObsidian,
  tertiaryContainer = Color(0xFF3E2908),
  onTertiaryContainer = LuminousBrass,
  background = StudioObsidian,
  onBackground = StudioIvory,
  surface = StudioSurface,
  onSurface = StudioIvory,
  surfaceVariant = StudioSurfaceElevated,
  onSurfaceVariant = StudioMuted,
  outline = StudioOutline,
)

private val KhatakShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun KhatakViewerTheme(
  themePreference: ThemePreference = ThemePreference.LIGHT,
  content: @Composable () -> Unit,
) {
  val useDark = when (themePreference) {
    ThemePreference.DARK -> true
    ThemePreference.LIGHT -> false
    ThemePreference.SYSTEM -> isSystemInDarkTheme()
  }

  val colorScheme = if (useDark) KhatakDarkColors else KhatakLightColors

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = KhatakTypography,
      shapes = KhatakShapes,
      content = content,
    )
  }
}
