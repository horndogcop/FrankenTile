// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import net.hordeslop.frankentile.core.platform.AndroidPlatformContext
import net.hordeslop.frankentile.ui.shell.FrankenTileApp

class MainActivity : ComponentActivity() {
    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) {
            AndroidPlatformContext.deliverSafTreeResult(Result.success(null))
            return@registerForActivityResult
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val persisted = runCatching {
            contentResolver.takePersistableUriPermission(uri, flags)
        }
        if (persisted.isSuccess) {
            AndroidPlatformContext.deliverSafTreeResult(Result.success(uri.toString()))
        } else {
            val reason = persisted.exceptionOrNull()?.message ?: "Could not persist read/write permission."
            AndroidPlatformContext.deliverSafTreeResult(
                Result.failure(SecurityException("Selected folder cannot be persisted for exports: $reason")),
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidPlatformContext.attachActivity(this)
        AndroidPlatformContext.registerSafTreePicker {
            openDocumentTreeLauncher.launch(null)
        }
        setContent {
            FrankenTileApp(systemDark = isSystemInDarkTheme())
        }
    }

    override fun onResume() {
        super.onResume()
        AndroidPlatformContext.attachActivity(this)
    }

    override fun onPause() {
        AndroidPlatformContext.detachActivity(this)
        window.decorView.clearFocus()
        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        super.onPause()
    }

    override fun onDestroy() {
        AndroidPlatformContext.clearSafTreePicker()
        super.onDestroy()
    }
}
