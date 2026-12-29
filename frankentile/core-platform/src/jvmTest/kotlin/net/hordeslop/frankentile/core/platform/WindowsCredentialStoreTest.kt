// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import com.sun.jna.Native
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowsCredentialStoreTest {
    private class FakeWindowsCredentialBackend(
        override var isAvailable: Boolean = true,
        var failWrites: Boolean = false,
        var unavailableReads: Boolean = false,
    ) : WindowsCredentialBackend {
        var storedSecret: String? = null
        var writeCount: Int = 0
        var deleteCount: Int = 0

        override fun read(): CredentialReadResult {
            if (!isAvailable || unavailableReads) return CredentialReadResult.Unavailable
            val current = storedSecret ?: return CredentialReadResult.NotFound
            return CredentialReadResult.Found(current)
        }

        override fun write(secret: String): Boolean {
            writeCount++
            if (!isAvailable || failWrites) return false
            storedSecret = secret
            return true
        }

        override fun delete(): Boolean {
            deleteCount++
            if (!isAvailable) return false
            storedSecret = null
            return true
        }
    }

    @Test
    fun roundTripsCredentialLifecycleAndRemovesLegacyFileOnWrite() = runTest {
        val tempDir = Files.createTempDirectory("ft-wincred-lifecycle")
        try {
            val legacyFile = tempDir.resolve("api.key")
            Files.writeString(legacyFile, "stale-plaintext-key", Charsets.UTF_8)
            val backend = FakeWindowsCredentialBackend()
            val fallbackEvents = mutableListOf<Boolean>()
            val store = JvmSecureKeyStore(
                keyFile = legacyFile,
                credentialBackend = backend,
                onFallbackStateChanged = { fallbackEvents += it },
            )

            store.writeApiKey("  my-horde-key  ")
            assertEquals("my-horde-key", backend.storedSecret)
            assertFalse(Files.exists(legacyFile), "Plaintext api.key must be removed after protected write")
            assertEquals("my-horde-key", store.readApiKey())
            assertEquals(false, fallbackEvents.last())

            store.clearApiKey()
            assertNull(backend.storedSecret)
            assertEquals(1, backend.deleteCount)
            assertNull(store.readApiKey())
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun migratesLegacyPlaintextFileOnFirstReadAndDeletesOnlyAfterProtectedWriteSucceeds() = runTest {
        val tempDir = Files.createTempDirectory("ft-wincred-migrate")
        try {
            val legacyFile = tempDir.resolve("api.key")
            Files.writeString(legacyFile, "  legacy-secret-123  ", Charsets.UTF_8)

            // Failed write must preserve legacy plaintext file so no key is lost.
            val failingBackend = FakeWindowsCredentialBackend(failWrites = true)
            val fallbackEvents = mutableListOf<Boolean>()
            val failingStore = JvmSecureKeyStore(
                keyFile = legacyFile,
                credentialBackend = failingBackend,
                onFallbackStateChanged = { fallbackEvents += it },
            )
            assertEquals("legacy-secret-123", failingStore.readApiKey())
            assertTrue(Files.exists(legacyFile), "Plaintext file must remain when protected write fails")
            assertEquals(true, fallbackEvents.last())

            // Successful write migrates and removes legacy plaintext file.
            val workingBackend = FakeWindowsCredentialBackend()
            val workingStore = JvmSecureKeyStore(
                keyFile = legacyFile,
                credentialBackend = workingBackend,
                onFallbackStateChanged = { fallbackEvents += it },
            )
            assertEquals("legacy-secret-123", workingStore.readApiKey())
            assertEquals("legacy-secret-123", workingBackend.storedSecret)
            assertEquals(1, workingBackend.writeCount)
            assertFalse(Files.exists(legacyFile), "Plaintext file must be deleted after migration succeeds")
            assertEquals(false, fallbackEvents.last())
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun fallsBackToLocalFileWhenWindowsStoreUnavailableAndWritingBlankClearsBoth() = runTest {
        val tempDir = Files.createTempDirectory("ft-wincred-fallback")
        try {
            val keyFile = tempDir.resolve("api.key")
            val backend = FakeWindowsCredentialBackend(isAvailable = false)
            val fallbackEvents = mutableListOf<Boolean>()
            val store = JvmSecureKeyStore(
                keyFile = keyFile,
                credentialBackend = backend,
                onFallbackStateChanged = { fallbackEvents += it },
            )

            store.writeApiKey("fallback-key")
            assertTrue(Files.exists(keyFile))
            assertEquals("fallback-key", store.readApiKey())
            assertTrue(fallbackEvents.all { it })

            store.writeApiKey("   ")
            assertFalse(Files.exists(keyFile))
            assertNull(store.readApiKey())
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun removesMatchingLeftoverLegacyFileWhenProtectedCredentialAlreadyExists() = runTest {
        val tempDir = Files.createTempDirectory("ft-wincred-dedup")
        try {
            val legacyFile = tempDir.resolve("api.key")
            Files.writeString(legacyFile, "same-key", Charsets.UTF_8)
            val backend = FakeWindowsCredentialBackend().apply { storedSecret = "same-key" }
            val store = JvmSecureKeyStore(keyFile = legacyFile, credentialBackend = backend)

            assertEquals("same-key", store.readApiKey())
            assertFalse(Files.exists(legacyFile))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun keyStorageNotesAndCredentialStructLayoutMatchExpectations() {
        val winActive = resolveJvmKeyStorageNote(isWindows = true, windowsStoreAvailable = true)
        val winFallback = resolveJvmKeyStorageNote(isWindows = true, windowsStoreAvailable = false)
        val posix = resolveJvmKeyStorageNote(isWindows = false, windowsStoreAvailable = false)

        assertTrue(winActive.contains("Windows Credential Manager"))
        assertTrue(winFallback.contains("unavailable"))
        assertTrue(posix.contains("rw-------"))
        assertTrue(isWindowsOs("Windows 11"))
        assertFalse(isWindowsOs("Linux"))

        // Verify Win32 CREDENTIALW struct layout matches wincred.h on 64-bit ABIs.
        val expectedSize = if (Native.POINTER_SIZE == 8) 80 else 52
        assertEquals(expectedSize, WinCredential().size())
        assertEquals(8, WinFileTime().size())
    }
}
