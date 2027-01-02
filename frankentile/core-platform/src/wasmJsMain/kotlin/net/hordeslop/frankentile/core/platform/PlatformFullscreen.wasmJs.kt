// SPDX-License-Identifier: Apache-2.0 OR Unlicense

@file:OptIn(ExperimentalWasmJsInterop::class)

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.js.ExperimentalWasmJsInterop

private fun jsIsFullscreenSupported(): Boolean =
    js(
        """(() => {
            try {
                return typeof document !== 'undefined' &&
                    Boolean(document.fullscreenEnabled) &&
                    Boolean(document.documentElement) &&
                    typeof document.documentElement.requestFullscreen === 'function';
            } catch (_) {
                return false;
            }
        })()""",
    )

private fun jsIsFullscreenActive(): Boolean =
    js(
        """(() => {
            try {
                return typeof document !== 'undefined' && Boolean(document.fullscreenElement);
            } catch (_) {
                return false;
            }
        })()""",
    )

private fun jsSubscribeFullscreenChange(onChange: (Boolean) -> Unit): Unit =
    js(
        """(() => {
            try {
                if (typeof document === 'undefined' || typeof document.addEventListener !== 'function') return;
                if (typeof globalThis.__ftFsListenerCleanup === 'function') {
                    globalThis.__ftFsListenerCleanup();
                }
                const handler = () => {
                    onChange(Boolean(document.fullscreenElement));
                };
                document.addEventListener('fullscreenchange', handler);
                document.addEventListener('fullscreenerror', handler);
                globalThis.__ftFsListenerCleanup = () => {
                    document.removeEventListener('fullscreenchange', handler);
                    document.removeEventListener('fullscreenerror', handler);
                };
            } catch (_) {}
        })()""",
    )

private fun jsRequestFullscreen(
    onOk: () -> Unit,
    onErr: (String) -> Unit,
): Unit = js(
    """(() => {
        try {
            if (typeof document === 'undefined' || !document.documentElement || typeof document.documentElement.requestFullscreen !== 'function') {
                onErr('Fullscreen API is unavailable in this browser.');
                return;
            }
            const res = document.documentElement.requestFullscreen();
            if (res && typeof res.then === 'function') {
                res.then(() => onOk()).catch(err => onErr(String(err && err.message ? err.message : err)));
            } else {
                onOk();
            }
        } catch (err) {
            onErr(String(err && err.message ? err.message : err));
        }
    })()""",
)

private fun jsExitFullscreen(
    onOk: () -> Unit,
    onErr: (String) -> Unit,
): Unit = js(
    """(() => {
        try {
            if (typeof document === 'undefined' || !document.fullscreenElement) {
                onOk();
                return;
            }
            if (typeof document.exitFullscreen !== 'function') {
                onErr('Exit fullscreen is unavailable in this browser.');
                return;
            }
            const res = document.exitFullscreen();
            if (res && typeof res.then === 'function') {
                res.then(() => onOk()).catch(err => onErr(String(err && err.message ? err.message : err)));
            } else {
                onOk();
            }
        } catch (err) {
            onErr(String(err && err.message ? err.message : err));
        }
    })()""",
)

private class WasmFullscreenController : FullscreenController {
    private val _isFullscreen = MutableStateFlow(jsIsFullscreenActive())

    override val isSupported: Boolean
        get() = jsIsFullscreenSupported()

    override val isFullscreen: StateFlow<Boolean> = _isFullscreen.asStateFlow()

    init {
        jsSubscribeFullscreenChange { active ->
            _isFullscreen.value = active
        }
    }

    override suspend fun enter(): Result<Unit> {
        if (!isSupported) {
            return Result.failure(UnsupportedOperationException("Fullscreen is unavailable or blocked in this browser environment."))
        }
        return suspendCancellableCoroutine { cont ->
            jsRequestFullscreen(
                onOk = {
                    _isFullscreen.value = jsIsFullscreenActive()
                    if (cont.isActive) cont.resume(Result.success(Unit))
                },
                onErr = { message ->
                    _isFullscreen.value = jsIsFullscreenActive()
                    if (cont.isActive) {
                        cont.resume(
                            Result.failure(
                                IllegalStateException(
                                    message.ifBlank { "Browser denied fullscreen request." },
                                ),
                            ),
                        )
                    }
                },
            )
        }
    }

    override suspend fun exit(): Result<Unit> = suspendCancellableCoroutine { cont ->
        jsExitFullscreen(
            onOk = {
                _isFullscreen.value = jsIsFullscreenActive()
                if (cont.isActive) cont.resume(Result.success(Unit))
            },
            onErr = { message ->
                _isFullscreen.value = jsIsFullscreenActive()
                if (cont.isActive) {
                    cont.resume(
                        Result.failure(
                            IllegalStateException(
                                message.ifBlank { "Could not exit fullscreen." },
                            ),
                        ),
                    )
                }
            },
        )
    }
}

actual fun createPlatformFullscreenController(): FullscreenController = WasmFullscreenController()
