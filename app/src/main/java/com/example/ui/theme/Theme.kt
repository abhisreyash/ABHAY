package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AslFastDarkColorScheme = darkColorScheme(
  primary = SignalCyan,
  onPrimary = ObsidianBg,
  primaryContainer = SignalCyanDim,
  onPrimaryContainer = SignalCyan,
  secondary = ElectricMint,
  onSecondary = ObsidianBg,
  secondaryContainer = ElectricMintDim,
  onSecondaryContainer = ElectricMint,
  tertiary = AmberSignal,
  onTertiary = ObsidianBg,
  tertiaryContainer = AmberSignalDim,
  onTertiaryContainer = AmberSignal,
  background = ObsidianBg,
  onBackground = PureIce,
  surface = SmokedSlate,
  onSurface = PureIce,
  surfaceVariant = SlateElevated,
  onSurfaceVariant = CoolSilver,
  outline = HairlineBorder,
  outlineVariant = HairlineBorder,
  error = CoralError,
  onError = ObsidianBg,
)

private val AslFastShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(24.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AslFastTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = AslFastDarkColorScheme,
    typography = AslFastTypography,
    shapes = AslFastShapes,
    content = content,
  )
}
