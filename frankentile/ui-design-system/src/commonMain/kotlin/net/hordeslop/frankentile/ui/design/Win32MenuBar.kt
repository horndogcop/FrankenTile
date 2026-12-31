// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.runtime.compositionLocalOf
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.ThemeMode
import net.hordeslop.frankentile.core.model.VisualStyle

/**
 * Explicit semantic role for classic Win32 drop-down menu items.
 *
 * - [Action]: One-shot command or navigation item. Never renders a checkmark or radio bullet,
 *   and highlights only on pointer hover.
 * - [Toggle]: Boolean checkable menu option (`MF_CHECKED`). Renders a crisp checkmark (`✓`)
 *   when [checked] is true and exposes checkbox semantics.
 * - [Radio]: Mutually exclusive choice inside a radio group (`MFT_RADIOCHECK`). Renders a
 *   classic circular bullet (`•`) when [selected] is true and exposes radio-button semantics.
 */
sealed interface Win32MenuItemRole {
    data object Action : Win32MenuItemRole
    data class Toggle(val checked: Boolean) : Win32MenuItemRole
    data class Radio(val selected: Boolean) : Win32MenuItemRole
}

/** An entry inside a classic Win32 drop-down menu popup. */
sealed interface Win32MenuEntry {
    data class Item(
        val label: String,
        val role: Win32MenuItemRole = Win32MenuItemRole.Action,
        val enabled: Boolean = true,
        val onClick: () -> Unit = {},
    ) : Win32MenuEntry

    data object Separator : Win32MenuEntry
}

/** A top-level menu in the classic Win32 menu bar and its ordered drop-down entries. */
data class Win32MenuSpec(
    val label: String,
    val entries: List<Win32MenuEntry>,
)

/**
 * State holder and action dispatchers for quick toggles embedded directly in the
 * classic Win32 `View` drop-down menu.
 */
data class Win32MenuQuickToggles(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val visualStyle: VisualStyle = VisualStyle.CLASSIC_WIN32,
    val tabbedEditor: Boolean = false,
    val pinJobControls: Boolean = false,
    val historyThumbnails: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val onSelectThemeMode: (ThemeMode) -> Unit = {},
    val onSelectVisualStyle: (VisualStyle) -> Unit = {},
    val onToggleTabbedEditor: (Boolean) -> Unit = {},
    val onTogglePinJobControls: (Boolean) -> Unit = {},
    val onToggleHistoryThumbnails: (Boolean) -> Unit = {},
    val onToggleKeepScreenAwake: (Boolean) -> Unit = {},
    val onOpenPreferencesDialog: () -> Unit = {},
)

val LocalWin32MenuQuickToggles = compositionLocalOf { Win32MenuQuickToggles() }

/**
 * Builds the classic Win32 menu hierarchy with action commands, checkable quick toggles,
 * and mutually exclusive radio choices for Theme, Style, and Layout modes.
 */
fun buildWin32MenuSpecs(
    destinations: List<FtNavDestination>,
    layoutMode: NavigationLayoutMode,
    onSelectDestinationIndex: (Int) -> Unit,
    onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
    onOpenApiKeyDialog: () -> Unit,
    onOpenAboutDialog: () -> Unit = {},
    onOpenPreferencesDialog: () -> Unit = {},
    quickToggles: Win32MenuQuickToggles = Win32MenuQuickToggles(),
): List<Win32MenuSpec> {
    val openPrefs = {
        onOpenPreferencesDialog()
        quickToggles.onOpenPreferencesDialog()
    }
    return listOf(
        Win32MenuSpec(
            label = "File",
            entries = listOf(
                Win32MenuEntry.Item(
                    label = "Editor Workspace",
                    role = Win32MenuItemRole.Action,
                    onClick = { onSelectDestinationIndex(0) },
                ),
                Win32MenuEntry.Item(
                    label = "Job History",
                    role = Win32MenuItemRole.Action,
                    onClick = { onSelectDestinationIndex(1) },
                ),
                Win32MenuEntry.Separator,
                Win32MenuEntry.Item(
                    label = "AI Horde API Key…",
                    role = Win32MenuItemRole.Action,
                    onClick = onOpenApiKeyDialog,
                ),
                Win32MenuEntry.Item(
                    label = "Preferences…",
                    role = Win32MenuItemRole.Action,
                    onClick = openPrefs,
                ),
            ),
        ),
        Win32MenuSpec(
            label = "Edit",
            entries = listOf(
                Win32MenuEntry.Item(
                    label = "Preferences…",
                    role = Win32MenuItemRole.Action,
                    onClick = openPrefs,
                ),
                Win32MenuEntry.Item(
                    label = "Account & API Key…",
                    role = Win32MenuItemRole.Action,
                    onClick = onOpenApiKeyDialog,
                ),
            ),
        ),
        Win32MenuSpec(
            label = "View",
            entries = buildList {
                destinations.forEachIndexed { idx, dest ->
                    add(
                        Win32MenuEntry.Item(
                            label = dest.label,
                            role = Win32MenuItemRole.Action,
                            onClick = { onSelectDestinationIndex(idx) },
                        ),
                    )
                }
                add(Win32MenuEntry.Separator)
                add(
                    Win32MenuEntry.Item(
                        label = "System Theme",
                        role = Win32MenuItemRole.Radio(selected = quickToggles.themeMode == ThemeMode.SYSTEM),
                        onClick = { quickToggles.onSelectThemeMode(ThemeMode.SYSTEM) },
                    ),
                )
                add(
                    Win32MenuEntry.Item(
                        label = "Dark Theme",
                        role = Win32MenuItemRole.Radio(selected = quickToggles.themeMode == ThemeMode.DARK),
                        onClick = { quickToggles.onSelectThemeMode(ThemeMode.DARK) },
                    ),
                )
                add(
                    Win32MenuEntry.Item(
                        label = "Light Theme",
                        role = Win32MenuItemRole.Radio(selected = quickToggles.themeMode == ThemeMode.LIGHT),
                        onClick = { quickToggles.onSelectThemeMode(ThemeMode.LIGHT) },
                    ),
                )
                add(Win32MenuEntry.Separator)
                add(
                    Win32MenuEntry.Item(
                        label = "Classic Win32 Style",
                        role = Win32MenuItemRole.Radio(selected = quickToggles.visualStyle == VisualStyle.CLASSIC_WIN32),
                        onClick = { quickToggles.onSelectVisualStyle(VisualStyle.CLASSIC_WIN32) },
                    ),
                )
                add(
                    Win32MenuEntry.Item(
                        label = "Modern Style",
                        role = Win32MenuItemRole.Radio(selected = quickToggles.visualStyle == VisualStyle.MODERN),
                        onClick = { quickToggles.onSelectVisualStyle(VisualStyle.MODERN) },
                    ),
                )
                add(Win32MenuEntry.Separator)
                add(
                    Win32MenuEntry.Item(
                        label = "Tabbed Editor",
                        role = Win32MenuItemRole.Toggle(checked = quickToggles.tabbedEditor),
                        onClick = { quickToggles.onToggleTabbedEditor(!quickToggles.tabbedEditor) },
                    ),
                )
                add(
                    Win32MenuEntry.Item(
                        label = "Pin Job Controls",
                        role = Win32MenuItemRole.Toggle(checked = quickToggles.pinJobControls),
                        onClick = { quickToggles.onTogglePinJobControls(!quickToggles.pinJobControls) },
                    ),
                )
                add(
                    Win32MenuEntry.Item(
                        label = "History Thumbnails",
                        role = Win32MenuItemRole.Toggle(checked = quickToggles.historyThumbnails),
                        onClick = { quickToggles.onToggleHistoryThumbnails(!quickToggles.historyThumbnails) },
                    ),
                )
                add(
                    Win32MenuEntry.Item(
                        label = "Keep Screen Awake",
                        role = Win32MenuItemRole.Toggle(checked = quickToggles.keepScreenAwake),
                        onClick = { quickToggles.onToggleKeepScreenAwake(!quickToggles.keepScreenAwake) },
                    ),
                )
                add(Win32MenuEntry.Separator)
                NavigationLayoutMode.entries.forEach { mode ->
                    add(
                        Win32MenuEntry.Item(
                            label = "Layout: ${mode.displayLabel()}",
                            role = Win32MenuItemRole.Radio(selected = layoutMode == mode),
                            onClick = { onSelectLayoutMode(mode) },
                        ),
                    )
                }
            },
        ),
        Win32MenuSpec(
            label = "Tile",
            entries = listOf(
                Win32MenuEntry.Item(
                    label = "Open Editor & Tile Inspector",
                    role = Win32MenuItemRole.Action,
                    onClick = { onSelectDestinationIndex(0) },
                ),
                Win32MenuEntry.Item(
                    label = "Inspect Saved Jobs",
                    role = Win32MenuItemRole.Action,
                    onClick = { onSelectDestinationIndex(1) },
                ),
            ),
        ),
        Win32MenuSpec(
            label = "Help",
            entries = listOf(
                Win32MenuEntry.Item(
                    label = "About FrankenTile…",
                    role = Win32MenuItemRole.Action,
                    onClick = onOpenAboutDialog,
                ),
            ),
        ),
    )
}

/**
 * Classic Win32 top menu bar (`File`, `Edit`, `View`, `Tile`, `Help`) with intrinsic-width
 * raised popups constrained to `180.dp..320.dp` so etched dividers span only the popup width.
 */
@Composable
fun Win32MenuBar(
    destinations: List<FtNavDestination>,
    layoutMode: NavigationLayoutMode,
    skin: FrankenTileSkin,
    onSelectDestinationIndex: (Int) -> Unit,
    onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
    onOpenApiKeyDialog: () -> Unit,
    onOpenAboutDialog: () -> Unit = {},
    onOpenPreferencesDialog: () -> Unit = {},
    quickToggles: Win32MenuQuickToggles = LocalWin32MenuQuickToggles.current,
) {
    val palette = skin.palette
    var openMenu by remember { mutableStateOf<String?>(null) }
    val menus = buildWin32MenuSpecs(
        destinations = destinations,
        layoutMode = layoutMode,
        onSelectDestinationIndex = onSelectDestinationIndex,
        onSelectLayoutMode = onSelectLayoutMode,
        onOpenApiKeyDialog = onOpenApiKeyDialog,
        onOpenAboutDialog = onOpenAboutDialog,
        onOpenPreferencesDialog = onOpenPreferencesDialog,
        quickToggles = quickToggles,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .background(palette.surface)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        menus.forEach { menu ->
            val reserveIndicatorGutter = menu.entries.any {
                it is Win32MenuEntry.Item && it.role !is Win32MenuItemRole.Action
            }
            Win32MenuTrigger(
                label = menu.label,
                expanded = openMenu == menu.label,
                palette = palette,
                onToggle = { openMenu = if (openMenu == menu.label) null else menu.label },
                onDismiss = { if (openMenu == menu.label) openMenu = null },
            ) {
                menu.entries.forEach { entry ->
                    when (entry) {
                        Win32MenuEntry.Separator -> {
                            Win32EtchedHorizontalDivider(
                                palette = palette,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                        is Win32MenuEntry.Item -> {
                            Win32MenuItemRow(
                                item = entry,
                                reserveIndicatorGutter = reserveIndicatorGutter,
                                palette = palette,
                                skin = skin,
                                onTrigger = {
                                    openMenu = null
                                    entry.onClick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Win32MenuTrigger(
    label: String,
    expanded: Boolean,
    palette: FrankenTilePalette,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    Box {
        Text(
            text = label,
            style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
            color = if (expanded) palette.selectionText else palette.ink,
            modifier = Modifier
                .background(if (expanded) palette.selectionFill else Color.Transparent)
                .then(if (!expanded && hovered) Modifier.win32ThinRaised(palette) else Modifier)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onToggle,
                )
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        if (expanded) {
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, 20),
                onDismissRequest = onDismiss,
                properties = PopupProperties(focusable = true),
            ) {
                // Constrain incoming bounds before IntrinsicSize.Max so etched dividers
                // spanning fillMaxWidth() conform to the widest menu item (180..320.dp)
                // instead of expanding the popup to the full application window width.
                Column(
                    modifier = Modifier
                        .testTag("win32_menu_popup_$label")
                        .widthIn(min = 180.dp, max = 320.dp)
                        .width(IntrinsicSize.Max)
                        .background(palette.surface)
                        .win32RaisedBevel(palette)
                        .padding(2.dp),
                    content = menuContent,
                )
            }
        }
    }
}

/**
 * Single row inside a classic Win32 drop-down menu popup.
 *
 * Highlights in `selectionFill` only while hovered; active toggles (`✓`) and radio selections (`•`)
 * render their gutter glyph without locking a permanent highlight bar across the row.
 */
@Composable
internal fun Win32MenuItemRow(
    item: Win32MenuEntry.Item,
    reserveIndicatorGutter: Boolean,
    palette: FrankenTilePalette,
    skin: FrankenTileSkin,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val highlighted = item.enabled && hovered
    val textColor = when {
        !item.enabled -> palette.disabledInk
        highlighted -> palette.selectionText
        else -> palette.ink
    }
    val semanticsModifier = when (val role = item.role) {
        Win32MenuItemRole.Action -> Modifier.semantics {
            this.role = Role.Button
        }
        is Win32MenuItemRole.Toggle -> Modifier.semantics {
            this.role = Role.Checkbox
            toggleableState = if (role.checked) ToggleableState.On else ToggleableState.Off
            stateDescription = if (role.checked) "Checked" else "Unchecked"
        }
        is Win32MenuItemRole.Radio -> Modifier.semantics {
            this.role = Role.RadioButton
            selected = role.selected
        }
    }
    val clickRole = when (item.role) {
        Win32MenuItemRole.Action -> Role.Button
        is Win32MenuItemRole.Toggle -> Role.Checkbox
        is Win32MenuItemRole.Radio -> Role.RadioButton
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (highlighted) palette.selectionFill else Color.Transparent)
            .then(
                if (item.enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = clickRole,
                        onClick = onTrigger,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .then(semanticsModifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (reserveIndicatorGutter) {
            when (val role = item.role) {
                is Win32MenuItemRole.Toggle -> {
                    if (role.checked) {
                        Icon(
                            imageVector = skin.icons.check,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier
                                .size(12.dp)
                                .clearAndSetSemantics {
                                    testTag = "win32_menu_check_${item.label}"
                                },
                        )
                    } else {
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                }
                is Win32MenuItemRole.Radio -> {
                    if (role.selected) {
                        Canvas(
                            modifier = Modifier
                                .size(12.dp)
                                .clearAndSetSemantics {
                                    testTag = "win32_menu_radio_${item.label}"
                                },
                        ) {
                            drawCircle(
                                color = textColor,
                                radius = 2.6.dp.toPx(),
                                center = center,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                }
                Win32MenuItemRole.Action -> {
                    Spacer(modifier = Modifier.width(12.dp))
                }
            }
        }
        Win32EmbossedText(
            text = item.label,
            style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
            enabled = item.enabled,
            enabledColor = if (highlighted) palette.selectionText else palette.ink,
            palette = palette,
        )
    }
}
