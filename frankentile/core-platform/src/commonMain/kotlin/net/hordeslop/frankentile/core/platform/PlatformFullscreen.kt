// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Platform bridge for browser/window fullscreen mode.
 * Currently implemented for WebAssembly (browser Fullscreen API); other platforms return
 * an unsupported no-op implementation so UI controls can stay omitted cleanly.
 */
interface FullscreenController {
    /** True when the active platform environment permits toggling fullscreen. */
    val isSupported: Boolean get() = false

    /** Live fullscreen state synced with platform/browser events (including `Esc` exit). */
    val isFullscreen: StateFlow<Boolean>

    /** Requests entering fullscreen; fails gracefully if unsupported or rejected. */
    suspend fun enter(): Result<Unit>

    /** Exits fullscreen; fails gracefully if unsupported or rejected. */
    suspend fun exit(): Result<Unit>

    /** Toggles between fullscreen and normal window mode. */
    suspend fun toggle(): Result<Unit> = if (isFullscreen.value) exit() else enter()
}

internal class UnsupportedFullscreenController : FullscreenController {
    override val isSupported: Boolean = false
    override val isFullscreen: StateFlow<Boolean> = MutableStateFlow(false)

    override suspend fun enter(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Fullscreen toggle is not supported on this platform."))

    override suspend fun exit(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Fullscreen toggle is not supported on this platform."))
}

expect fun createPlatformFullscreenController(): FullscreenController
