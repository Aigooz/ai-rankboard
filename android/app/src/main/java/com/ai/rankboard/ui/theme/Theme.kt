package com.ai.rankboard.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.ai.rankboard.data.ThemeMode

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF4E5BD6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9ECFF),
    onPrimaryContainer = Color(0xFF1B2470),
    secondary = Color(0xFFB4780C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7E9F7),
    onSecondaryContainer = Color(0xFF2A3168),
    tertiary = Color(0xFF1F9D6B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6F5E7),
    onTertiaryContainer = Color(0xFF0B3D28),
    error = Color(0xFFB3261E),
    onError = Color.White,
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF14161B),
    surface = Color(0xFFFAFBFC),
    onSurface = Color(0xFF14161B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F7FA),
    surfaceContainer = Color(0xFFEEF0F4),
    surfaceContainerHigh = Color(0xFFE7EAF0),
    surfaceContainerHighest = Color(0xFFDDE2EA),
    surfaceVariant = Color(0xFFE3E6EC),
    onSurfaceVariant = Color(0xFF5A6069),
    outline = Color(0xFF8A9099),
    outlineVariant = Color(0xFFE2E5EB),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF7C8CF8),
    onPrimary = Color(0xFF0A0F2C),
    primaryContainer = Color(0xFF242C55),
    onPrimaryContainer = Color(0xFFDCE2FF),
    secondary = Color(0xFFF2C24B),
    onSecondary = Color(0xFF241A00),
    secondaryContainer = Color(0xFF20263F),
    onSecondaryContainer = Color(0xFFD7DDFB),
    tertiary = Color(0xFF7FD8B4),
    onTertiary = Color(0xFF062A1C),
    tertiaryContainer = Color(0xFF16342A),
    onTertiaryContainer = Color(0xFFC9F5DF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    background = Color(0xFF0B0C0F),
    onBackground = Color(0xFFEDEFF4),
    surface = Color(0xFF0F1115),
    onSurface = Color(0xFFEDEFF4),
    surfaceContainerLowest = Color(0xFF14161C),
    surfaceContainerLow = Color(0xFF171A21),
    surfaceContainer = Color(0xFF1B1E26),
    surfaceContainerHigh = Color(0xFF22262F),
    surfaceContainerHighest = Color(0xFF2A2F39),
    surfaceVariant = Color(0xFF24272F),
    onSurfaceVariant = Color(0xFF9AA1B0),
    outline = Color(0xFF6B7280),
    outlineVariant = Color(0xFF2A2E37),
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
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            view.context.findActivity()?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = RankboardTypography,
        shapes = RankboardShapes,
        content = content,
    )
}
