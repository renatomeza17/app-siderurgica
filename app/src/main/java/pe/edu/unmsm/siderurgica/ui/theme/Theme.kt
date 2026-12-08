package pe.edu.unmsm.siderurgica.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class DashboardPalette(
    val success: Color,
    val warning: Color,
    val purchase: Color,
    val chartPrimary: Color,
    val chartSecondary: Color
)

/** Colores semánticos para estados (badges, avisos, indicadores de stock). */
data class StatusPalette(
    val success: Color, val onSuccess: Color, val successContainer: Color,
    val warning: Color, val onWarning: Color, val warningContainer: Color,
    val danger: Color, val onDanger: Color, val dangerContainer: Color,
)

val LocalDashboardPalette = staticCompositionLocalOf {
    DashboardPalette(
        success = Color(0xFF167A4B),
        warning = Color(0xFFF59E0B),
        purchase = Color(0xFFF97316),
        chartPrimary = Color(0xFF7C3AED),
        chartSecondary = Color(0xFF06B6D4)
    )
}

private val LightDashboardPalette = DashboardPalette(
    success = Color(0xFF167A4B),
    warning = Color(0xFFF59E0B),
    purchase = Color(0xFFF97316),
    chartPrimary = Color(0xFF7C3AED),
    chartSecondary = Color(0xFF06B6D4)
)

private val DarkDashboardPalette = DashboardPalette(
    success = Color(0xFF6DDBA1),
    warning = Color(0xFFFFC24B),
    purchase = Color(0xFFFFA66E),
    chartPrimary = Color(0xFFC4B5FD),
    chartSecondary = Color(0xFF67E8F9)
)

private val LightStatus = StatusPalette(
    success = Color(0xFF167A4B), onSuccess = Color(0xFF0B3D25), successContainer = Color(0xFFD5F2E2),
    warning = Color(0xFFB26A00), onWarning = Color(0xFF4A2C00), warningContainer = Color(0xFFFFEBC7),
    danger = Color(0xFFBA1A1A), onDanger = Color(0xFF5C0A0A), dangerContainer = Color(0xFFFFDAD6),
)

private val DarkStatus = StatusPalette(
    success = Color(0xFF6DDBA1), onSuccess = Color(0xFFD5F2E2), successContainer = Color(0xFF14462E),
    warning = Color(0xFFFFC24B), onWarning = Color(0xFFFFEBC7), warningContainer = Color(0xFF553A00),
    danger = Color(0xFFFFB4AB), onDanger = Color(0xFFFFDAD6), dangerContainer = Color(0xFF7A1C17),
)

val LocalStatusPalette = staticCompositionLocalOf { LightStatus }

private val Light = lightColorScheme(
    primary = Color(0xFF174C61), onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EAF0), onPrimaryContainer = Color(0xFF103544),
    secondary = Color(0xFF795400), onSecondary = Color.White,
    // Usado por M3 en chips seleccionados y el indicador de la barra inferior.
    secondaryContainer = Color(0xFFCFE3EB), onSecondaryContainer = Color(0xFF0F3343),
    tertiary = Color(0xFF3D5A80), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE6F5), onTertiaryContainer = Color(0xFF14253D),
    background = Color(0xFFF3F6F8), onBackground = Color(0xFF172B36),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF172B36),
    surfaceVariant = Color(0xFFE7EDF0), onSurfaceVariant = Color(0xFF4F6470),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFB),
    surfaceContainer = Color(0xFFEFF3F5),
    surfaceContainerHigh = Color(0xFFE8EEF1),
    surfaceContainerHighest = Color(0xFFE1E8EC),
    outline = Color(0xFF718590), outlineVariant = Color(0xFFD3DCE1),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9CCDDD), onPrimary = Color(0xFF073544),
    primaryContainer = Color(0xFF174C61), onPrimaryContainer = Color(0xFFD6EAF0),
    secondary = Color(0xFFFFD077), onSecondary = Color(0xFF422D00),
    secondaryContainer = Color(0xFF24495A), onSecondaryContainer = Color(0xFFD6EAF0),
    tertiary = Color(0xFFB4C8E8), onTertiary = Color(0xFF14253D),
    tertiaryContainer = Color(0xFF2B4466), onTertiaryContainer = Color(0xFFDCE6F5),
    background = Color(0xFF0F1C24), onBackground = Color(0xFFE1EAF0),
    surface = Color(0xFF162630), onSurface = Color(0xFFE1EAF0),
    surfaceVariant = Color(0xFF263C47), onSurfaceVariant = Color(0xFFB7C9D2),
    surfaceContainerLowest = Color(0xFF0B161D),
    surfaceContainerLow = Color(0xFF14232C),
    surfaceContainer = Color(0xFF182A34),
    surfaceContainerHigh = Color(0xFF1F323D),
    surfaceContainerHighest = Color(0xFF293D48),
    outline = Color(0xFF8A9EA8), outlineVariant = Color(0xFF344A55),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

private val AppTypography = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp),
    )
}

@Composable fun SteelTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalDashboardPalette provides if (dark) DarkDashboardPalette else LightDashboardPalette,
        LocalStatusPalette provides if (dark) DarkStatus else LightStatus,
    ) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            shapes = AppShapes,
            typography = AppTypography,
            content = content
        )
    }
}
