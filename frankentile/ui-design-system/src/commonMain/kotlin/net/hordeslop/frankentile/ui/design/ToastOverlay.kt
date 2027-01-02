// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Floating toast overlay styled consistently across Modern and Classic Win32 skins. */
@Composable
fun FtToastOverlay(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skin = LocalFrankenTileSkin.current
    val isBeveled = skin.capabilities.usesBeveledBorders
    val shape = RoundedCornerShape(skin.metrics.cardCornerRadius)
    val surfaceModifier = if (isBeveled) {
        Modifier
            .background(skin.palette.surface)
            .win32RaisedBevel(skin.palette)
    } else {
        Modifier
            .clip(shape)
            .background(skin.palette.surface)
            .border(1.dp, skin.palette.outline, shape)
    }

    Box(
        modifier = modifier
            .padding(horizontal = 16.dp, vertical = 20.dp)
            .widthIn(max = 520.dp)
            .testTag("toast_overlay")
            .semantics { liveRegion = LiveRegionMode.Polite }
            .then(surfaceModifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = skin.palette.ink,
                modifier = Modifier.weight(1f, fill = false),
            )
            FtOutlinedButton(
                label = "Dismiss",
                onClick = onDismiss,
            )
        }
    }
}
