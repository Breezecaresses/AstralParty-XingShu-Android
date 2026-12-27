package app.xingshu.installer

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

enum class ThemeBrightnessMode(val prefValue: String, val labelZh: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "纸 · 浅色"),
    DARK("dark", "夜 · 深色"),
    ;

    companion object {
        fun fromPref(value: String?): ThemeBrightnessMode =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

/**
 * Exact XingShu UI v2 ("纸 / 夜" — Paper / Night) color tokens synced 1:1 with
 * Desktop XingShu Hub (AstralParty-Hub/src/xs/tokens.css).
 */
@Immutable
data class XsColors(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val raised: Color,
    val well: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val onRaised: Color,
    val onRaised2: Color,
    val line: Color,
    val outline: Color,
    val outlineStrong: Color,
    val primaryBg: Color,
    val primaryFg: Color,
    val tile: Color,
    val tileFg: Color,
    val dock: Color,
    val hover: Color,
    val press: Color,
    val pink: Color,
    val pinkText: Color,
    val pinkOnRaised: Color,
    val onPink: Color,
    val yellow: Color,
    val onYellow: Color,
    val tagBg: Color,
    val tagFg: Color,
    val noteBg: Color,
    val noteFg: Color,
    val noteLine: Color,
    val cellOn: Color,
    val cellOnFg: Color,
    val cellOff: Color,
    val cellOffFg: Color,
    val cellOffGlyph: Color,
    val cellBlank: Color,
    val switchOn: Color,
    val switchOnKnob: Color,
    val switchOff: Color,
    val okBg: Color,
    val okFg: Color,
    val okBorder: Color,
    val catToolBg: Color,
    val catToolFg: Color,
    val catSkinBg: Color,
    val catSkinFg: Color,
    val catCardBg: Color,
    val catCardFg: Color,
    val catVoiceBg: Color,
    val catVoiceFg: Color,
)

val LightXsColors = XsColors(
    isDark = false,
    bg = Color(0xFFF7F5FA),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFF221E2E),
    well = Color(0xFF221E2E),
    text = Color(0xFF221E2E),
    text2 = Color(0xFF37324A),
    text3 = Color(0xFF5E5870),
    onRaised = Color(0xFFFFFFFF),
    onRaised2 = Color(0xFFCFC8E0),
    line = Color(0xFFE4DFEC),
    outline = Color(0xFF8A829E),
    outlineStrong = Color(0xFF221E2E),
    primaryBg = Color(0xFF221E2E),
    primaryFg = Color(0xFFFFFFFF),
    tile = Color(0xFFECE7F5),
    tileFg = Color(0xFF37324A),
    dock = Color(0xFF221E2E),
    hover = Color(0x0F221E2E),
    press = Color(0x1C221E2E),
    pink = Color(0xFFD81F68),
    pinkText = Color(0xFFC4175B),
    pinkOnRaised = Color(0xFFFF6BA0),
    onPink = Color(0xFFFFFFFF),
    yellow = Color(0xFFFFC83D),
    onYellow = Color(0xFF221E2E),
    tagBg = Color(0xFFFFE7A3),
    tagFg = Color(0xFF5C3F00),
    noteBg = Color(0xFFFFE7A3),
    noteFg = Color(0xFF3E2A00),
    noteLine = Color(0xFFE5C56B),
    cellOn = Color(0xFF221E2E),
    cellOnFg = Color(0xFFFFFFFF),
    cellOff = Color(0xFFECE7F5),
    cellOffFg = Color(0xFF5E5870),
    cellOffGlyph = Color(0xFF7D7596),
    cellBlank = Color(0xFFF1EEF7),
    switchOn = Color(0xFF221E2E),
    switchOnKnob = Color(0xFFFFC83D),
    switchOff = Color(0xFF8A829E),
    okBg = Color(0xFFE5F6EF),
    okFg = Color(0xFF127857),
    okBorder = Color(0xFF9DD9C3),
    catToolBg = Color(0xFFE2DAF2),
    catToolFg = Color(0xFF37304E),
    catSkinBg = Color(0xFFFFE7A3),
    catSkinFg = Color(0xFF5C3F00),
    catCardBg = Color(0xFFF9D3E2),
    catCardFg = Color(0xFF8E1245),
    catVoiceBg = Color(0xFFC9BCE8),
    catVoiceFg = Color(0xFF2B2340),
)

val DarkXsColors = XsColors(
    isDark = true,
    bg = Color(0xFF14111C),
    surface = Color(0xFF1F1B2B),
    raised = Color(0xFF2A2539),
    well = Color(0xFF0D0B13),
    text = Color(0xFFF4F1F9),
    text2 = Color(0xFFD9D4E6),
    text3 = Color(0xFFB3ACC6),
    onRaised = Color(0xFFFFFFFF),
    onRaised2 = Color(0xFFCFC8E0),
    line = Color(0xFF2D2839),
    outline = Color(0xFF6E6787),
    outlineStrong = Color(0xFFB3ACC6),
    primaryBg = Color(0xFFF4F1F9),
    primaryFg = Color(0xFF14111C),
    tile = Color(0xFF2A2539),
    tileFg = Color(0xFFD9D4E6),
    dock = Color(0xFF342E47),
    hover = Color(0x14F4F1F9),
    press = Color(0x24F4F1F9),
    pink = Color(0xFFD81F68),
    pinkText = Color(0xFFFF6BA0),
    pinkOnRaised = Color(0xFFFF6BA0),
    onPink = Color(0xFFFFFFFF),
    yellow = Color(0xFFFFC83D),
    onYellow = Color(0xFF221E2E),
    tagBg = Color(0xFFFFE7A3),
    tagFg = Color(0xFF5C3F00),
    noteBg = Color(0xFF2A2412),
    noteFg = Color(0xFFFFDD80),
    noteLine = Color(0xFF4D3F14),
    cellOn = Color(0xFF3B3450),
    cellOnFg = Color(0xFFFFFFFF),
    cellOff = Color(0xFF1E1A2A),
    cellOffFg = Color(0xFFA79FBD),
    cellOffGlyph = Color(0xFF7D7596),
    cellBlank = Color(0xFF181522),
    switchOn = Color(0xFFF4F1F9),
    switchOnKnob = Color(0xFF14111C),
    switchOff = Color(0xFF7D7596),
    okBg = Color(0xFF122C24),
    okFg = Color(0xFF5EE2B7),
    okBorder = Color(0xFF235947),
    catToolBg = Color(0xFF2B253D),
    catToolFg = Color(0xFFD9D2EC),
    catSkinBg = Color(0xFF66420F),
    catSkinFg = Color(0xFFFFDF85),
    catCardBg = Color(0xFF5A1F3B),
    catCardFg = Color(0xFFFFB0CD),
    catVoiceBg = Color(0xFF55488A),
    catVoiceFg = Color(0xFFF0EBFF),
)

val LocalXsColors = staticCompositionLocalOf { LightXsColors }

val XsPalette: XsColors
    @Composable get() = LocalXsColors.current

/**
 * Resolves the Desktop Hub v2 ("纸 / 夜") token set.
 * Existing default presets ("azure" / "paper" / "obsidian") render the canonical
 * Paper/Night ink-pink-yellow aesthetic; explicit custom/accent selections tint
 * only the secondary accent mark while keeping the clean editorial Paper/Night structure.
 */
fun resolveXsColors(
    themeId: String,
    customHex: String,
    isDark: Boolean,
): XsColors {
    val base = if (isDark) DarkXsColors else LightXsColors
    val id = themeId.trim().lowercase()
    if (id.isEmpty() || id == "azure" || id == "paper" || id == "obsidian") {
        return base
    }
    val seedHex = if (id == "custom") {
        ThemePalette.normalizeHex(customHex)
    } else {
        ThemePalette.formatHex(ThemePalette.byId(id).primary)
    }
    val customAccent = Color(ThemePalette.parseHexColor(seedHex))
    val accentText = if (isDark) {
        Color(ThemePalette.fromCustomHex(seedHex, true).accentInk)
    } else {
        Color(ThemePalette.fromCustomHex(seedHex, false).accentInk)
    }
    val onAccent = if (customAccent.luminance() > 0.56f) Color(0xFF221E2E) else Color.White
    return base.copy(
        pink = customAccent,
        pinkText = accentText,
        pinkOnRaised = if (isDark) accentText else customAccent,
        onPink = onAccent,
    )
}

/**
 * Editorial Serif display headings paired with crisp Sans UI body and global tabular numerals.
 */
private val XingShuTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 30.sp,
        fontWeight = FontWeight.Black,
        lineHeight = 38.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 26.sp,
        fontWeight = FontWeight.Black,
        lineHeight = 34.sp,
        letterSpacing = 0.15.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 22.sp,
        fontWeight = FontWeight.Black,
        lineHeight = 29.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 25.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
    ),
)

/**
 * Desktop Hub v2 squared-off shape geometry (--xs-r-cell=6, --xs-r-tile=10..11,
 * --xs-r-btn=12, --xs-r-launch=16, --xs-r-card=22).
 */
private val XingShuShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

fun buildXingShuColorScheme(
    themeId: String,
    customHex: String,
    isDark: Boolean,
): ColorScheme {
    val xs = resolveXsColors(themeId, customHex, isDark)
    return if (isDark) {
        darkColorScheme(
            primary = xs.primaryBg,
            onPrimary = xs.primaryFg,
            primaryContainer = xs.tile,
            onPrimaryContainer = xs.text,
            secondary = xs.pink,
            onSecondary = xs.onPink,
            secondaryContainer = xs.tile,
            onSecondaryContainer = xs.tileFg,
            tertiary = xs.yellow,
            onTertiary = xs.onYellow,
            tertiaryContainer = xs.noteBg,
            onTertiaryContainer = xs.noteFg,
            background = xs.bg,
            onBackground = xs.text,
            surface = xs.surface,
            onSurface = xs.text,
            surfaceVariant = xs.tile,
            onSurfaceVariant = xs.text3,
            surfaceContainerLowest = xs.bg,
            surfaceContainerLow = xs.tile,
            surfaceContainer = xs.surface,
            surfaceContainerHigh = xs.raised,
            surfaceContainerHighest = xs.dock,
            outline = xs.outline,
            outlineVariant = xs.line,
            error = xs.pinkText,
            onError = xs.onPink,
            errorContainer = xs.noteBg,
            onErrorContainer = xs.noteFg,
        )
    } else {
        lightColorScheme(
            primary = xs.primaryBg,
            onPrimary = xs.primaryFg,
            primaryContainer = xs.tile,
            onPrimaryContainer = xs.text,
            secondary = xs.pink,
            onSecondary = xs.onPink,
            secondaryContainer = xs.tile,
            onSecondaryContainer = xs.tileFg,
            tertiary = xs.yellow,
            onTertiary = xs.onYellow,
            tertiaryContainer = xs.noteBg,
            onTertiaryContainer = xs.noteFg,
            background = xs.bg,
            onBackground = xs.text,
            surface = xs.surface,
            onSurface = xs.text,
            surfaceVariant = xs.tile,
            onSurfaceVariant = xs.text3,
            surfaceContainerLowest = xs.surface,
            surfaceContainerLow = xs.tile,
            surfaceContainer = xs.surface,
            surfaceContainerHigh = xs.tile,
            surfaceContainerHighest = xs.line,
            outline = xs.outline,
            outlineVariant = xs.line,
            error = xs.pinkText,
            onError = xs.onPink,
            errorContainer = xs.noteBg,
            onErrorContainer = xs.noteFg,
        )
    }
}

@Composable
fun XingShuTheme(
    themeId: String,
    customHex: String,
    brightnessMode: ThemeBrightnessMode,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (brightnessMode) {
        ThemeBrightnessMode.SYSTEM -> systemDark || themeId.equals("obsidian", ignoreCase = true)
        ThemeBrightnessMode.LIGHT -> false
        ThemeBrightnessMode.DARK -> true
    }
    val xsColors = resolveXsColors(themeId, customHex, effectiveDark)
    val scheme = buildXingShuColorScheme(themeId, customHex, effectiveDark)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !effectiveDark
                controller.isAppearanceLightNavigationBars = !effectiveDark
            }
        }
    }
    CompositionLocalProvider(LocalXsColors provides xsColors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = XingShuTypography,
            shapes = XingShuShapes,
            content = content,
        )
    }
}
