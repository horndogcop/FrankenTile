// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.hordeslop.frankentile.core.model.AppSettings
import net.hordeslop.frankentile.core.model.UserQuota
import net.hordeslop.frankentile.core.platform.platformKeyStorageNote
import net.hordeslop.frankentile.ui.design.FtBanner
import net.hordeslop.frankentile.ui.design.FtButton
import net.hordeslop.frankentile.ui.design.FtDialogFrame
import net.hordeslop.frankentile.ui.design.FtLabeledField
import net.hordeslop.frankentile.ui.design.FtOutlinedButton
import net.hordeslop.frankentile.ui.design.FtProgressBar
import net.hordeslop.frankentile.ui.design.FtQuotaSummaryCard
import net.hordeslop.frankentile.ui.design.LocalFrankenTileSkin

@Composable
fun ApiKeyDialog(
    initialKey: String,
    hasStoredApiKey: Boolean,
    verifiedQuota: UserQuota?,
    isVerifying: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    onValidateAndSave: (String) -> Unit,
    onUseAnonymous: () -> Unit,
    onDismiss: () -> Unit,
) {
    var keyDraft by remember(initialKey) { mutableStateOf(initialKey) }

    val skin = LocalFrankenTileSkin.current
    FtDialogFrame(
        title = "AI Horde API Key",
        icon = skin.icons.apiKey,
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = "Enter your personal AI Horde API key to validate your account name and kudos balance, or leave blank for anonymous access (0000000000).",
            style = MaterialTheme.typography.bodySmall,
            color = skin.palette.secondaryInk,
        )

        FtLabeledField(
            label = "API Key",
            value = keyDraft,
            onValueChange = { keyDraft = it },
            placeholder = if (hasStoredApiKey) "Stored key loaded" else AppSettings.ANONYMOUS_API_KEY,
            isPassword = true,
            supportingText = platformKeyStorageNote(),
        )

        if (isVerifying) {
            FtProgressBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Verifying AI Horde API key" },
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            FtBanner(message = statusMessage)
        }
        if (!errorMessage.isNullOrBlank()) {
            FtBanner(message = errorMessage, isError = true)
        }

        verifiedQuota?.let { quota ->
            FtQuotaSummaryCard(quota = quota)
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FtButton(
                label = if (isVerifying) "Validating…" else "Validate & Save",
                onClick = { onValidateAndSave(keyDraft) },
                enabled = !isVerifying,
            )
            FtOutlinedButton(
                label = "Use Anonymous",
                onClick = {
                    keyDraft = ""
                    onUseAnonymous()
                },
                enabled = !isVerifying,
            )
            FtOutlinedButton(
                label = "Close",
                onClick = onDismiss,
            )
        }
    }
}
