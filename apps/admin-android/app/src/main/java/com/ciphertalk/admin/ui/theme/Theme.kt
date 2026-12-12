package com.ciphertalk.admin.ui.theme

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

// Палитра административной панели: почти чёрный фон, зелёный акцент,
// красный — для опасных действий и ошибок.
val AdminBackground = Color(0xFF0A0A0A)
val AdminSurface = Color(0xFF121212)
val AdminSurfaceElevated = Color(0xFF181818)
val AdminLine = Color(0xFF262626)
val AdminGreen = Color(0xFF22C55E)
val AdminGreenSoft = Color(0xFF86EFAC)
val AdminDanger = Color(0xFFEF4444)
val AdminMuted = Color(0xFFA1A1AA)

private val AdminColors = darkColorScheme(
    primary = AdminGreen,
    onPrimary = Color(0xFF04110A),
    primaryContainer = Color(0xFF11351F),
    onPrimaryContainer = Color(0xFFDCFCE7),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF04121F),
    tertiary = Color(0xFF60A5FA),
    background = AdminBackground,
    onBackground = Color(0xFFF4F4F5),
    surface = AdminSurface,
    onSurface = Color(0xFFE4E4E7),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = AdminMuted,
    outline = AdminLine,
    error = AdminDanger,
    onError = Color(0xFF1A0505)
)

// Плотная типографика: данные должны читаться с телефона.
private val AdminTypography = Typography(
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

private val AdminShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun CipherAdminTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AdminColors,
        typography = AdminTypography,
        shapes = AdminShapes,
        content = content
    )
}
