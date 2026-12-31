// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.shell

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import net.hordeslop.frankentile.core.model.ExportConfig
import net.hordeslop.frankentile.core.model.ImageMetadata
import net.hordeslop.frankentile.core.model.UploadFormat
import net.hordeslop.frankentile.core.platform.AtomicTextStore
import net.hordeslop.frankentile.core.platform.BlobStorage
import net.hordeslop.frankentile.core.platform.ClipboardBridge
import net.hordeslop.frankentile.core.platform.EncodedImage
import net.hordeslop.frankentile.core.platform.FileBridge
import net.hordeslop.frankentile.core.platform.ImageCodec
import net.hordeslop.frankentile.core.platform.PlatformLogger
import net.hordeslop.frankentile.core.platform.RawPixelImage
import net.hordeslop.frankentile.core.platform.SecureKeyStore
import net.hordeslop.frankentile.core.testing.FakeAtomicTextStore
import net.hordeslop.frankentile.core.testing.FakeBackgroundGuard
import net.hordeslop.frankentile.core.testing.FakeBlobStorage
import net.hordeslop.frankentile.core.testing.FakeClock
import net.hordeslop.frankentile.core.testing.FakeKeepAwake
import net.hordeslop.frankentile.core.testing.FakeSecureKeyStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SettingsAndKeyControllerTest {

    private class RecordingLogger : PlatformLogger {
        val warnings = mutableListOf<Pair<String, String>>()
        override fun debug(tag: String, message: String) = Unit
        override fun warn(tag: String, message: String) {
            warnings += tag to message
        }
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private class FailingTotalBytesBlobStorage(
        private val failure: Throwable,
    ) : BlobStorage by FakeBlobStorage() {
        override suspend fun totalBytes(): Long = throw failure
    }

    private class FailingReadKeyStore(
        private val failure: Throwable,
    ) : SecureKeyStore by FakeSecureKeyStore() {
        override suspend fun readApiKey(): String? = throw failure
    }

    private class FailingWriteTextStore(
        private val failure: Throwable,
    ) : AtomicTextStore by FakeAtomicTextStore() {
        override suspend fun write(name: String, content: String) {
            throw failure
        }
    }

    private class NoOpImageCodec : ImageCodec {
        override suspend fun decodeMetadata(bytes: ByteArray, fileName: String?): ImageMetadata =
            error("Not used in SettingsAndKeyControllerTest")
        override suspend fun decodeRgba(bytes: ByteArray): RawPixelImage =
            error("Not used in SettingsAndKeyControllerTest")
        override suspend fun encode(image: RawPixelImage, format: UploadFormat, quality: Int): ByteArray =
            error("Not used in SettingsAndKeyControllerTest")
        override suspend fun encodeExport(
            image: RawPixelImage,
            config: ExportConfig,
            sourceFormat: UploadFormat,
        ): EncodedImage = error("Not used in SettingsAndKeyControllerTest")
    }

    private class NoOpFileBridge : FileBridge {
        override suspend fun saveImage(bytes: ByteArray, suggestedName: String, mimeType: String): Result<String> =
            Result.failure(UnsupportedOperationException("Not used"))
        override suspend fun shareImage(bytes: ByteArray, suggestedName: String, mimeType: String): Result<Unit> =
            Result.failure(UnsupportedOperationException("Not used"))
        override suspend fun openImage(bytes: ByteArray, suggestedName: String, mimeType: String): Result<Unit> =
            Result.failure(UnsupportedOperationException("Not used"))
    }

    private class NoOpClipboardBridge : ClipboardBridge {
        override suspend fun readImage(): ByteArray? = null
        override suspend fun writeImage(bytes: ByteArray, mimeType: String): Boolean = false
    }

    private fun createContainer(
        secureKeyStore: SecureKeyStore = FakeSecureKeyStore(),
        blobStorage: BlobStorage = FakeBlobStorage(),
        atomicTextStore: AtomicTextStore = FakeAtomicTextStore(),
        logger: PlatformLogger = RecordingLogger(),
    ): AppContainer {
        val engine = MockEngine {
            respond(
                content = """{"username":"TestUser","kudos":12.5,"concurrency":1}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        return AppContainer(
            imageCodec = NoOpImageCodec(),
            fileBridge = NoOpFileBridge(),
            clipboardBridge = NoOpClipboardBridge(),
            secureKeyStore = secureKeyStore,
            blobStorage = blobStorage,
            atomicTextStore = atomicTextStore,
            backgroundGuard = FakeBackgroundGuard(),
            keepAwake = FakeKeepAwake(),
            clock = FakeClock(),
            logger = logger,
            httpClient = HttpClient(engine),
        )
    }

    @Test
    fun initializeCompletesWithZeroCacheBytesWhenArtifactCacheScanThrows() = runTest {
        val logger = RecordingLogger()
        val container = createContainer(
            blobStorage = FailingTotalBytesBlobStorage(
                IllegalStateException("InvalidStateError: The database connection is closing."),
            ),
            logger = logger,
        )
        val controller = AppController(container = container, scope = this)
        controller.cacheBytes = 42L

        controller.initialize()

        assertEquals(0L, controller.cacheBytes)
        assertTrue(
            logger.warnings.any { (tag, msg) -> tag == "Cache" && msg.contains("InvalidStateError") },
            "Expected cache scan warning, got: ${logger.warnings}",
        )
    }

    @Test
    fun initializeCompletesWithEmptyKeyStateWhenSecureKeyReadThrows() = runTest {
        val logger = RecordingLogger()
        val container = createContainer(
            secureKeyStore = FailingReadKeyStore(
                IllegalStateException("localStorage read blocked"),
            ),
            logger = logger,
        )
        val controller = AppController(container = container, scope = this)
        controller.storedApiKey = "stale-key"
        controller.hasStoredApiKey = true

        controller.initialize()

        assertEquals("", controller.storedApiKey)
        assertFalse(controller.hasStoredApiKey)
        assertEquals(0L, controller.cacheBytes)
        assertTrue(
            logger.warnings.any { (tag, msg) -> tag == "SettingsInit" && msg.contains("stored API key") },
            "Expected API key read warning, got: ${logger.warnings}",
        )
    }

    @Test
    fun initializeCompletesWhenSettingsWriteThrowsWithSavedApiKey() = runTest {
        val logger = RecordingLogger()
        val container = createContainer(
            secureKeyStore = FakeSecureKeyStore(storedKey = "saved-key-123"),
            atomicTextStore = FailingWriteTextStore(
                IllegalStateException("localStorage write failed (quota exceeded or storage blocked)."),
            ),
            logger = logger,
        )
        val controller = AppController(container = container, scope = this)

        controller.initialize()

        assertEquals("saved-key-123", controller.storedApiKey)
        assertTrue(controller.hasStoredApiKey)
        assertNotNull(controller.settingsQuota)
        assertEquals("TestUser", controller.settingsQuota?.username)
        assertTrue(
            logger.warnings.any { (tag, msg) -> tag == "SettingsInit" && msg.contains("interaction flag") },
            "Expected API key interaction persistence warning, got: ${logger.warnings}",
        )
    }
}
