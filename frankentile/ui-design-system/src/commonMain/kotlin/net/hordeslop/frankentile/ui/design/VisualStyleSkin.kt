// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.VisualStyle

/**
 * Semantic color slots shared across modern and retro visual styles.
 * Includes bevel, caption gradient, selection, disabled-engraved, and focus
 * tokens so classic desktop skins can style every state without hardcoded colors.
 */
@Immutable
data class FrankenTilePalette(
    val windowBackground: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceSunken: Color,
    val workspaceWell: Color,
    val outline: Color,
    val outlineVariant: Color,
    val ink: Color,
    val secondaryInk: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val raisedHighlight: Color,
    val raisedLight: Color,
    val sunkenShadow: Color,
    val sunkenDarkShadow: Color,
    val activeTitleStart: Color,
    val activeTitleEnd: Color,
    val activeTitleText: Color,
    val inactiveTitleStart: Color,
    val inactiveTitleEnd: Color,
    val inactiveTitleText: Color,
    val selectionFill: Color,
    val selectionText: Color,
    val disabledInk: Color,
    val disabledHighlight: Color,
    val focusRect: Color,
    val queued: Color,
    val inFlight: Color,
    val ready: Color,
    val warning: Color,
    val failed: Color,
)

/** Geometry, stroke, spacing, and sizing metrics for a visual style. */
@Immutable
data class FrankenTileMetrics(
    val cardCornerRadius: Dp,
    val buttonCornerRadius: Dp,
    val fieldCornerRadius: Dp,
    val dialogCornerRadius: Dp,
    val mediaCornerRadius: Dp,
    val borderWidth: Dp,
    val bevelDepth: Dp,
    val screenPadding: Dp,
    val panelGap: Dp,
    val cardPadding: Dp,
    val sectionGap: Dp,
    val controlGap: Dp,
    val buttonGap: Dp,
    val buttonMinHeight: Dp,
    val chipMinHeight: Dp,
    val touchMinHitTarget: Dp,
)

/** Structural UI capability flags allowing skins to adapt control placement cleanly. */
@Immutable
data class FrankenTileCapabilities(
    val supportsCollapsibleContainers: Boolean,
    val prefersPropertySheetSubTabs: Boolean,
    val usesDesktopWindowChrome: Boolean,
    val usesBeveledBorders: Boolean,
    val usesSegmentedProgress: Boolean,
    val usesCheckboxForSwitch: Boolean,
    val usesDottedFocusRect: Boolean,
)

/** Complete active visual skin provided via [LocalFrankenTileSkin]. */
@Immutable
data class FrankenTileSkin(
    val style: VisualStyle,
    val isDark: Boolean,
    val palette: FrankenTilePalette,
    val metrics: FrankenTileMetrics,
    val capabilities: FrankenTileCapabilities,
    val typography: Typography,
    val icons: FrankenTileIconSet,
    val renderer: FrankenTileSkinRenderer,
)

/** Applies OpenType tabular numerals for aligned dimensions, counts, and kudos readouts. */
fun TextStyle.withTabularNumerals(): TextStyle = copy(fontFeatureSettings = "tnum")

val ModernDarkPalette = FrankenTilePalette(
    windowBackground = Color(0xFF111316),
    surface = Color(0xFF181B20),
    surfaceVariant = Color(0xFF1F242C),
    surfaceSunken = Color(0xFF111316),
    workspaceWell = Color(0xFF111316),
    outline = Color(0xFF2A2F38),
    outlineVariant = Color(0xFF22272F),
    ink = Color(0xFFECEFF4),
    secondaryInk = Color(0xFF9BA3B2),
    accent = Color(0xFF2DD4BF),
    onAccent = Color(0xFF08201D),
    accentContainer = Color(0xFF133A36),
    onAccentContainer = Color(0xFF99F6E4),
    raisedHighlight = Color(0xFF2A2F38),
    raisedLight = Color(0xFF1F242C),
    sunkenShadow = Color(0xFF0B0D10),
    sunkenDarkShadow = Color(0xFF050608),
    activeTitleStart = Color(0xFF181B20),
    activeTitleEnd = Color(0xFF1F242C),
    activeTitleText = Color(0xFFECEFF4),
    inactiveTitleStart = Color(0xFF14171C),
    inactiveTitleEnd = Color(0xFF181B20),
    inactiveTitleText = Color(0xFF9BA3B2),
    selectionFill = Color(0xFF133A36),
    selectionText = Color(0xFF2DD4BF),
    disabledInk = Color(0xFF64748B),
    disabledHighlight = Color(0xFF22272F),
    focusRect = Color(0xFF2DD4BF),
    queued = Color(0xFF64748B),
    inFlight = Color(0xFF38BDF8),
    ready = Color(0xFF22C55E),
    warning = Color(0xFFF59E0B),
    failed = Color(0xFFEF4444),
)

val ModernLightPalette = FrankenTilePalette(
    windowBackground = Color(0xFFF3F4F6),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE8ECF1),
    surfaceSunken = Color(0xFFF3F4F6),
    workspaceWell = Color(0xFFF3F4F6),
    outline = Color(0xFFD5DBE3),
    outlineVariant = Color(0xFFE0E4EA),
    ink = Color(0xFF14171C),
    secondaryInk = Color(0xFF5A6373),
    accent = Color(0xFF0F766E),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0xFFCCFBF1),
    onAccentContainer = Color(0xFF115E59),
    raisedHighlight = Color(0xFFFFFFFF),
    raisedLight = Color(0xFFF3F4F6),
    sunkenShadow = Color(0xFFD5DBE3),
    sunkenDarkShadow = Color(0xFF94A3B8),
    activeTitleStart = Color(0xFFFFFFFF),
    activeTitleEnd = Color(0xFFF3F4F6),
    activeTitleText = Color(0xFF14171C),
    inactiveTitleStart = Color(0xFFE8ECF1),
    inactiveTitleEnd = Color(0xFFF3F4F6),
    inactiveTitleText = Color(0xFF5A6373),
    selectionFill = Color(0xFFCCFBF1),
    selectionText = Color(0xFF0F766E),
    disabledInk = Color(0xFF94A3B8),
    disabledHighlight = Color(0xFFFFFFFF),
    focusRect = Color(0xFF0F766E),
    queued = Color(0xFF64748B),
    inFlight = Color(0xFF0284C7),
    ready = Color(0xFF16A34A),
    warning = Color(0xFFD97706),
    failed = Color(0xFFDC2626),
)

val ModernMetrics = FrankenTileMetrics(
    cardCornerRadius = 10.dp,
    buttonCornerRadius = 8.dp,
    fieldCornerRadius = 8.dp,
    dialogCornerRadius = 12.dp,
    mediaCornerRadius = 8.dp,
    borderWidth = 1.dp,
    bevelDepth = 0.dp,
    screenPadding = 16.dp,
    panelGap = 16.dp,
    cardPadding = 16.dp,
    sectionGap = 12.dp,
    controlGap = 10.dp,
    buttonGap = 8.dp,
    buttonMinHeight = 48.dp,
    chipMinHeight = 40.dp,
    touchMinHitTarget = 48.dp,
)

val ModernCapabilities = FrankenTileCapabilities(
    supportsCollapsibleContainers = true,
    prefersPropertySheetSubTabs = false,
    usesDesktopWindowChrome = false,
    usesBeveledBorders = false,
    usesSegmentedProgress = false,
    usesCheckboxForSwitch = false,
    usesDottedFocusRect = false,
)

/** Builds a Typography instance with clean hierarchy matching the active skin. */
fun modernTypography(): Typography = Typography()

/** Maps a [FrankenTilePalette] to a complete Material 3 [ColorScheme] with no purple defaults leaking through. */
fun FrankenTilePalette.toMaterialColorScheme(isDark: Boolean): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = onAccentContainer,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = accentContainer,
        onSecondaryContainer = onAccentContainer,
        background = windowBackground,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = secondaryInk,
        surfaceContainerLowest = windowBackground,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = surfaceVariant,
        outline = outline,
        outlineVariant = outlineVariant,
        error = failed,
        onError = Color.White,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = onAccentContainer,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = accentContainer,
        onSecondaryContainer = onAccentContainer,
        background = windowBackground,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = secondaryInk,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = windowBackground,
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = surfaceVariant,
        outline = outline,
        outlineVariant = outlineVariant,
        error = failed,
        onError = Color.White,
    )
}

fun modernFrankenTileSkin(isDark: Boolean): FrankenTileSkin = FrankenTileSkin(
    style = VisualStyle.MODERN,
    isDark = isDark,
    palette = if (isDark) ModernDarkPalette else ModernLightPalette,
    metrics = ModernMetrics,
    capabilities = ModernCapabilities,
    typography = modernTypography(),
    icons = DefaultFrankenTileIcons,
    renderer = ModernSkinRenderer,
)

/**
 * Resolves the active [FrankenTileSkin] for the selected [VisualStyle] and polarity.
 * New styles (such as Classic Win32 in #142) plug in here without changing feature screens.
 */
fun resolveFrankenTileSkin(
    style: VisualStyle,
    isDark: Boolean,
): FrankenTileSkin = when (style) {
    VisualStyle.MODERN -> modernFrankenTileSkin(isDark)
    // Classic Win32 skin renderer & bevel tokens arrive in #142; preserve selection safely until then.
    VisualStyle.CLASSIC_WIN32 -> modernFrankenTileSkin(isDark).copy(style = VisualStyle.CLASSIC_WIN32)
}

val LocalFrankenTileSkin = staticCompositionLocalOf<FrankenTileSkin> {
    modernFrankenTileSkin(isDark = true)
}
