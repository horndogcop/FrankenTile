// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.TextUnit
import androidx.compose.runtime.remember
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.hordeslop.frankentile.core.model.ContrastLevel
import net.hordeslop.frankentile.core.model.DEFAULT_SEED_COLOR_ARGB
import net.hordeslop.frankentile.core.model.MaterialPaletteVariant
import net.hordeslop.frankentile.core.model.VisualStyle
import net.hordeslop.frankentile.ui.design.resources.Res
import net.hordeslop.frankentile.ui.design.resources.wine_tahoma_bold
import net.hordeslop.frankentile.ui.design.resources.wine_tahoma_regular
import org.jetbrains.compose.resources.Font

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
    val checkboxRowMinHeight: Dp = touchMinHitTarget,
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
    /**
     * When true, state-dependent action buttons (e.g. Pause, Cancel, Resume, Reconcile,
     * Share/Copy/Open, Apply Model Limits, Clear Folder/Defaults) remain rendered in place with
     * `enabled = false` instead of appearing and disappearing as state changes. Platform- or
     * screen-omitted controls (such as relocated About panels) must remain completely omitted.
     */
    val keepDisabledActionsVisible: Boolean = false,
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
    val materialColorScheme: ColorScheme? = null,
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
    checkboxRowMinHeight = 48.dp,
)

val ModernCapabilities = FrankenTileCapabilities(
    supportsCollapsibleContainers = true,
    prefersPropertySheetSubTabs = false,
    usesDesktopWindowChrome = false,
    usesBeveledBorders = false,
    usesSegmentedProgress = false,
    usesCheckboxForSwitch = false,
    usesDottedFocusRect = false,
    keepDisabledActionsVisible = false,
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
        onError = if (failed.luminance() > 0.35f) Color(0xFF0A0C0F) else Color.White,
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

fun modernFrankenTileSkin(
    isDark: Boolean,
    materialPaletteVariant: MaterialPaletteVariant = MaterialPaletteVariant.DEFAULT,
    contrastLevel: ContrastLevel = ContrastLevel.DEFAULT,
    seedColorArgb: Long = DEFAULT_SEED_COLOR_ARGB,
    dynamicColorScheme: ColorScheme? = null,
): FrankenTileSkin {
    val generated = generateModernTheme(
        variant = materialPaletteVariant,
        contrastLevel = contrastLevel,
        seedColorArgb = seedColorArgb,
        isDark = isDark,
        dynamicColorScheme = dynamicColorScheme,
    )
    return FrankenTileSkin(
        style = VisualStyle.MODERN,
        isDark = isDark,
        palette = generated.palette,
        metrics = ModernMetrics,
        capabilities = ModernCapabilities,
        typography = modernTypography(),
        icons = DefaultFrankenTileIcons,
        renderer = ModernSkinRenderer,
        materialColorScheme = generated.colorScheme,
    )
}

val Win32LightPalette = FrankenTilePalette(
    windowBackground = Color(0xFFFFFFFF),
    surface = Color(0xFFC0C0C0),
    surfaceVariant = Color(0xFFDFDFDF),
    surfaceSunken = Color(0xFFFFFFFF),
    workspaceWell = Color(0xFF808080),
    outline = Color(0xFF808080),
    outlineVariant = Color(0xFFDFDFDF),
    ink = Color(0xFF000000),
    secondaryInk = Color(0xFF333333),
    accent = Color(0xFF000080),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0xFF000080),
    onAccentContainer = Color(0xFFFFFFFF),
    raisedHighlight = Color(0xFFFFFFFF),
    raisedLight = Color(0xFFDFDFDF),
    sunkenShadow = Color(0xFF808080),
    sunkenDarkShadow = Color(0xFF000000),
    activeTitleStart = Color(0xFF000080),
    activeTitleEnd = Color(0xFF1084D0),
    activeTitleText = Color(0xFFFFFFFF),
    inactiveTitleStart = Color(0xFF808080),
    inactiveTitleEnd = Color(0xFFB5B5B5),
    inactiveTitleText = Color(0xFFD4D0C8),
    selectionFill = Color(0xFF000080),
    selectionText = Color(0xFFFFFFFF),
    disabledInk = Color(0xFF808080),
    disabledHighlight = Color(0xFFFFFFFF),
    focusRect = Color(0xFF000000),
    queued = Color(0xFF404040),
    inFlight = Color(0xFF000080),
    ready = Color(0xFF005C00),
    warning = Color(0xFF5C4500),
    failed = Color(0xFF800000),
)

val Win32DarkPalette = FrankenTilePalette(
    windowBackground = Color(0xFF14171C),
    surface = Color(0xFF2B2F37),
    surfaceVariant = Color(0xFF3B414D),
    surfaceSunken = Color(0xFF14171C),
    workspaceWell = Color(0xFF14171C),
    outline = Color(0xFF1A1D23),
    outlineVariant = Color(0xFF3B414D),
    ink = Color(0xFFECEFF4),
    secondaryInk = Color(0xFFB5BCC9),
    accent = Color(0xFF7CC4FF),
    onAccent = Color(0xFF0A0C0F),
    accentContainer = Color(0xFF1E40AF),
    onAccentContainer = Color(0xFFECEFF4),
    raisedHighlight = Color(0xFF525968),
    raisedLight = Color(0xFF3B414D),
    sunkenShadow = Color(0xFF1A1D23),
    sunkenDarkShadow = Color(0xFF0A0C0F),
    activeTitleStart = Color(0xFF1F324D),
    activeTitleEnd = Color(0xFF355070),
    activeTitleText = Color(0xFFFFFFFF),
    inactiveTitleStart = Color(0xFF23272F),
    inactiveTitleEnd = Color(0xFF323742),
    inactiveTitleText = Color(0xFF9BA3B2),
    selectionFill = Color(0xFF1E40AF),
    selectionText = Color(0xFFECEFF4),
    disabledInk = Color(0xFF6B7280),
    disabledHighlight = Color(0xFF434A57),
    focusRect = Color(0xFFECEFF4),
    queued = Color(0xFF9BA3B2),
    inFlight = Color(0xFF7CC4FF),
    ready = Color(0xFF4ADE80),
    warning = Color(0xFFFBBF24),
    failed = Color(0xFFFF9B9B),
)

val Win32Metrics = FrankenTileMetrics(
    cardCornerRadius = 0.dp,
    buttonCornerRadius = 0.dp,
    fieldCornerRadius = 0.dp,
    dialogCornerRadius = 0.dp,
    mediaCornerRadius = 0.dp,
    borderWidth = 1.dp,
    bevelDepth = 2.dp,
    screenPadding = 4.dp,
    panelGap = 6.dp,
    cardPadding = 8.dp,
    sectionGap = 6.dp,
    controlGap = 6.dp,
    buttonGap = 6.dp,
    buttonMinHeight = 26.dp,
    chipMinHeight = 24.dp,
    touchMinHitTarget = 48.dp,
    checkboxRowMinHeight = 22.dp,
)

val Win32Capabilities = FrankenTileCapabilities(
    supportsCollapsibleContainers = false,
    prefersPropertySheetSubTabs = true,
    usesDesktopWindowChrome = true,
    usesBeveledBorders = true,
    usesSegmentedProgress = true,
    usesCheckboxForSwitch = true,
    usesDottedFocusRect = true,
    keepDisabledActionsVisible = true,
)

/**
 * Loads the bundled Wine Tahoma font family (`wine-11.0`, LGPL-2.1-or-later & Bitstream Vera).
 * Includes Regular (`8, 9, 10, 11, 12, 13, 15, 16` ppem strikes) and Bold
 * (`9, 10, 11, 12, 13, 15, 16` ppem strikes).
 */
@Composable
fun rememberWin32TahomaFontFamily(): FontFamily {
    val regular = Font(Res.font.wine_tahoma_regular, weight = FontWeight.Normal)
    val bold = Font(Res.font.wine_tahoma_bold, weight = FontWeight.Bold)
    return remember(regular, bold) { FontFamily(regular, bold) }
}

/**
 * Builds a dense Win32 [TextStyle] that explicitly carries the active skin's `fontFamily`
 * (bundled Wine Tahoma under `FrankenTileTheme`). Prevents raw `TextStyle(...)` call sites —
 * notably `BasicTextField`, `Popup`, and `Dialog` scopes — from bypassing Wine Tahoma and
 * silently falling back to the platform system font.
 */
@Composable
internal fun win32TextStyle(
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight? = null,
    color: Color = Color.Unspecified,
    tabularNumerals: Boolean = false,
): TextStyle {
    val base = TextStyle(
        fontFamily = LocalFrankenTileSkin.current.typography.bodyMedium.fontFamily,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        color = color,
    )
    return if (tabularNumerals) base.withTabularNumerals() else base
}

/**
 * Dense classic Win32 workstation typography aligned to Wine Tahoma's embedded
 * `EBLC`/`EBDT` bitmap strikes (`10, 11, 12, 13, 15.sp`).
 */
fun win32Typography(fontFamily: FontFamily = FontFamily.Default): Typography {
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily, fontSize = 15.sp, lineHeight = 18.sp),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily, fontSize = 13.sp, lineHeight = 16.sp),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily, fontSize = 12.sp, lineHeight = 15.sp),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily, fontSize = 11.sp, lineHeight = 14.sp),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily, fontSize = 12.sp, lineHeight = 16.sp),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily, fontSize = 11.sp, lineHeight = 15.sp),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily, fontSize = 11.sp, lineHeight = 14.sp).withTabularNumerals(),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily, fontSize = 11.sp, lineHeight = 14.sp).withTabularNumerals(),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily, fontSize = 11.sp, lineHeight = 13.sp),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily, fontSize = 10.sp, lineHeight = 12.sp).withTabularNumerals(),
    )
}

fun win32FrankenTileSkin(isDark: Boolean): FrankenTileSkin = FrankenTileSkin(
    style = VisualStyle.CLASSIC_WIN32,
    isDark = isDark,
    palette = if (isDark) Win32DarkPalette else Win32LightPalette,
    metrics = Win32Metrics,
    capabilities = Win32Capabilities,
    typography = win32Typography(),
    icons = DefaultFrankenTileIcons,
    renderer = ClassicWin32SkinRenderer,
)

/**
 * Resolves the active [FrankenTileSkin] for the selected [VisualStyle] and polarity.
 */
fun resolveFrankenTileSkin(
    style: VisualStyle,
    isDark: Boolean,
    materialPaletteVariant: MaterialPaletteVariant = MaterialPaletteVariant.DEFAULT,
    contrastLevel: ContrastLevel = ContrastLevel.DEFAULT,
    seedColorArgb: Long = DEFAULT_SEED_COLOR_ARGB,
    dynamicColorScheme: ColorScheme? = null,
): FrankenTileSkin = when (style) {
    VisualStyle.MODERN -> modernFrankenTileSkin(
        isDark = isDark,
        materialPaletteVariant = materialPaletteVariant,
        contrastLevel = contrastLevel,
        seedColorArgb = seedColorArgb,
        dynamicColorScheme = dynamicColorScheme,
    )
    VisualStyle.CLASSIC_WIN32 -> win32FrankenTileSkin(isDark)
}

val LocalFrankenTileSkin = staticCompositionLocalOf<FrankenTileSkin> {
    modernFrankenTileSkin(isDark = true)
}
