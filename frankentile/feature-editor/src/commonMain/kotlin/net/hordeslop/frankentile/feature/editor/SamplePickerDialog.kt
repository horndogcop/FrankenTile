// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.imaging.BenchmarkSamplePreset
import net.hordeslop.frankentile.ui.design.FtDialogFrame
import net.hordeslop.frankentile.ui.design.FtDivider
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtTextButton
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin
import net.hordeslop.frankentile.ui.design.withTabularNumerals

@Composable
internal fun SamplePickerDialog(
    onSelectSample: (BenchmarkSamplePreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val skin = LocalFrankenTileSkin.current
    FtDialogFrame(
        title = "Load Local Benchmark Sample",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Deterministic procedural samples generated locally — zero downloads and zero kudos until you submit a job.",
                style = MaterialTheme.typography.bodySmall,
                color = skin.palette.secondaryInk,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BenchmarkSamplePreset.entries.forEachIndexed { index, preset ->
                    if (index > 0) FtDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "${preset.displayName} (${preset.defaultWidth}×${preset.defaultHeight})",
                                style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                                fontWeight = FontWeight.SemiBold,
                                color = skin.palette.ink,
                            )
                            Text(
                                text = preset.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = skin.palette.secondaryInk,
                            )
                            Text(
                                text = "Best for: ${preset.recommendedFor}",
                                style = MaterialTheme.typography.labelSmall,
                                color = skin.palette.accent,
                            )
                        }
                        FtOutlinedButton(
                            label = "Load",
                            onClick = {
                                onSelectSample(preset)
                                onDismiss()
                            },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                FtTextButton(label = "Cancel", onClick = onDismiss)
            }
        }
    }
}
