// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.runtime.Composable
import net.hordeslop.frankentile.core.model.EditorTabPlacement
import net.hordeslop.frankentile.core.model.NavigationLayoutMode
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.ui.design.FtNavDestination
import net.hordeslop.frankentile.ui.design.FtNavigationShell
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.formatDecimal

/**
 * Delegates top-level navigation chrome to the active [net.hordeslop.frankentile.ui.design.FrankenTileSkin]
 * using semantic vector icons from Material Icons Extended.
 */
@Composable
fun FrankenTileNavigationShell(
    destination: FrankenTileDestination,
    layoutMode: NavigationLayoutMode,
    previousNonMenuLayoutMode: NavigationLayoutMode,
    hasStoredApiKey: Boolean,
    verifiedQuota: UserQuota?,
    isVerifyingApiKey: Boolean,
    onSelectDestination: (FrankenTileDestination) -> Unit,
    onSelectLayoutMode: (NavigationLayoutMode) -> Unit,
    onOpenApiKeyDialog: () -> Unit,
    onOpenAboutDialog: () -> Unit = {},
    onOpenPreferencesDialog: () -> Unit = {},
    content: @Composable (EditorTabPlacement) -> Unit,
) {
    val skin = LocalFrankenTileSkin.current
    val icons = skin.icons
    val isWin32 = skin.capabilities.usesDesktopWindowChrome
    val visibleTargets = if (isWin32) {
        listOf(FrankenTileDestination.EDITOR, FrankenTileDestination.HISTORY)
    } else {
        FrankenTileDestination.entries
    }
    val navDestinations = visibleTargets.map { target ->
        FtNavDestination(
            id = target.name,
            label = target.label,
            icon = when (target) {
                FrankenTileDestination.EDITOR -> icons.editor
                FrankenTileDestination.HISTORY -> icons.history
                FrankenTileDestination.SETTINGS -> icons.settings
            },
        )
    }

    val selectedIndex = visibleTargets.indexOf(destination).let { if (it >= 0) it else 0 }

    FtNavigationShell(
        destinations = navDestinations,
        selectedDestinationIndex = selectedIndex,
        layoutMode = layoutMode,
        previousNonMenuLayoutMode = previousNonMenuLayoutMode,
        accountBadgeText = accountBadgeText(
            hasStoredApiKey = hasStoredApiKey,
            verifiedQuota = verifiedQuota,
            isVerifyingApiKey = isVerifyingApiKey,
        ),
        onSelectDestinationIndex = { idx ->
            visibleTargets.getOrNull(idx)?.let(onSelectDestination)
        },
        onSelectLayoutMode = onSelectLayoutMode,
        onOpenApiKeyDialog = onOpenApiKeyDialog,
        onOpenAboutDialog = onOpenAboutDialog,
        onOpenPreferencesDialog = onOpenPreferencesDialog,
        content = content,
    )
}

private fun accountBadgeText(
    hasStoredApiKey: Boolean,
    verifiedQuota: UserQuota?,
    isVerifyingApiKey: Boolean,
): String = when {
    isVerifyingApiKey -> "Checking Key…"
    verifiedQuota != null -> {
        val name = verifiedQuota.username?.takeIf { it.isNotBlank() } ?: "Anonymous#0"
        "$name · ${formatDecimal(verifiedQuota.kudos, 1)} kudos"
    }
    hasStoredApiKey -> "API Key (Validate)"
    else -> "API Key: Anonymous"
}
