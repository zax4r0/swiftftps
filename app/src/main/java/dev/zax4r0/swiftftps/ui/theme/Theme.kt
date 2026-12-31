package dev.zax4r0.swiftftps.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

internal val LocalStatusColors = compositionLocalOf { LightStatusColors }
internal val LocalIsDarkTheme = compositionLocalOf { false }
internal val LocalAppTextStyles = compositionLocalOf<AppTextStyles> {
    error("SwiftFtpsTheme is not installed")
}

/**
 * Convenience accessors for semantic status colors, monospace text styles,
 * reduced-motion state, and active dark-theme override provided by [SwiftFtpsTheme].
 */
object SwiftFtpsThemeTokens {
    val status: StatusColors
        @Composable @ReadOnlyComposable get() = LocalStatusColors.current

    val text: AppTextStyles
        @Composable @ReadOnlyComposable get() = LocalAppTextStyles.current

    val reducedMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current

    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalIsDarkTheme.current
}

/** Returns true when Material You dynamic color is available (Android 12 / API 31+). */
fun isDynamicColorSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Blue Seed (#1660A5) Material 3 Expressive theme for SwiftFTPS.
 * Uses Material You dynamic color on Android 12+ with complete fallback palette,
 * optional AMOLED black surfaces, and system bar icon tint syncing.
 * Matches my-designs/android.md §10 across all zax4r0 apps.
 */
@Composable
fun SwiftFtpsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    amoledBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current

    var colorScheme = when {
        dynamicColor && isDynamicColorSupported() ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> FallbackDarkColors
        else -> FallbackLightColors
    }
    if (darkTheme && amoledBlack) {
        colorScheme = colorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF08080A),
            surfaceContainer = Color(0xFF0E0E10),
            surfaceContainerHigh = Color(0xFF18181B),
            surfaceContainerHighest = Color(0xFF222226),
        )
    }

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val typography = remember(context) { appTypography(AppFonts.uiFamily(context)) }
    val textStyles = remember(context) { appTextStyles(AppFonts.monoFamily(context)) }
    val reducedMotion = rememberReducedMotion()

    CompositionLocalProvider(
        LocalStatusColors provides if (darkTheme) DarkStatusColors else LightStatusColors,
        LocalAppTextStyles provides textStyles,
        LocalReducedMotion provides reducedMotion,
        LocalIsDarkTheme provides darkTheme,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = AppShapes,
            typography = typography,
            content = content,
        )
    }
}
