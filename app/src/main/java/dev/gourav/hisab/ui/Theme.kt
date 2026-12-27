package dev.gourav.hisab.ui

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.gourav.hisab.R
import dev.gourav.hisab.core.MoneyStyle
import dev.gourav.hisab.data.Palette
import dev.gourav.hisab.data.ThemeMode

/**
 * Nine named colours, and nothing else. [accent] marks what can be acted on and what is happening today;
 * [alert] appears only when a limit has been passed.
 */
@Immutable
data class Ink(
    val paper: Color, val raised: Color, val ink: Color, val soft: Color, val line: Color,
    val accent: Color, val onAccent: Color, val wash: Color, val good: Color, val alert: Color, val dark: Boolean,
)

private fun light(paper: Long, ink: Long, soft: Long, line: Long, accent: Long, wash: Long) =
    Ink(Color(paper), Color.White, Color(ink), Color(soft), Color(line), Color(accent), Color.White, Color(wash), Color(0xFF2B7355), Color(0xFFB0412F), false)

private fun dark(paper: Long, raised: Long, ink: Long, soft: Long, line: Long, accent: Long, on: Long, wash: Long) =
    Ink(Color(paper), Color(raised), Color(ink), Color(soft), Color(line), Color(accent), Color(on), Color(wash), Color(0xFF7CC7A4), Color(0xFFF0998B), true)

/** Named after things from Bengal: indigo, tea, lotus, night jasmine, and autumn kash grass. */
private val palettes = mapOf(
    Palette.NEEL to (light(0xFFF3F5FA, 0xFF1B2142, 0xFF5E6687, 0xFFDDE1ED, 0xFF3D4F9F, 0xFFE0E5F6) to dark(0xFF14172A, 0xFF1E2239, 0xFFE7E9F6, 0xFF9EA5C4, 0xFF2C3152, 0xFFA9B6F4, 0xFF141A3A, 0xFF2B3259)),
    Palette.CHA to (light(0xFFF2F6F2, 0xFF1A2A21, 0xFF586C60, 0xFFDAE3DB, 0xFF35684A, 0xFFDCEAE0) to dark(0xFF121A16, 0xFF1B2520, 0xFFE4EDE7, 0xFF98AB9F, 0xFF28352E, 0xFF9CCFB0, 0xFF10261A, 0xFF24392D)),
    Palette.PADMA to (light(0xFFF9F4F7, 0xFF331C2A, 0xFF785D6C, 0xFFEBDEE5, 0xFF96416B, 0xFFF3DFE9) to dark(0xFF1C1419, 0xFF281D24, 0xFFF3E6EC, 0xFFB69DA9, 0xFF3A2A33, 0xFFE9A5C4, 0xFF3A1228, 0xFF45283A)),
    Palette.SHIULI to (light(0xFFF8F8F7, 0xFF2A2521, 0xFF6B645D, 0xFFE4E3DF, 0xFFA84A12, 0xFFF9E4D5) to dark(0xFF181614, 0xFF24211E, 0xFFF1ECE7, 0xFFADA49B, 0xFF35302B, 0xFFF2AE7E, 0xFF3A1B05, 0xFF44301F)),
    Palette.KASH to (light(0xFFF4F6F7, 0xFF1F252A, 0xFF5E6871, 0xFFDFE3E7, 0xFF3F4E5C, 0xFFE1E7EB) to dark(0xFF14171A, 0xFF1E2327, 0xFFE8ECEF, 0xFF9DA7B0, 0xFF2E353B, 0xFFC2CED9, 0xFF1B242C, 0xFF303A43)),
)

/** Muted hues for category and account icons. They support the name beside them and never stand alone. */
val markColors = listOf(
    0xFF4F8A6B, 0xFFB8683A, 0xFF3F7CAC, 0xFF9A7D26, 0xFF8A5FA8, 0xFF8C6A54, 0xFFB08A1C, 0xFF5B67B8, 0xFFB8566A, 0xFFA84E92, 0xFF2F8790, 0xFF6B7482,
).map { Color(it) }

@Composable
fun markColor(index: Int): Color = markColors[Math.floorMod(index, markColors.size)].let { if (LocalInk.current.dark) lerp(it, Color.White, 0.38f) else it }

val LocalInk = staticCompositionLocalOf { palettes.getValue(Palette.NEEL).first }
val LocalMoney = staticCompositionLocalOf { MoneyStyle() }
val LocalCompact = staticCompositionLocalOf { false }

private val Anek = FontFamily(
    Font(R.font.anek_light, FontWeight.Light), Font(R.font.anek_regular, FontWeight.Normal),
    Font(R.font.anek_medium, FontWeight.Medium), Font(R.font.anek_semibold, FontWeight.SemiBold),
)

private fun type(size: Int, line: Int, weight: FontWeight, tabular: Boolean = false) =
    TextStyle(fontFamily = Anek, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, fontFeatureSettings = if (tabular) "tnum" else null)

/** Figures that line up in a column. */
val figures = type(17, 24, FontWeight.Medium, tabular = true)
val figuresSmall = type(14, 20, FontWeight.Normal, tabular = true)

private val typography = Typography(
    displayLarge = type(58, 62, FontWeight.Light), displayMedium = type(42, 48, FontWeight.Light), displaySmall = type(34, 40, FontWeight.Light),
    headlineLarge = type(30, 36, FontWeight.Normal), headlineMedium = type(26, 32, FontWeight.Normal), headlineSmall = type(23, 29, FontWeight.Medium),
    titleLarge = type(21, 28, FontWeight.Medium), titleMedium = type(18, 24, FontWeight.Medium), titleSmall = type(16, 22, FontWeight.Medium),
    bodyLarge = type(17, 24, FontWeight.Normal), bodyMedium = type(15, 21, FontWeight.Normal), bodySmall = type(14, 19, FontWeight.Normal),
    labelLarge = type(16, 20, FontWeight.Medium), labelMedium = type(14, 18, FontWeight.Medium), labelSmall = type(13, 16, FontWeight.Medium),
)

@Composable
fun HisabTheme(mode: ThemeMode, palette: Palette, black: Boolean, money: MoneyStyle, compact: Boolean, content: @Composable () -> Unit) {
    val isDark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val context = LocalContext.current
    val base = if (palette == Palette.WALLPAPER && Build.VERSION.SDK_INT >= 31) {
        val s = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        Ink(s.surface, s.surfaceContainerHigh, s.onSurface, s.onSurfaceVariant, s.outlineVariant, s.primary, s.onPrimary, s.secondaryContainer, if (isDark) Color(0xFF7CC7A4) else Color(0xFF2B7355), if (isDark) Color(0xFFF0998B) else Color(0xFFB0412F), isDark)
    } else (palettes[palette] ?: palettes.getValue(Palette.NEEL)).let { if (isDark) it.second else it.first }
    val ink = if (isDark && black) base.copy(paper = Color.Black, raised = lerp(Color.Black, base.raised, 0.7f)) else base

    val scheme = (if (isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = ink.accent, onPrimary = ink.onAccent, primaryContainer = ink.wash, onPrimaryContainer = ink.ink,
        secondary = ink.accent, onSecondary = ink.onAccent, secondaryContainer = ink.wash, onSecondaryContainer = ink.ink,
        tertiary = ink.good, background = ink.paper, onBackground = ink.ink, surface = ink.paper, onSurface = ink.ink,
        surfaceVariant = ink.wash, onSurfaceVariant = ink.soft, surfaceTint = Color.Transparent,
        surfaceContainerLowest = ink.paper, surfaceContainerLow = ink.raised, surfaceContainer = ink.raised, surfaceContainerHigh = ink.raised, surfaceContainerHighest = ink.wash,
        outline = ink.soft, outlineVariant = ink.line, error = ink.alert, onError = if (isDark) Color.Black else Color.White,
        inverseSurface = ink.ink, inverseOnSurface = ink.paper, inversePrimary = ink.wash,
    )
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !isDark; isAppearanceLightNavigationBars = !isDark }
        }
    }
    CompositionLocalProvider(LocalInk provides ink, LocalMoney provides money, LocalCompact provides compact) {
        MaterialTheme(
            colorScheme = scheme, typography = typography,
            shapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(10.dp), large = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(20.dp)),
            content = content,
        )
    }
}
