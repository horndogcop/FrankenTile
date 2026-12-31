// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.FrankenTileBuildInfo

private const val REPOSITORY_HTTPS_URL = "https://github.com/horndogcop/frankentile"

/**
 * Renders the vector FrankenTile application icon matching `app-desktop/src/main/resources/icon.svg`
 * cleanly across all Compose Multiplatform targets without async bitmap decoding.
 */
@Composable
fun FrankenTileAppIcon(
    modifier: Modifier = Modifier.size(40.dp),
    contentDescription: String? = "FrankenTile application icon",
) {
    val skin = LocalFrankenTileSkin.current
    val shape = RoundedCornerShape(skin.metrics.mediaCornerRadius)
    val semMod = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF0D121A))
            .then(
                if (skin.capabilities.usesBeveledBorders) {
                    Modifier.win32ThinSunken(skin.palette)
                } else {
                    Modifier
                },
            )
            .then(semMod),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val sx = size.width / 16f
            val sy = size.height / 16f

            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF19212E), Color(0xFF0D121A)),
                    startY = 0f,
                    endY = size.height,
                ),
            )

            // Outer white upscale frame (top-right L-bracket)
            val whiteFrame = Path().apply {
                moveTo(4.5f * sx, 1.45f * sy)
                lineTo(14.55f * sx, 1.45f * sy)
                lineTo(14.55f * sx, 11.5f * sy)
                lineTo(13.0f * sx, 11.5f * sy)
                lineTo(13.0f * sx, 3.0f * sy)
                lineTo(4.5f * sx, 3.0f * sy)
                close()
            }
            drawPath(path = whiteFrame, color = Color(0xFFF8FAFC))

            // Top-left muted bracket
            val topLeftBracket = Path().apply {
                moveTo(1.45f * sx, 6.8f * sy)
                lineTo(1.45f * sx, 1.45f * sy)
                lineTo(3.7f * sx, 1.45f * sy)
                lineTo(3.7f * sx, 3.0f * sy)
                lineTo(3.0f * sx, 3.0f * sy)
                lineTo(3.0f * sx, 6.8f * sy)
                close()
            }
            drawPath(path = topLeftBracket, color = Color(0xFF475569))

            // Bottom-right muted bracket
            val bottomRightBracket = Path().apply {
                moveTo(14.55f * sx, 12.3f * sy)
                lineTo(14.55f * sx, 14.55f * sy)
                lineTo(9.2f * sx, 14.55f * sy)
                lineTo(9.2f * sx, 13.0f * sy)
                lineTo(13.0f * sx, 13.0f * sy)
                lineTo(13.0f * sx, 12.3f * sy)
                close()
            }
            drawPath(path = bottomRightBracket, color = Color(0xFF475569))

            // Source blue tile block
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF0B7EE2), Color(0xFF2B95F2)),
                    start = Offset(0f, 15f * sy),
                    end = Offset(8f * sx, 8f * sy),
                ),
                topLeft = Offset(1.45f * sx, 8.0f * sy),
                size = Size(6.55f * sx, 6.55f * sy),
            )

            // Diagonal upscale arrow centered near (10, 6)
            withTransform({
                scale(scaleX = 0.72f, scaleY = 0.72f, pivot = Offset(10f * sx, 6f * sy))
            }) {
                val arrow = Path().apply {
                    moveTo(8.5f * sx, 4.0f * sy)
                    lineTo(12.0f * sx, 4.0f * sy)
                    lineTo(12.0f * sx, 7.5f * sy)
                    lineTo(10.8f * sx, 6.3f * sy)
                    lineTo(9.1f * sx, 8.0f * sy)
                    lineTo(8.0f * sx, 6.9f * sy)
                    lineTo(9.7f * sx, 5.2f * sy)
                    close()
                }
                drawPath(path = arrow, color = Color(0xFFF8FAFC))
            }
        }
    }
}

/**
 * Shared FrankenTile product, version, licensing, `Client-Agent`, repository link, and third-party
 * compliance details used by [AboutFrankenTileDialog] (Win32) and the Modern Settings About card.
 */
@Composable
fun AboutFrankenTileDetails(
    modifier: Modifier = Modifier,
    showBrandHeader: Boolean = true,
) {
    val skin = LocalFrankenTileSkin.current
    val uriHandler = LocalUriHandler.current
    var linkError by remember { mutableStateOf<String?>(null) }
    var showThirdPartyLicenses by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(skin.metrics.controlGap),
    ) {
        if (showBrandHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FrankenTileAppIcon(
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("about_app_icon"),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "FrankenTile ${FrankenTileBuildInfo.APP_VERSION}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = skin.palette.ink,
                    )
                    Text(
                        text = "100% client-side tiled image upscaler for AI Horde.",
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.palette.secondaryInk,
                    )
                }
            }
            FtDivider()
        }

        FtKeyValueRow("Version", FrankenTileBuildInfo.APP_VERSION)
        FtKeyValueRow("Source License", "Apache-2.0 OR Unlicense")
        FtKeyValueRow("Bundled Font", "Wine Tahoma (LGPL-2.1+ & Bitstream Vera)")
        FtKeyValueRow("Client-Agent", AppSettings.DEFAULT_CLIENT_AGENT)

        FtLinkRow(
            label = "Source",
            value = "github.com/horndogcop/frankentile",
            contentDescription = "Open FrankenTile GitHub repository",
            onClick = {
                runCatching { uriHandler.openUri(REPOSITORY_HTTPS_URL) }
                    .onSuccess { linkError = null }
                    .onFailure {
                        linkError = "Could not open browser link; visit $REPOSITORY_HTTPS_URL manually."
                    }
            },
        )
        linkError?.let { msg ->
            FtBanner(message = msg, isError = true)
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(skin.metrics.buttonGap),
        ) {
            FtOutlinedButton(
                label = "Third-Party Licenses…",
                onClick = { showThirdPartyLicenses = true },
            )
        }

        Text(
            text = "Distributed binaries include Wine Tahoma under LGPL-2.1-or-later and Bitstream Vera terms (not Unlicense). No telemetry, no analytics, no accounts, and no backend proxy servers.",
            style = MaterialTheme.typography.bodySmall,
            color = skin.palette.secondaryInk,
        )
    }

    if (showThirdPartyLicenses) {
        ThirdPartyLicensesDialog(onDismiss = { showThirdPartyLicenses = false })
    }
}

/**
 * Centered modal About FrankenTile dialog invoked from `Help -> About FrankenTile…` in Win32 mode.
 */
@Composable
fun AboutFrankenTileDialog(onDismiss: () -> Unit) {
    val skin = LocalFrankenTileSkin.current
    FtDialogFrame(
        title = "About FrankenTile",
        icon = skin.icons.info,
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("win32_about_dialog"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(skin.metrics.sectionGap),
        ) {
            AboutFrankenTileDetails(showBrandHeader = true)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            FtButton(
                label = "OK",
                onClick = onDismiss,
                modifier = Modifier.widthIn(min = 84.dp),
            )
        }
    }
}
