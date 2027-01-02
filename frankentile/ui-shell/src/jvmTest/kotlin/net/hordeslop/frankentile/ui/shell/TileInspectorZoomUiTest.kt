// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.JobId
import net.hordeslop.frankentile.core.model.JobStatus
import net.hordeslop.frankentile.core.model.TileConfig
import net.hordeslop.frankentile.core.model.TileId
import net.hordeslop.frankentile.core.model.TilePlan
import net.hordeslop.frankentile.core.model.TileRect
import net.hordeslop.frankentile.core.model.UpscaleModeConfig
import net.hordeslop.frankentile.core.persistence.JobRecord
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.feature.editor.EditorScreen
import net.hordeslop.frankentile.feature.editor.EditorUiState
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.modernFrankenTileSkin
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull

@OptIn(ExperimentalTestApi::class)
class TileInspectorZoomUiTest {

    @Test
    fun tileInspectorZoomButtonsUpdateViewportZoomState() = runComposeUiTest {
        val skin = modernFrankenTileSkin(isDark = false)
        val tile = TileRect(
            id = TileId("r0_c0"),
            col = 0,
            row = 0,
            srcX = 0,
            srcY = 0,
            srcWidth = 256,
            srcHeight = 256,
            padLeft = 0,
            padTop = 0,
            padRight = 0,
            padBottom = 0,
            targetX = 0,
            targetY = 0,
            targetWidth = 512,
            targetHeight = 512,
        )
        val source = RawPixelImage(
            width = 256,
            height = 256,
            rgba = ByteArray(256 * 256 * 4) { 0x7F.toByte() },
            hasAlpha = false,
        )
        val job = JobRecord(
            id = JobId("tile-inspector-zoom-job"),
            title = "Tile Inspector Zoom Job",
            status = JobStatus.IDLE,
            mode = UpscaleModeConfig.Alchemist(),
            plan = TilePlan(
                sourceWidth = 256,
                sourceHeight = 256,
                outputWidth = 512,
                outputHeight = 512,
                cols = 1,
                rows = 1,
                config = TileConfig(tileSize = 256, overlap = 32, featherWidthPx = 32),
                tiles = listOf(tile),
            ),
            sourceBlobKey = "src",
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
        )

        setContent {
            CompositionLocalProvider(LocalFrankenTileSkin provides skin) {
                Box(modifier = Modifier.size(960.dp, 1200.dp)) {
                    EditorScreen(
                        state = EditorUiState(
                            activeJob = job,
                            sourcePreview = source,
                        ),
                        onPickImage = {},
                        onLoadSyntheticSample = {},
                        onUpdateJobConfig = { _, _ -> },
                        onStartUpscale = {},
                        onPause = {},
                        onResume = {},
                        onCancel = {},
                        onReStitchOffline = {},
                        onTestTile = { _, _ -> },
                        onRetryTile = { _, _ -> },
                        onEstimateCost = { _, _ -> },
                        onFetchModels = {},
                        onExportOutput = {},
                    )
                }
            }
        }

        val viewport = onNodeWithContentDescription("Source preview for tile r0_c0 viewport")
        viewport.performScrollTo().assertIsDisplayed()
        val initialZoom = viewport.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertNotNull(initialZoom)

        onNodeWithContentDescription("Zoom in tile preview").performScrollTo().performClick()
        waitForIdle()
        val zoomedState = viewport.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertNotNull(zoomedState)
        assertNotEquals(initialZoom, zoomedState, "Zooming in should increase the tile inspector zoom percentage.")
    }
}
