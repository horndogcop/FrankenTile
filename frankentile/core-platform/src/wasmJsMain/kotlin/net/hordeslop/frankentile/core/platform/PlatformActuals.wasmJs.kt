// SPDX-License-Identifier: Apache-2.0 OR Unlicense

@file:OptIn(ExperimentalWasmJsInterop::class)

package net.hordeslop.frankentile.core.platform

import kotlinx.coroutines.suspendCancellableCoroutine
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ImageMetadata
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.ExperimentalWasmJsInterop

private fun jsNowMillis(): Double = js("Date.now()")

private fun jsLocalStorageGet(key: String): String? =
    js("(() => { try { return window.localStorage.getItem(key); } catch (_) { return null; } })()")

private fun jsLocalStorageSet(key: String, value: String): Boolean =
    js("(() => { try { window.localStorage.setItem(key, value); return true; } catch (_) { return false; } })()")

private fun jsLocalStorageRemove(key: String): Unit =
    js("(() => { try { window.localStorage.removeItem(key); } catch (_) {} })()")

private fun jsGetDocumentTitle(): String =
    js("(() => { try { return document.title || 'FrankenTile'; } catch (_) { return 'FrankenTile'; } })()")

private fun jsSetDocumentTitle(title: String): Unit =
    js("(() => { try { document.title = title; } catch (_) {} })()")

private fun jsTriggerDownload(base64: String, fileName: String, mimeType: String): Boolean =
    js(
        """(() => {
            try {
                const bin = atob(base64);
                const bytes = new Uint8Array(bin.length);
                for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
                const blob = new Blob([bytes], { type: mimeType });
                const url = URL.createObjectURL(blob);
                const a = document.createElement('a');
                a.href = url;
                a.download = fileName;
                a.style.display = 'none';
                document.body.appendChild(a);
                a.click();
                document.body.removeChild(a);
                setTimeout(() => URL.revokeObjectURL(url), 1000);
                return true;
            } catch (_) {
                return false;
            }
        })()""",
    )

private fun jsSetWakeLock(enabled: Boolean): Unit =
    js(
        """(() => {
            try {
                if (!navigator.wakeLock) return;
                if (enabled) {
                    if (!window.__ftWakeLock) {
                        navigator.wakeLock.request('screen').then(s => { window.__ftWakeLock = s; }).catch(() => {});
                    }
                } else if (window.__ftWakeLock) {
                    window.__ftWakeLock.release().catch(() => {});
                    window.__ftWakeLock = null;
                }
            } catch (_) {}
        })()""",
    )

private fun jsDecodeImageToRgba(
    base64: String,
    mimeType: String,
    onOk: (Int, Int, String) -> Unit,
    onErr: (String) -> Unit,
): Unit = js(
    """(() => {
        try {
            const bin = atob(base64);
            const bytes = new Uint8Array(bin.length);
            for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
            const blob = new Blob([bytes], { type: mimeType });
            createImageBitmap(blob, { imageOrientation: 'from-image' }).then(bmp => {
                const canvas = document.createElement('canvas');
                canvas.width = bmp.width;
                canvas.height = bmp.height;
                const ctx = canvas.getContext('2d');
                ctx.drawImage(bmp, 0, 0);
                const data = ctx.getImageData(0, 0, bmp.width, bmp.height).data;
                let str = '';
                const chunk = 0x8000;
                for (let i = 0; i < data.length; i += chunk) {
                    str += String.fromCharCode.apply(null, data.subarray(i, i + chunk));
                }
                const outB64 = btoa(str);
                if (bmp.close) bmp.close();
                onOk(canvas.width, canvas.height, outB64);
            }).catch(err => onErr(String(err && err.message ? err.message : err)));
        } catch (err) {
            onErr(String(err && err.message ? err.message : err));
        }
    })()""",
)

private fun jsProbeImageMetadata(
    base64: String,
    mimeType: String,
    onOk: (Int, Int) -> Unit,
    onErr: (String) -> Unit,
): Unit = js(
    """(() => {
        try {
            const bin = atob(base64);
            const bytes = new Uint8Array(bin.length);
            for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
            const blob = new Blob([bytes], { type: mimeType });
            createImageBitmap(blob, { imageOrientation: 'from-image' }).then(bmp => {
                const w = bmp.width;
                const h = bmp.height;
                if (bmp.close) bmp.close();
                onOk(w, h);
            }).catch(err => onErr(String(err && err.message ? err.message : err)));
        } catch (err) {
            onErr(String(err && err.message ? err.message : err));
        }
    })()""",
)

private fun jsEncodeRgba(
    width: Int,
    height: Int,
    rgbaBase64: String,
    mimeType: String,
    quality: Double,
    onOk: (String) -> Unit,
    onErr: (String) -> Unit,
): Unit = js(
    """(() => {
        try {
            const bin = atob(rgbaBase64);
            const rgba = new Uint8ClampedArray(bin.length);
            for (let i = 0; i < bin.length; i++) rgba[i] = bin.charCodeAt(i);
            const canvas = document.createElement('canvas');
            canvas.width = width;
            canvas.height = height;
            const ctx = canvas.getContext('2d');
            ctx.putImageData(new ImageData(rgba, width, height), 0, 0);
            canvas.toBlob(blob => {
                if (!blob) {
                    onErr('Canvas toBlob returned null');
                    return;
                }
                blob.arrayBuffer().then(buf => {
                    const bytes = new Uint8Array(buf);
                    let str = '';
                    const chunk = 0x8000;
                    for (let i = 0; i < bytes.length; i += chunk) {
                        str += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
                    }
                    onOk(btoa(str));
                }).catch(err => onErr(String(err && err.message ? err.message : err)));
            }, mimeType, quality);
        } catch (err) {
            onErr(String(err && err.message ? err.message : err));
        }
    })()""",
)

private fun jsIdbExec(
    op: String,
    encodedKey: String,
    base64: String,
    onOk: (Boolean, String, Double) -> Unit,
    onErr: (String) -> Unit,
): Unit = js(
    """(() => {
        const bytesToBase64 = (bytes) => {
            let str = '';
            const chunk = 0x8000;
            for (let i = 0; i < bytes.length; i += chunk) {
                str += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
            }
            return btoa(str);
        };
        const base64ToBytes = (b64) => {
            const bin = atob(b64);
            const bytes = new Uint8Array(bin.length);
            for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
            return bytes;
        };
        try {
            if (typeof indexedDB === 'undefined') { onErr('IDB_UNAVAILABLE'); return; }
            const req = indexedDB.open('frankentile_blobs', 1);
            req.onupgradeneeded = () => {
                const db = req.result;
                if (!db.objectStoreNames.contains('blobs')) db.createObjectStore('blobs');
            };
            req.onerror = () => onErr('IDB_UNAVAILABLE');
            req.onsuccess = () => {
                const db = req.result;
                const fail = (err, fallback) => {
                    const msg = err ? String(err.message || err.name) : fallback;
                    db.close();
                    onErr(msg);
                };
                try {
                    const mode = (op === 'put' || op === 'delete') ? 'readwrite' : 'readonly';
                    const tx = db.transaction('blobs', mode);
                    const store = tx.objectStore('blobs');
                    if (op === 'put') {
                        store.put(base64ToBytes(base64), encodedKey);
                        tx.oncomplete = () => { db.close(); onOk(true, '', 0); };
                        tx.onerror = () => fail(tx.error, 'write failed');
                        tx.onabort = () => fail(tx.error, 'write aborted');
                    } else if (op === 'delete') {
                        store.delete(encodedKey);
                        tx.oncomplete = () => { db.close(); onOk(true, '', 0); };
                        tx.onerror = () => fail(tx.error, 'delete failed');
                    } else if (op === 'get') {
                        const getReq = store.get(encodedKey);
                        getReq.onsuccess = () => {
                            const val = getReq.result;
                            if (val == null) { db.close(); onOk(false, '', 0); return; }
                            const bytes = val instanceof Uint8Array ? val : new Uint8Array(val);
                            db.close();
                            onOk(true, bytesToBase64(bytes), bytes.byteLength);
                        };
                        getReq.onerror = () => fail(getReq.error, 'read failed');
                    } else if (op === 'size') {
                        const getReq = store.get(encodedKey);
                        getReq.onsuccess = () => {
                            const val = getReq.result;
                            db.close();
                            if (val == null || typeof val.byteLength !== 'number') { onOk(false, '', 0); return; }
                            onOk(true, '', val.byteLength);
                        };
                        getReq.onerror = () => fail(getReq.error, 'size failed');
                    } else if (op === 'keys') {
                        const kReq = store.getAllKeys();
                        kReq.onsuccess = () => {
                            const list = (kReq.result || []).map(String);
                            db.close();
                            onOk(true, list.join('\n'), list.length);
                        };
                        kReq.onerror = () => fail(kReq.error, 'keys failed');
                    } else if (op === 'totalBytes') {
                        let total = 0;
                        const cursorReq = store.openCursor();
                        cursorReq.onsuccess = () => {
                            const cursor = cursorReq.result;
                            if (cursor) {
                                const val = cursor.value;
                                if (val && typeof val.byteLength === 'number') total += val.byteLength;
                                cursor.continue();
                            } else {
                                db.close();
                                onOk(true, '', total);
                            }
                        };
                        cursorReq.onerror = () => fail(cursorReq.error, 'size failed');
                    } else {
                        db.close();
                        onErr('Unknown IDB op: ' + op);
                    }
                } catch (e) { fail(e, 'idb error'); }
            };
        } catch (_) { onErr('IDB_UNAVAILABLE'); }
    })()""",
)

private class WasmImageCodec : ImageCodec {
    override suspend fun decodeMetadata(bytes: ByteArray, fileName: String?): ImageMetadata {
        val format = PlatformCodecHelpers.detectUploadFormat(bytes)
        val mime = PlatformCodecHelpers.mimeTypeFor(format)
        val b64 = PlatformCodecHelpers.base64Encode(bytes)
        val (width, height) = suspendCancellableCoroutine<Pair<Int, Int>> { cont ->
            jsProbeImageMetadata(
                base64 = b64,
                mimeType = mime,
                onOk = { w, h ->
                    if (cont.isActive) cont.resume(w to h)
                },
                onErr = { msg ->
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("Wasm metadata probe failed: $msg"))
                },
            )
        }
        return ImageMetadata(
            width = width,
            height = height,
            hasAlpha = format != UploadFormat.JPEG,
            sourceFormat = format,
            fileName = fileName,
        )
    }

    override suspend fun decodeRgba(bytes: ByteArray): RawPixelImage {
        val format = PlatformCodecHelpers.detectUploadFormat(bytes)
        val mime = PlatformCodecHelpers.mimeTypeFor(format)
        val b64 = PlatformCodecHelpers.base64Encode(bytes)
        return suspendCancellableCoroutine { cont ->
            jsDecodeImageToRgba(
                base64 = b64,
                mimeType = mime,
                onOk = { width, height, rgbaB64 ->
                    val rgba = PlatformCodecHelpers.base64Decode(rgbaB64)
                    val hasAlpha = PlatformCodecHelpers.hasAnyTransparency(rgba)
                    if (cont.isActive) {
                        cont.resume(RawPixelImage(width = width, height = height, rgba = rgba, hasAlpha = hasAlpha))
                    }
                },
                onErr = { msg ->
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("Wasm image decode failed: $msg"))
                },
            )
        }
    }

    override suspend fun encode(image: RawPixelImage, format: UploadFormat, quality: Int): ByteArray {
        val mime = PlatformCodecHelpers.mimeTypeFor(format)
        val rgbaB64 = PlatformCodecHelpers.base64Encode(image.rgba)
        val q = (quality.coerceIn(1, 100) / 100.0)
        return suspendCancellableCoroutine { cont ->
            jsEncodeRgba(
                width = image.width,
                height = image.height,
                rgbaBase64 = rgbaB64,
                mimeType = mime,
                quality = q,
                onOk = { outB64 ->
                    if (cont.isActive) cont.resume(PlatformCodecHelpers.base64Decode(outB64))
                },
                onErr = { msg ->
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("Wasm image encode failed: $msg"))
                },
            )
        }
    }

    override suspend fun encodeExport(
        image: RawPixelImage,
        config: ExportConfig,
        sourceFormat: UploadFormat,
    ): EncodedImage {
        val target = PlatformCodecHelpers.resolveExportFormat(config, sourceFormat)
        // Fresh Canvas toBlob strips EXIF/IPTC metadata automatically.
        val bytes = encode(image, target, config.quality)
        return PlatformCodecHelpers.encodedImageFor(bytes, target)
    }
}

private class WasmFileBridge : FileBridge {
    override val supportsOpenExternal: Boolean = false
    override val supportedSaveLocations: List<SaveLocationMode> =
        listOf(SaveLocationMode.DOWNLOADS_SUBDIR)

    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<String> {
        val safeName = PlatformCodecHelpers.sanitizeFileName(suggestedName)
        val b64 = PlatformCodecHelpers.base64Encode(bytes)
        return if (jsTriggerDownload(b64, safeName, mimeType)) {
            Result.success(safeName)
        } else {
            Result.failure(IllegalStateException("Browser download failed."))
        }
    }

    override suspend fun shareImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = saveImage(bytes, suggestedName, mimeType).map { }

    override suspend fun openImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("Opening images externally is unavailable in the browser; use Export Output instead."),
    )
}

/**
 * Browser origin-scoped storage (localStorage). Not hardware-keychain encrypted; UI settings
 * should surface this caveat on Web/Wasm.
 */
private class WasmSecureKeyStore : SecureKeyStore {
    private val keyName = "frankentile:api_key"
    override suspend fun readApiKey(): String? = jsLocalStorageGet(keyName)?.trim()?.ifEmpty { null }
    override suspend fun writeApiKey(key: String) {
        check(jsLocalStorageSet(keyName, key.trim())) {
            "Failed to save API key to browser localStorage (quota exceeded or storage blocked)."
        }
    }
    override suspend fun clearApiKey() {
        jsLocalStorageRemove(keyName)
    }
}

/**
 * IndexedDB-backed binary [BlobStorage] for Web/Wasm so large tile blobs persist across
 * reloads without hitting localStorage's ~5MB limit. Uses hex-encoded keys matching native
 * platforms, and gracefully falls back to an in-memory map if IndexedDB itself is blocked
 * or unavailable (while still surfacing real write/quota errors).
 */
private class WasmBlobStorage : BlobStorage {
    private val memoryFallback = LinkedHashMap<String, ByteArray>()
    private var useMemoryFallback = false
    private val keyIndex = BoundedBlobKeyIndex(
        readRaw = {
            if (useMemoryFallback) {
                memoryFallback[BlobKeyIndexCodec.INDEX_FILE_NAME]?.decodeToString()
            } else {
                withIdbFallback(
                    fallback = { memoryFallback[BlobKeyIndexCodec.INDEX_FILE_NAME]?.decodeToString() },
                    idbOp = { onErr, onFinish ->
                        jsIdbExec("get", BlobKeyIndexCodec.INDEX_FILE_NAME, "", { found, b64, _ ->
                            onFinish(if (found) PlatformCodecHelpers.base64Decode(b64).decodeToString() else null)
                        }, onErr)
                    },
                )
            }
        },
        writeRaw = { content ->
            val bytes = content.encodeToByteArray()
            val b64 = PlatformCodecHelpers.base64Encode(bytes)
            withIdbFallback(
                fallback = { memoryFallback[BlobKeyIndexCodec.INDEX_FILE_NAME] = bytes },
                idbOp = { onErr, onFinish ->
                    jsIdbExec("put", BlobKeyIndexCodec.INDEX_FILE_NAME, b64, { _, _, _ -> onFinish(Unit) }, onErr)
                },
            )
        },
    )

    private suspend fun <T> withIdbFallback(
        fallback: () -> T,
        idbOp: (onErr: (String) -> Unit, onFinish: (T) -> Unit) -> Unit,
    ): T {
        if (useMemoryFallback) return fallback()
        return try {
            suspendCancellableCoroutine { cont ->
                idbOp(
                    { msg -> if (cont.isActive) cont.resumeWithException(IllegalStateException(msg)) },
                    { value -> if (cont.isActive) cont.resume(value) },
                )
            }
        } catch (e: IllegalStateException) {
            if (e.message == IDB_UNAVAILABLE) {
                useMemoryFallback = true
                fallback()
            } else {
                throw e
            }
        }
    }

    override suspend fun put(key: String, bytes: ByteArray) {
        val encodedKey = PlatformCodecHelpers.encodeStorageKey(key)
        val b64 = PlatformCodecHelpers.base64Encode(bytes)
        withIdbFallback(
            fallback = { memoryFallback[key] = bytes.copyOf() },
            idbOp = { onErr, onFinish ->
                jsIdbExec("put", encodedKey, b64, { _, _, _ -> onFinish(Unit) }, onErr)
            },
        )
        if (!useMemoryFallback) {
            keyIndex.recordIfHashed(key, encodedKey)
        }
    }

    override suspend fun get(key: String): ByteArray? {
        val encodedKey = PlatformCodecHelpers.encodeStorageKey(key)
        val primary = withIdbFallback(
            fallback = { memoryFallback[key]?.copyOf() },
            idbOp = { onErr, onFinish ->
                jsIdbExec("get", encodedKey, "", { found, b64, _ ->
                    onFinish(if (found) PlatformCodecHelpers.base64Decode(b64) else null)
                }, onErr)
            },
        )
        if (primary != null || useMemoryFallback || !BlobKeyIndexCodec.isHashedStorageKey(encodedKey)) return primary
        val legacyKey = PlatformCodecHelpers.encodeLegacyHexStorageKey(key)
        return withIdbFallback(
            fallback = { null },
            idbOp = { onErr, onFinish ->
                jsIdbExec("get", legacyKey, "", { found, b64, _ ->
                    onFinish(if (found) PlatformCodecHelpers.base64Decode(b64) else null)
                }, onErr)
            },
        )
    }

    override suspend fun sizeOf(key: String): Long? {
        val encodedKey = PlatformCodecHelpers.encodeStorageKey(key)
        val primary = withIdbFallback(
            fallback = { memoryFallback[key]?.size?.toLong() },
            idbOp = { onErr, onFinish ->
                jsIdbExec("size", encodedKey, "", { found, _, bytes ->
                    onFinish(if (found) bytes.toLong() else null)
                }, onErr)
            },
        )
        if (primary != null || useMemoryFallback || !BlobKeyIndexCodec.isHashedStorageKey(encodedKey)) return primary
        val legacyKey = PlatformCodecHelpers.encodeLegacyHexStorageKey(key)
        return withIdbFallback(
            fallback = { null },
            idbOp = { onErr, onFinish ->
                jsIdbExec("size", legacyKey, "", { found, _, bytes ->
                    onFinish(if (found) bytes.toLong() else null)
                }, onErr)
            },
        )
    }

    override suspend fun delete(key: String) {
        val encodedKey = PlatformCodecHelpers.encodeStorageKey(key)
        withIdbFallback(
            fallback = {
                memoryFallback.remove(key)
                Unit
            },
            idbOp = { onErr, onFinish ->
                jsIdbExec("delete", encodedKey, "", { _, _, _ -> onFinish(Unit) }, onErr)
            },
        )
        if (!useMemoryFallback && BlobKeyIndexCodec.isHashedStorageKey(encodedKey)) {
            val legacyKey = PlatformCodecHelpers.encodeLegacyHexStorageKey(key)
            withIdbFallback(
                fallback = { Unit },
                idbOp = { onErr, onFinish ->
                    jsIdbExec("delete", legacyKey, "", { _, _, _ -> onFinish(Unit) }, onErr)
                },
            )
            keyIndex.removeIfHashed(encodedKey)
        }
    }

    override suspend fun keys(prefix: String): List<String> {
        if (useMemoryFallback) {
            return memoryFallback.keys
                .filter { !BlobKeyIndexCodec.isReservedIndexFile(it) && it.startsWith(prefix) }
                .sorted()
        }
        val physicalNames = withIdbFallback(
            fallback = { emptyList() },
            idbOp = { onErr, onFinish ->
                jsIdbExec("keys", "", "", { _, joined, _ ->
                    onFinish(if (joined.isEmpty()) emptyList() else joined.split('\n'))
                }, onErr)
            },
        )
        return if (useMemoryFallback) {
            memoryFallback.keys
                .filter { !BlobKeyIndexCodec.isReservedIndexFile(it) && it.startsWith(prefix) }
                .sorted()
        } else {
            BlobKeyIndexCodec.resolveKeys(physicalNames, keyIndex.snapshot(), prefix)
        }
    }

    override suspend fun totalBytes(): Long {
        if (useMemoryFallback) {
            return memoryFallback.entries
                .filterNot { BlobKeyIndexCodec.isReservedIndexFile(it.key) }
                .sumOf { it.value.size.toLong() }
        }
        val total = withIdbFallback(
            fallback = {
                memoryFallback.entries
                    .filterNot { BlobKeyIndexCodec.isReservedIndexFile(it.key) }
                    .sumOf { it.value.size.toLong() }
            },
            idbOp = { onErr, onFinish ->
                jsIdbExec("totalBytes", "", "", { _, _, bytes -> onFinish(bytes.toLong()) }, onErr)
            },
        )
        if (useMemoryFallback) return total
        val indexSize = withIdbFallback(
            fallback = { 0L },
            idbOp = { onErr, onFinish ->
                jsIdbExec("size", BlobKeyIndexCodec.INDEX_FILE_NAME, "", { found, _, bytes ->
                    onFinish(if (found) bytes.toLong() else 0L)
                }, onErr)
            },
        )
        return (total - indexSize).coerceAtLeast(0L)
    }

    private companion object {
        const val IDB_UNAVAILABLE = "IDB_UNAVAILABLE"
    }
}

private class WasmAtomicTextStore : AtomicTextStore {
    private fun storageKey(name: String): String =
        "frankentile:state:${PlatformCodecHelpers.sanitizeFileName(name, fallback = "state.json")}"

    override suspend fun read(name: String): String? = jsLocalStorageGet(storageKey(name))

    override suspend fun write(name: String, content: String) {
        check(jsLocalStorageSet(storageKey(name), content)) {
            "localStorage write failed (quota exceeded or storage blocked)."
        }
    }

    override suspend fun delete(name: String) {
        jsLocalStorageRemove(storageKey(name))
    }
}

private object WasmBackgroundGuard : BackgroundGuard {
    private var originalTitle: String? = null

    override fun beginActiveJob(jobTitle: String, progressFraction: Float) {
        if (originalTitle == null) originalTitle = jsGetDocumentTitle()
        val pct = (progressFraction.coerceIn(0f, 1f) * 100f).toInt()
        jsSetDocumentTitle("($pct%) $jobTitle — FrankenTile")
    }

    override fun updateProgress(progressFraction: Float, subtitle: String) {
        val pct = (progressFraction.coerceIn(0f, 1f) * 100f).toInt()
        jsSetDocumentTitle("($pct%) $subtitle — FrankenTile")
    }

    override fun endActiveJob() {
        originalTitle?.let { jsSetDocumentTitle(it) }
        originalTitle = null
    }
}

private object WasmKeepAwake : KeepAwake {
    override fun setEnabled(enabled: Boolean) {
        jsSetWakeLock(enabled)
    }
}

actual fun createPlatformImageCodec(): ImageCodec = WasmImageCodec()
actual fun createPlatformFileBridge(): FileBridge = WasmFileBridge()
actual fun createPlatformClipboardBridge(): ClipboardBridge = StubClipboardBridge()
actual fun createPlatformSecureKeyStore(): SecureKeyStore = WasmSecureKeyStore()
actual fun createPlatformBlobStorage(): BlobStorage = WasmBlobStorage()
actual fun createPlatformAtomicTextStore(): AtomicTextStore = WasmAtomicTextStore()
actual fun createPlatformBackgroundGuard(): BackgroundGuard = WasmBackgroundGuard
actual fun createPlatformKeepAwake(): KeepAwake = WasmKeepAwake
actual fun createPlatformClock(): PlatformClock = object : PlatformClock {
    override fun nowEpochMillis(): Long = jsNowMillis().toLong()
}
actual fun createPlatformLogger(): PlatformLogger = SimpleLogger("Wasm")
actual fun platformKeyStorageNote(): String? =
    "On Web/Wasm, your API key is stored unencrypted in browser localStorage for this origin. Avoid saving personal keys on shared devices."
actual fun platformArtifactStorageDescription(): String = "IndexedDB (browser local storage)"
