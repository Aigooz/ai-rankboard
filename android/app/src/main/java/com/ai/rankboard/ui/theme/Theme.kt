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
    primary = Color(0xFF0B5B52),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDEFEA),
    onPrimaryContainer = Color(0xFF073D37),
    secondary = Color(0xFFD49524),
    onSecondary = Color(0xFF342100),
    secondaryContainer = Color(0xFFFFE8B8),
    onSecondaryContainer = Color(0xFF4A3100),
    tertiary = Color(0xFF295F86),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCECF8),
    onTertiaryContainer = Color(0xFF0D344D),
    error = Color(0xFFB3261E),
    background = Color(0xFFF5F4EF),
    onBackground = Color(0xFF17211F),
    surface = Color(0xFFFBFAF6),
    onSurface = Color(0xFF17211F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F7F2),
    surfaceContainer = Color(0xFFF0F0EA),
    surfaceContainerHigh = Color(0xFFE9EAE4),
    surfaceContainerHighest = Color(0xFFE0E4DD),
    surfaceVariant = Color(0xFFDDE3DD),
    onSurfaceVariant = Color(0xFF586661),
    outline = Color(0xFF89958F),
    outlineVariant = Color(0xFFD7DDD6),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF8ED8CD),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF12463F),
    onPrimaryContainer = Color(0xFFB7F0E6),
    secondary = Color(0xFFFFC568),
    onSecondary = Color(0xFF422C00),
    secondaryContainer = Color(0xFF5B4100),
    onSecondaryContainer = Color(0xFFFFE3AF),
    tertiary = Color(0xFF9CCBEA),
    onTertiary = Color(0xFF00344F),
    tertiaryContainer = Color(0xFF174A69),
    onTertiaryContainer = Color(0xFFD1E8F7),
    error = Color(0xFFFFB4AB),
    background = Color(0xFF0A1210),
    onBackground = Color(0xFFE4ECE8),
    surface = Color(0xFF0F1715),
    onSurface = Color(0xFFE4ECE8),
    surfaceContainerLowest = Color(0xFF0D1513),
    surfaceContainerLow = Color(0xFF121C19),
    surfaceContainer = Color(0xFF18221F),
    surfaceContainerHigh = Color(0xFF1E2926),
    surfaceContainerHighest = Color(0xFF26322E),
    surfaceVariant = Color(0xFF25312D),
    onSurfaceVariant = Color(0xFFAEBBB6),
    outline = Color(0xFF7A8782),
    outlineVariant = Color(0xFF303C38),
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
