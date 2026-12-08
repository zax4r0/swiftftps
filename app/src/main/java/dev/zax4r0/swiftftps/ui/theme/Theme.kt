package dev.zax4r0.swiftftps.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ExpressiveDarkScheme = darkColorScheme(
    primary = Color(0xFFBDC3FF),
    onPrimary = Color(0xFF202C78),
    primaryContainer = Color(0xFF2D376E),
    onPrimaryContainer = Color(0xFFE0E5FF),
    secondary = Color(0xFFC2C6DC),
    onSecondary = Color(0xFF292F45),
    secondaryContainer = Color(0xFF404665),
    onSecondaryContainer = Color(0xFFD7DDFA),
    tertiary = Color(0xFFD3BFE8),
    onTertiary = Color(0xFF39294B),
    tertiaryContainer = Color(0xFF504063),
    onTertiaryContainer = Color(0xFFEFDBFF),
    surface = Color(0xFF151622),
    onSurface = Color(0xFFE8E8FA),
    surfaceContainerLowest = Color(0xFF10111A),
    surfaceContainerLow = Color(0xFF202232),
    surfaceContainer = Color(0xFF252737),
    surfaceContainerHigh = Color(0xFF303244),
    surfaceContainerHighest = Color(0xFF393B50),
)

private val ExpressiveLightScheme = lightColorScheme(
    primary = Color(0xFF3C48AD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E5FF),
    onPrimaryContainer = Color(0xFF151E53),
    secondary = Color(0xFF515976),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7DDFA),
    onSecondaryContainer = Color(0xFF182038),
    tertiary = Color(0xFF67587B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFEFDBFF),
    onTertiaryContainer = Color(0xFF221534),
    surface = Color(0xFFFBF9FF),
    onSurface = Color(0xFF161B33),
    surfaceContainerLow = Color(0xFFF0F1F8),
    surfaceContainer = Color(0xFFE9EBF5),
    surfaceContainerHigh = Color(0xFFE1E3EF),
    surfaceContainerHighest = Color(0xFFDCDDEA),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

private val ExpressiveTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.25).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
    ),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SwiftFtpsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialExpressiveTheme(
        colorScheme = if (darkTheme) ExpressiveDarkScheme else ExpressiveLightScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ExpressiveShapes,
        typography = ExpressiveTypography,
        content = content,
    )
}
