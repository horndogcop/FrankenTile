// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.runSuspendCatching
import net.hordeslop.frankentile.ui.design.resources.Res

private suspend fun loadBundledLicenseText(
    resourcePath: String,
    fallback: String,
): String = runSuspendCatching {
    Res.readBytes(resourcePath).decodeToString()
}.getOrElse { err ->
    val detail = err.message?.takeIf { it.isNotBlank() } ?: err::class.simpleName ?: "unknown error"
    "$fallback\n\n[Diagnostic: failed to load $resourcePath ($detail)]"
}

/**
 * Displays copyright notices, compliance notes, and verbatim bundled license texts
 * for third-party assets packaged inside FrankenTile binaries (currently Wine Tahoma).
 */
@Composable
fun ThirdPartyLicensesDialog(onDismiss: () -> Unit) {
    val tabs = remember { listOf("Summary", "Bitstream Vera", "LGPL-2.1") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var noticeText by remember { mutableStateOf("Loading notice…") }
    var bitstreamText by remember { mutableStateOf("Loading Bitstream Vera Font License…") }
    var lgplText by remember { mutableStateOf("Loading GNU LGPL v2.1…") }

    LaunchedEffect(Unit) {
        noticeText = loadBundledLicenseText(
            resourcePath = "files/wine_tahoma_notice.txt",
            fallback = "Wine Tahoma (wine-11.0, db11d0fe6a169c457e23d007e20404643d067aa8)\n" +
                "Copyright (c) 2004 Larry Snyder, Based on Bitstream Vera Sans " +
                "Copyright (c) 2003 by Bitstream, Inc.\n" +
                "Licenses: LGPL-2.1-or-later and Bitstream Vera Font License.",
        )
        bitstreamText = loadBundledLicenseText(
            resourcePath = "files/wine_tahoma_bitstream_vera.txt",
            fallback = "Could not load bundled files/wine_tahoma_bitstream_vera.txt. " +
                "See third_party/wine-tahoma/LICENSE-BITSTREAM-VERA in the repository.",
        )
        lgplText = loadBundledLicenseText(
            resourcePath = "files/wine_tahoma_lgpl_2_1.txt",
            fallback = "Could not load bundled files/wine_tahoma_lgpl_2_1.txt. " +
                "See third_party/wine-tahoma/LICENSE-LGPL-2.1 in the repository.",
        )
    }

    val skin = LocalFrankenTileSkin.current
    val activeText = when (selectedTab) {
        0 -> noticeText
        1 -> bitstreamText
        else -> lgplText
    }

    FtDialogFrame(
        title = "Third-Party Licenses",
        icon = skin.icons.info,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FtTabBar(
                selectedIndex = selectedTab,
                tabs = tabs,
                onSelectTab = { selectedTab = it },
                modifier = Modifier.fillMaxWidth(),
            )
            FtInsetWell(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 360.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(8.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = activeText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = if (selectedTab == 0) {
                                    MaterialTheme.typography.bodySmall.fontFamily
                                } else {
                                    FontFamily.Monospace
                                },
                            ),
                            color = skin.palette.ink,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                FtButton(label = "Close", onClick = onDismiss)
            }
        }
    }
}
