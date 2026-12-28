// SPDX-License-Identifier: Apache-2.0 OR Unlicense

@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package net.hordeslop.frankentile.core.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ImageMetadata
import net.hordeslop.frankentile.core.model.SaveLocationMode
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.model.runSuspendCatching
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetCreationRequest
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAuthorizationStatus
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentInteractionController
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIPasteboard
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UISceneActivationStateForegroundInactive
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

private fun iosAppSubdir(relative: String): String {
    val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
        .firstOrNull() as? String ?: ""
    val dir = "$docs/frankentile/$relative"
    NSFileManager.defaultManager.createDirectoryAtPath(
        path = dir,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    return dir
}

private fun ByteArray.toNSData(): NSData = usePinned { pinned ->
    if (isEmpty()) {
        NSData()
    } else {
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}

private fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val bytes = ByteArray(len)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), this.bytes, length)
    }
    return bytes
}

private class IosImageCodec : ImageCodec {
    override suspend fun decodeMetadata(bytes: ByteArray, fileName: String?): ImageMetadata {
        val format = PlatformCodecHelpers.detectUploadFormat(bytes)
        val raw = decodeRgba(bytes)
        return ImageMetadata(
            width = raw.width,
            height = raw.height,
            hasAlpha = raw.hasAlpha,
            sourceFormat = format,
            fileName = fileName,
        )
    }

    override suspend fun decodeRgba(bytes: ByteArray): RawPixelImage {
        val format = PlatformCodecHelpers.detectUploadFormat(bytes)
        val orientation = if (format == UploadFormat.JPEG) ExifOrientation.parseJpeg(bytes) else 1
        val image = UIImage(data = bytes.toNSData())
        val cgImage = image.CGImage ?: error("Unable to decode iOS UIImage bytes.")
        val width = platform.CoreGraphics.CGImageGetWidth(cgImage).toInt()
        val height = platform.CoreGraphics.CGImageGetHeight(cgImage).toInt()
        require(width > 0 && height > 0) { "Decoded iOS image has invalid dimensions." }

        val rgba = ByteArray(width * height * 4)
        val colorSpace = CGColorSpaceCreateDeviceRGB()
        try {
            rgba.usePinned { pinned ->
                val ctx = CGBitmapContextCreate(
                    data = pinned.addressOf(0),
                    width = width.toULong(),
                    height = height.toULong(),
                    bitsPerComponent = 8u,
                    bytesPerRow = (width * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = kCGBitmapByteOrder32Big or CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value,
                ) ?: error("CGBitmapContextCreate failed.")
                try {
                    CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), cgImage)
                } finally {
                    CGContextRelease(ctx)
                }
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
        val raw = RawPixelImage(
            width = width,
            height = height,
            rgba = rgba,
            hasAlpha = PlatformCodecHelpers.hasAnyTransparency(rgba),
        )
        return ExifOrientation.apply(raw, orientation)
    }

    override suspend fun encode(image: RawPixelImage, format: UploadFormat, quality: Int): ByteArray {
        val uiImage = rgbaToUiImage(image)
        val nsData = when (format) {
            UploadFormat.JPEG -> UIImageJPEGRepresentation(uiImage, quality.coerceIn(1, 100) / 100.0)
            // UIKit does not provide a native WebP encoder; fall back losslessly to PNG on iOS.
            UploadFormat.PNG, UploadFormat.WEBP -> UIImagePNGRepresentation(uiImage)
        } ?: error("iOS image encode failed for $format.")
        return nsData.toByteArray()
    }

    override suspend fun encodeExport(
        image: RawPixelImage,
        config: ExportConfig,
        sourceFormat: UploadFormat,
    ): EncodedImage {
        val target = PlatformCodecHelpers.resolveExportFormat(config, sourceFormat)
        val bytes = encode(image, target, config.quality)
        return PlatformCodecHelpers.encodedImageFor(bytes, target)
    }

    private fun rgbaToUiImage(image: RawPixelImage): UIImage {
        val colorSpace = CGColorSpaceCreateDeviceRGB()
        try {
            val copy = image.rgba.copyOf()
            val cgImage = copy.usePinned { pinned ->
                val ctx = CGBitmapContextCreate(
                    data = pinned.addressOf(0),
                    width = image.width.toULong(),
                    height = image.height.toULong(),
                    bitsPerComponent = 8u,
                    bytesPerRow = (image.width * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = kCGBitmapByteOrder32Big or CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value,
                ) ?: error("CGBitmapContextCreate failed.")
                try {
                    CGBitmapContextCreateImage(ctx) ?: error("CGBitmapContextCreateImage failed.")
                } finally {
                    CGContextRelease(ctx)
                }
            }
            try {
                return UIImage.imageWithCGImage(cgImage)
            } finally {
                CGImageRelease(cgImage)
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }
}

private class IosFileBridge : FileBridge {
    override val supportsPhotosLibraryExport: Boolean = true
    override val supportedSaveLocations: List<SaveLocationMode> =
        listOf(SaveLocationMode.PRIVATE_APP_DATA)

    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<String> = saveImage(
        bytes = bytes,
        suggestedName = suggestedName,
        mimeType = mimeType,
        saveLocation = SaveLocationMode.PRIVATE_APP_DATA,
        customDirectoryUri = null,
        createNoMedia = false,
        saveToPhotos = false,
    )

    override suspend fun saveImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
        saveLocation: SaveLocationMode,
        customDirectoryUri: String?,
        createNoMedia: Boolean,
        saveToPhotos: Boolean,
    ): Result<String> = runSuspendCatching {
        val dir = iosAppSubdir("exports")
        val path = "$dir/${PlatformCodecHelpers.sanitizeFileName(suggestedName)}"
        check(bytes.toNSData().writeToFile(path, atomically = true)) {
            "Failed to write export image to $path"
        }
        if (saveToPhotos) {
            saveBytesToPhotosLibrary(bytes, savedPath = path)
            "$path (+ Photos library)"
        } else {
            path
        }
    }

    private suspend fun saveBytesToPhotosLibrary(bytes: ByteArray, savedPath: String) {
        val status = suspendCancellableCoroutine<PHAuthorizationStatus> { cont ->
            PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { authStatus ->
                if (cont.isActive) {
                    cont.resume(authStatus)
                }
            }
        }
        check(status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited) {
            "Saved to Files ($savedPath), but Photos library access was denied. Enable Add Photos Only access in iOS Settings."
        }
        val nsData = bytes.toNSData()
        suspendCancellableCoroutine<Unit> { cont ->
            PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                changeBlock = {
                    val req = PHAssetCreationRequest.creationRequestForAsset()
                    req.addResourceWithType(
                        type = PHAssetResourceTypePhoto,
                        data = nsData,
                        options = null,
                    )
                },
                completionHandler = { success, error ->
                    if (!cont.isActive) return@performChanges
                    if (success) {
                        cont.resume(Unit)
                    } else {
                        val reason = error?.localizedDescription ?: "Unknown Photos library error."
                        cont.resumeWithException(
                            IllegalStateException("Saved to Files ($savedPath), but could not add to Photos: $reason"),
                        )
                    }
                },
            )
        }
    }

    override suspend fun shareImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = runSuspendCatching {
        val url = writeIosViewerTempUrl(bytes, suggestedName)
        val presented = withContext(Dispatchers.Main) {
            val presenter = topIosViewController() ?: return@withContext false
            val activity = UIActivityViewController(
                activityItems = listOf(url),
                applicationActivities = null,
            )
            activity.popoverPresentationController?.apply {
                sourceView = presenter.view
                sourceRect = presenter.view.bounds
            }
            presenter.presentViewController(activity, animated = true, completion = null)
            true
        }
        check(presented) { "No active view controller available to share image." }
    }

    override suspend fun openImage(
        bytes: ByteArray,
        suggestedName: String,
        mimeType: String,
    ): Result<Unit> = runSuspendCatching {
        val url = writeIosViewerTempUrl(bytes, suggestedName)
        val controller = UIDocumentInteractionController.interactionControllerWithURL(url)
        val opened = withContext(Dispatchers.Main) {
            val rootView = topIosViewController()?.view
            if (rootView != null) {
                activeIosDocController = controller
                controller.presentOptionsMenuFromRect(
                    rect = rootView.bounds,
                    inView = rootView,
                    animated = true,
                )
            } else {
                false
            }
        }
        check(opened) { "No active view controller available to open image." }
    }

    private fun writeIosViewerTempUrl(bytes: ByteArray, suggestedName: String): NSURL {
        val dir = iosAppSubdir("viewer")
        pruneIosViewerFiles(dir, maxFiles = 6)
        val path = "$dir/${PlatformCodecHelpers.sanitizeFileName(suggestedName)}"
        check(bytes.toNSData().writeToFile(path, atomically = true)) {
            "Failed to write preview image to $path"
        }
        return NSURL.fileURLWithPath(path)
    }

    private fun activeIosKeyWindow(): UIWindow? {
        val scenes = UIApplication.sharedApplication.connectedScenes
            .mapNotNull { it as? UIWindowScene }
        val activeScene = scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
            ?: scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundInactive }
            ?: scenes.firstOrNull()
        val sceneWindows = activeScene?.windows?.mapNotNull { it as? UIWindow }.orEmpty()
        return sceneWindows.firstOrNull { it.keyWindow }
            ?: sceneWindows.firstOrNull { !it.hidden }
            ?: sceneWindows.firstOrNull()
    }

    private fun topIosViewController(): UIViewController? {
        var controller = activeIosKeyWindow()?.rootViewController
        while (controller?.presentedViewController != null) {
            controller = controller.presentedViewController
        }
        return controller
    }

    private fun pruneIosViewerFiles(dir: String, maxFiles: Int) {
        val fm = NSFileManager.defaultManager
        val names = fm.contentsOfDirectoryAtPath(dir, error = null)
            ?.mapNotNull { it as? String }
            ?: return
        if (names.size < maxFiles) return
        val dated = names.map { name ->
            val path = "$dir/$name"
            val attrs = fm.attributesOfItemAtPath(path, error = null)
            val mtime = (attrs?.get(NSFileModificationDate) as? NSDate)?.timeIntervalSince1970 ?: 0.0
            path to mtime
        }.sortedBy { it.second }
        val excess = (dated.size - (maxFiles - 1)).coerceAtLeast(0)
        for (i in 0 until excess) {
            fm.removeItemAtPath(dated[i].first, error = null)
        }
    }
}

// Retained so ARC does not deallocate the options sheet while visible.
private var activeIosDocController: UIDocumentInteractionController? = null

private class IosClipboardBridge : ClipboardBridge {
    override suspend fun readImage(): ByteArray? {
        val image = UIPasteboard.generalPasteboard.image ?: return null
        return UIImagePNGRepresentation(image)?.toByteArray()
    }

    override suspend fun writeImage(bytes: ByteArray, mimeType: String): Boolean {
        val image = UIImage(data = bytes.toNSData())
        UIPasteboard.generalPasteboard.image = image
        return true
    }
}

private class IosSecureKeyStore : SecureKeyStore {
    private val service = "net.hordeslop.frankentile"
    private val account = "ai_horde_api_key"

    override suspend fun readApiKey(): String? = memScoped {
        val query = CFDictionaryCreateMutable(null, 4, null, null) ?: return null
        val cfService = CFBridgingRetain(service)
        val cfAccount = CFBridgingRetain(account)
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, cfService)
            CFDictionaryAddValue(query, kSecAttrAccount, cfAccount)
            CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
            val result = alloc<CFTypeRefVar>()
            val status = SecItemCopyMatching(query, result.ptr)
            if (status != errSecSuccess || result.value == null) return null
            val nsData = CFBridgingRelease(result.value) as? NSData ?: return null
            nsData.toByteArray().decodeToString().trim().ifEmpty { null }
        } finally {
            cfService?.let { CFRelease(it) }
            cfAccount?.let { CFRelease(it) }
            CFRelease(query)
        }
    }

    override suspend fun writeApiKey(key: String) {
        val data = key.trim().encodeToByteArray().toNSData()
        val query = CFDictionaryCreateMutable(null, 3, null, null)
            ?: error("Failed to allocate Keychain query dictionary.")
        val updateAttrs = CFDictionaryCreateMutable(null, 2, null, null)
        if (updateAttrs == null) {
            CFRelease(query)
            error("Failed to allocate Keychain update dictionary.")
        }
        val cfService = CFBridgingRetain(service)
        val cfAccount = CFBridgingRetain(account)
        val cfData = CFBridgingRetain(data)
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, cfService)
            CFDictionaryAddValue(query, kSecAttrAccount, cfAccount)
            CFDictionaryAddValue(updateAttrs, kSecValueData, cfData)
            CFDictionaryAddValue(updateAttrs, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)

            val updateStatus = SecItemUpdate(query, updateAttrs)
            when (updateStatus) {
                errSecSuccess -> return
                errSecItemNotFound -> {
                    val addAttrs = CFDictionaryCreateMutable(null, 5, null, null)
                        ?: error("Failed to allocate Keychain add dictionary.")
                    try {
                        CFDictionaryAddValue(addAttrs, kSecClass, kSecClassGenericPassword)
                        CFDictionaryAddValue(addAttrs, kSecAttrService, cfService)
                        CFDictionaryAddValue(addAttrs, kSecAttrAccount, cfAccount)
                        CFDictionaryAddValue(addAttrs, kSecValueData, cfData)
                        CFDictionaryAddValue(addAttrs, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                        val addStatus = SecItemAdd(addAttrs, null)
                        check(addStatus == errSecSuccess) {
                            "Failed to save API key to iOS Keychain (OSStatus $addStatus)."
                        }
                    } finally {
                        CFRelease(addAttrs)
                    }
                }
                else -> error("Failed to update API key in iOS Keychain (OSStatus $updateStatus).")
            }
        } finally {
            cfService?.let { CFRelease(it) }
            cfAccount?.let { CFRelease(it) }
            cfData?.let { CFRelease(it) }
            CFRelease(updateAttrs)
            CFRelease(query)
        }
    }

    override suspend fun clearApiKey() {
        val query = CFDictionaryCreateMutable(null, 3, null, null) ?: return
        val cfService = CFBridgingRetain(service)
        val cfAccount = CFBridgingRetain(account)
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, cfService)
            CFDictionaryAddValue(query, kSecAttrAccount, cfAccount)
            val status = SecItemDelete(query)
            check(status == errSecSuccess || status == errSecItemNotFound) {
                "Failed to clear API key from iOS Keychain (OSStatus $status)."
            }
        } finally {
            cfService?.let { CFRelease(it) }
            cfAccount?.let { CFRelease(it) }
            CFRelease(query)
        }
    }
}

private class IosBlobStorage : BlobStorage {
    private val dir: String get() = iosAppSubdir("blobs")
    private val indexPath: String get() = "$dir/${BlobKeyIndexCodec.INDEX_FILE_NAME}"
    private val keyIndex = BoundedBlobKeyIndex(
        readRaw = { NSString.stringWithContentsOfFile(indexPath, encoding = NSUTF8StringEncoding, error = null) },
        writeRaw = { content ->
            val data = (content as NSString).dataUsingEncoding(NSUTF8StringEncoding)
                ?: error("Failed to encode blob key index as UTF-8.")
            check(data.writeToFile(indexPath, atomically = true)) {
                "Failed to write blob key index to $indexPath"
            }
        },
    )

    private fun legacyPathIfSafe(key: String, encoded: String): String? {
        if (!BlobKeyIndexCodec.isHashedStorageKey(encoded)) return null
        val legacy = PlatformCodecHelpers.encodeLegacyHexStorageKey(key)
        return if (legacy.length <= BlobKeyIndexCodec.MAX_LEGACY_HEX_CHARS) "$dir/$legacy" else null
    }

    override suspend fun put(key: String, bytes: ByteArray) = withContext(Dispatchers.Default) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val path = "$dir/$encoded"
        check(bytes.toNSData().writeToFile(path, atomically = true)) {
            "Failed to write blob to $path"
        }
        keyIndex.recordIfHashed(key, encoded)
        legacyPathIfSafe(key, encoded)?.let { NSFileManager.defaultManager.removeItemAtPath(it, error = null) }
        Unit
    }

    override suspend fun get(key: String): ByteArray? = withContext(Dispatchers.Default) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val primary = NSData.dataWithContentsOfFile("$dir/$encoded")?.toByteArray()
        if (primary != null) return@withContext primary
        val legacy = legacyPathIfSafe(key, encoded) ?: return@withContext null
        NSData.dataWithContentsOfFile(legacy)?.toByteArray()
    }

    override suspend fun sizeOf(key: String): Long? = withContext(Dispatchers.Default) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        val primary = fileSizeAtPath("$dir/$encoded")
        if (primary != null) return@withContext primary
        val legacy = legacyPathIfSafe(key, encoded) ?: return@withContext null
        fileSizeAtPath(legacy)
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.Default) {
        val encoded = PlatformCodecHelpers.encodeStorageKey(key)
        NSFileManager.defaultManager.removeItemAtPath("$dir/$encoded", error = null)
        legacyPathIfSafe(key, encoded)?.let { NSFileManager.defaultManager.removeItemAtPath(it, error = null) }
        keyIndex.removeIfHashed(encoded)
    }

    override suspend fun keys(prefix: String): List<String> = withContext(Dispatchers.Default) {
        val entries = NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, error = null)
            ?.mapNotNull { it as? String }
            .orEmpty()
        BlobKeyIndexCodec.resolveKeys(entries, keyIndex.snapshot(), prefix)
    }

    override suspend fun totalBytes(): Long = withContext(Dispatchers.Default) {
        val entries = NSFileManager.defaultManager.contentsOfDirectoryAtPath(dir, error = null)
            ?.mapNotNull { it as? String }
            .orEmpty()
        entries
            .filterNot { BlobKeyIndexCodec.isReservedIndexFile(it) }
            .sumOf { name -> fileSizeAtPath("$dir/$name") ?: 0L }
    }

    private fun fileSizeAtPath(path: String): Long? {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null) ?: return null
        return (attrs[NSFileSize] as? NSNumber)?.longLongValue
    }
}

private class IosAtomicTextStore : AtomicTextStore {
    private fun pathFor(name: String): String =
        "${iosAppSubdir("state")}/${PlatformCodecHelpers.sanitizeFileName(name, fallback = "state.json")}"

    override suspend fun read(name: String): String? = withContext(Dispatchers.Default) {
        NSString.stringWithContentsOfFile(pathFor(name), encoding = NSUTF8StringEncoding, error = null)
    }

    override suspend fun write(name: String, content: String) = withContext(Dispatchers.Default) {
        val path = pathFor(name)
        val data = (content as NSString).dataUsingEncoding(NSUTF8StringEncoding)
            ?: error("Failed to encode state file $path as UTF-8.")
        check(data.writeToFile(path, atomically = true)) {
            "Failed to write state file to $path"
        }
    }

    override suspend fun delete(name: String) = withContext(Dispatchers.Default) {
        NSFileManager.defaultManager.removeItemAtPath(pathFor(name), error = null)
        Unit
    }
}

private object IosKeepAwake : KeepAwake {
    override fun setEnabled(enabled: Boolean) {
        if (NSThread.isMainThread) {
            UIApplication.sharedApplication.idleTimerDisabled = enabled
        } else {
            dispatch_async(dispatch_get_main_queue()) {
                UIApplication.sharedApplication.idleTimerDisabled = enabled
            }
        }
    }
}

actual fun createPlatformImageCodec(): ImageCodec = IosImageCodec()
actual fun createPlatformFileBridge(): FileBridge = IosFileBridge()
actual fun createPlatformClipboardBridge(): ClipboardBridge = IosClipboardBridge()
actual fun createPlatformSecureKeyStore(): SecureKeyStore = IosSecureKeyStore()
actual fun createPlatformBlobStorage(): BlobStorage = IosBlobStorage()
actual fun createPlatformAtomicTextStore(): AtomicTextStore = IosAtomicTextStore()
actual fun createPlatformBackgroundGuard(): BackgroundGuard = NoOpBackgroundGuard
actual fun createPlatformKeepAwake(): KeepAwake = IosKeepAwake
actual fun createPlatformClock(): PlatformClock = object : PlatformClock {
    override fun nowEpochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
}
actual fun createPlatformLogger(): PlatformLogger = SimpleLogger("iOS")
actual fun platformKeyStorageNote(): String? = null
actual fun platformArtifactStorageDescription(): String = "App sandbox storage"
