package com.tecsup.control360mobile.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun style(size: Int, lineHeight: Int, weight: FontWeight, tracking: Double = 0.0) =
    TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        fontWeight = weight,
        letterSpacing = tracking.sp,
    )

internal val Typography360 = Typography(
    displaySmall = style(40, 44, FontWeight.ExtraBold, -1.7),
    headlineLarge = style(32, 36, FontWeight.ExtraBold, -1.1),
    headlineMedium = style(26, 32, FontWeight.Bold, -0.5),
    headlineSmall = style(22, 28, FontWeight.Bold, -0.35),
    titleLarge = style(19, 25, FontWeight.Bold, -0.2),
    titleMedium = style(16, 22, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold, 0.1),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 21, FontWeight.Normal, 0.1),
    bodySmall = style(12, 18, FontWeight.Normal, 0.15),
    labelLarge = style(14, 20, FontWeight.Bold, 0.15),
    labelMedium = style(12, 16, FontWeight.SemiBold, 0.2),
    labelSmall = style(11, 14, FontWeight.SemiBold, 0.22),
)
