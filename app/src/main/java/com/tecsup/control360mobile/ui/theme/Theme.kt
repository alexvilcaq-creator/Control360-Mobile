package com.tecsup.control360mobile.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val Colors = darkColorScheme(
    primary = Emerald,
    onPrimary = Navy,
    primaryContainer = PanelHigh,
    onPrimaryContainer = Snow,
    secondary = Sky,
    onSecondary = Navy,
    tertiary = Lilac,
    background = Navy,
    onBackground = Snow,
    surface = Petrol,
    onSurface = Snow,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = Mist,
    surfaceContainer = Petrol,
    surfaceContainerLow = Navy,
    surfaceContainerHigh = PanelHigh,
    outline = Border,
    outlineVariant = Border,
    error = Coral,
    onError = Navy,
)

private val Shapes360 = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun Control360MobileTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Typography360, shapes = Shapes360, content = content)
}
