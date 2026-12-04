package com.ai.rankboard.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ai.rankboard.data.ThemeMode

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF2F55D4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8EDFF),
    onPrimaryContainer = Color(0xFF18317F),
    secondary = Color(0xFFC9861E),
    onSecondary = Color(0xFF302100),
    secondaryContainer = Color(0xFFFFF0C9),
    onSecondaryContainer = Color(0xFF5B3E02),
    tertiary = Color(0xFF7A4E9F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF0E7FA),
    onTertiaryContainer = Color(0xFF4C2A6B),
    error = Color(0xFFB53A38),
    background = Color(0xFFF3F5F9),
    onBackground = Color(0xFF171B26),
    surface = Color(0xFFF8F9FC),
    onSurface = Color(0xFF171B26),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F8FB),
    surfaceContainer = Color(0xFFEFF2F7),
    surfaceContainerHigh = Color(0xFFE8ECF3),
    surfaceContainerHighest = Color(0xFFDEE5EF),
    surfaceVariant = Color(0xFFE1E7F0),
    onSurfaceVariant = Color(0xFF5B6578),
    outline = Color(0xFF8B96A9),
    outlineVariant = Color(0xFFD5DCE7),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFA9BCFF),
    onPrimary = Color(0xFF132B78),
    primaryContainer = Color(0xFF243E92),
    onPrimaryContainer = Color(0xFFDEE5FF),
    secondary = Color(0xFFFFC66A),
    onSecondary = Color(0xFF412D00),
    secondaryContainer = Color(0xFF5E4200),
    onSecondaryContainer = Color(0xFFFFE1A7),
    tertiary = Color(0xFFD8B4FE),
    onTertiary = Color(0xFF46206B),
    tertiaryContainer = Color(0xFF533073),
    onTertiaryContainer = Color(0xFFF0DAFF),
    error = Color(0xFFFFB4AB),
    background = Color(0xFF0F1219),
    onBackground = Color(0xFFE8EBF2),
    surface = Color(0xFF141821),
    onSurface = Color(0xFFE8EBF2),
    surfaceContainerLowest = Color(0xFF11151D),
    surfaceContainerLow = Color(0xFF171C26),
    surfaceContainer = Color(0xFF1D2330),
    surfaceContainerHigh = Color(0xFF242B39),
    surfaceContainerHighest = Color(0xFF2C3445),
    surfaceVariant = Color(0xFF293243),
    onSurfaceVariant = Color(0xFFB4BDCD),
    outline = Color(0xFF8590A3),
    outlineVariant = Color(0xFF394456),
)

private val RankboardTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 27.sp,
        lineHeight = 33.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp,
    ),
)

private val RankboardShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

@Composable
fun RankboardTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            if (darkTheme) {
                androidx.compose.material3.dynamicDarkColorScheme(context)
            } else {
                androidx.compose.material3.dynamicLightColorScheme(context)
            }
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = RankboardTypography,
        shapes = RankboardShapes,
        content = content,
    )
}
