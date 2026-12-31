package com.ubodigat.ticketsystem.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ubodigat.ticketsystem.core.datastore.ThemeMode

// Farben aus Ticket-System-web app/web/css/01-tokens.css (Plan v2 §3). Primaer: Indigo/Violett wie --primary-grad.

private val LightColors = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF2E1065),
    tertiary = Color(0xFF075FBF),
    onTertiary = Color.White,
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF6F7FB),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF1F8),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF8FAFC),
    surfaceContainerHigh = Color(0xFFEEF1F8),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = Color(0xFF94A3B8),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF4338CA),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFFC4B5FD),
    onSecondary = Color(0xFF2E1065),
    secondaryContainer = Color(0xFF5B21B6),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = Color(0xFF60A5FA),
    onTertiary = Color(0xFF0B1B33),
    background = Color(0xFF0B0F1A),
    onBackground = Color(0xFFE8ECF1),
    surface = Color(0xFF0B0F1A),
    onSurface = Color(0xFFE8ECF1),
    surfaceVariant = Color(0xFF1F263A),
    onSurfaceVariant = Color(0xFFA7B0C4),
    surfaceContainerLowest = Color(0xFF080B14),
    surfaceContainerLow = Color(0xFF131A2A),
    surfaceContainer = Color(0xFF1B2133),
    surfaceContainerHigh = Color(0xFF242B40),
    surfaceContainerHighest = Color(0xFF2B3349),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF2B3349),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
)

/** Semantische Farben der Weboberflaeche (--success, --warning, --danger, --info, --wait). */
@Immutable
data class SemanticColors(
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val wait: Color,
    val neutral: Color,
)

private val LightSemantic = SemanticColors(
    success = Color(0xFF059669), warning = Color(0xFFD97706), danger = Color(0xFFDC2626),
    info = Color(0xFF2563EB), wait = Color(0xFF7E22CE), neutral = Color(0xFF64748B),
)
private val DarkSemantic = SemanticColors(
    success = Color(0xFF10B981), warning = Color(0xFFF59E0B), danger = Color(0xFFEF4444),
    info = Color(0xFF3B82F6), wait = Color(0xFFA855F7), neutral = Color(0xFF94A3B8),
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemantic }

// Radien wie --radius-sm/-control/-md/-lg
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TicketTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    accentColor: String? = null,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val baseColors: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    val accent = accentColor?.takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) }
        ?.let { Color(android.graphics.Color.parseColor(it)) }
    val colors = if ((!dynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) && accent != null) {
        val onAccent = if (accent.luminance() > 0.35f) Color.Black else Color.White
        val container = lerp(accent, if (dark) Color.Black else Color.White, if (dark) 0.55f else 0.78f)
        val onContainer = if (container.luminance() > 0.35f) Color.Black else Color.White
        // Auch secondary/tertiary aus der Akzentfarbe ableiten: NavigationBar-Indikator, FilterChips und
        // Tonal-Buttons nutzen secondaryContainer und waeren sonst weiter in der Basisfarbe (lila).
        baseColors.copy(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = container,
            onPrimaryContainer = onContainer,
            secondary = accent,
            onSecondary = onAccent,
            secondaryContainer = container,
            onSecondaryContainer = onContainer,
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = container,
            onTertiaryContainer = onContainer,
            surfaceTint = accent,
            inversePrimary = lerp(accent, if (dark) Color.Black else Color.White, 0.3f),
        )
    } else baseColors
    CompositionLocalProvider(LocalSemanticColors provides if (dark) DarkSemantic else LightSemantic) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = MotionScheme.standard(),
            shapes = AppShapes,
            content = content,
        )
    }
}
