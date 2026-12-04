package com.ciphertalk.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Палитра бренда. Зелёный — акцент, бирюзовый и голубой — поддержка.
val CipherGreen = Color(0xFF4ADE80)
val CipherMint = Color(0xFF86EFAC)
val CipherTeal = Color(0xFF2DD4BF)
val CipherSky = Color(0xFF60A5FA)
val CipherInk = Color(0xFF070B0F)
val CipherPanel = Color(0xFF0E151C)
val CipherPanelElevated = Color(0xFF131D26)
val CipherLine = Color(0xFF1E2A35)
val CipherOwnBubble = Color(0xFF173D2B)
val CipherOwnBubbleLine = Color(0xFF22573D)
val CipherMuted = Color(0xFF93A4B3)

/** Градиент логотипа и акцентных кнопок. */
val BrandGradient = listOf(CipherMint, CipherGreen, CipherTeal)

private val CipherColors = darkColorScheme(
    primary = CipherGreen,
    onPrimary = Color(0xFF04110A),
    primaryContainer = Color(0xFF173D2B),
    onPrimaryContainer = Color(0xFFD9FBE5),
    secondary = CipherTeal,
    onSecondary = Color(0xFF04121F),
    tertiary = CipherSky,
    background = CipherInk,
    onBackground = Color(0xFFE8EEF4),
    surface = CipherPanel,
    onSurface = Color(0xFFE8EEF4),
    surfaceVariant = Color(0xFF16212B),
    onSurfaceVariant = Color(0xFF9FB0BE),
    outline = Color(0xFF2A3743),
    error = Color(0xFFF87171),
    onError = Color(0xFF1A0505)
)

// Крупнее и плотнее стандартной темы: интерфейс читается с телефона.
private val CipherTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 23.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.35.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp
    )
)

private val CipherShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CipherTalkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CipherColors,
        typography = CipherTypography,
        shapes = CipherShapes,
        content = content
    )
}
