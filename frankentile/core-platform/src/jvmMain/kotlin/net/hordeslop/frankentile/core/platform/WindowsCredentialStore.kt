// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

internal fun isWindowsOs(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
    osName.lowercase().contains("win")

internal fun resolveJvmKeyStorageNote(
    isWindows: Boolean,
    windowsStoreAvailable: Boolean,
): String = when {
    isWindows && windowsStoreAvailable ->
        "Stored in Windows Credential Manager for your current Windows account."
    isWindows ->
        "Windows Credential Manager is unavailable. Stored locally in your FrankenTile app data folder without OS encryption."
    else ->
        "Stored locally in your user config folder with owner-only permissions (rw-------), not encrypted by an OS keychain."
}

internal sealed interface CredentialReadResult {
    data class Found(val secret: String) : CredentialReadResult
    data object NotFound : CredentialReadResult
    data object Unavailable : CredentialReadResult
}

internal interface WindowsCredentialBackend {
    val isAvailable: Boolean
    fun read(): CredentialReadResult
    fun write(secret: String): Boolean
    fun delete(): Boolean
}

internal object WindowsCredentialConstants {
    const val TARGET_NAME: String = "FrankenTile/AIHordeApiKey"
    const val USER_NAME: String = "AI Horde"
    const val COMMENT: String = "FrankenTile AI Horde API key"
    const val CRED_TYPE_GENERIC: Int = 1
    const val CRED_PERSIST_LOCAL_MACHINE: Int = 2
    const val ERROR_NOT_FOUND: Int = 1168
    const val MAX_CREDENTIAL_BLOB_BYTES: Int = 5 * 512
}

/** Win32 FILETIME embedded by value inside CREDENTIALW. */
internal class WinFileTime : Structure() {
    @JvmField var dwLowDateTime: Int = 0
    @JvmField var dwHighDateTime: Int = 0

    override fun getFieldOrder(): List<String> = listOf("dwLowDateTime", "dwHighDateTime")
}

/** Win32 CREDENTIALW layout matching wincred.h for CredReadW / CredWriteW. */
internal class WinCredential : Structure {
    @JvmField var Flags: Int = 0
    @JvmField var Type: Int = 0
    @JvmField var TargetName: WString? = null
    @JvmField var Comment: WString? = null
    @JvmField var LastWritten: WinFileTime = WinFileTime()
    @JvmField var CredentialBlobSize: Int = 0
    @JvmField var CredentialBlob: Pointer? = null
    @JvmField var Persist: Int = 0
    @JvmField var AttributeCount: Int = 0
    @JvmField var Attributes: Pointer? = null
    @JvmField var TargetAlias: WString? = null
    @JvmField var UserName: WString? = null

    constructor() : super()

    constructor(pointer: Pointer) : super(pointer) {
        read()
    }

    override fun getFieldOrder(): List<String> = listOf(
        "Flags",
        "Type",
        "TargetName",
        "Comment",
        "LastWritten",
        "CredentialBlobSize",
        "CredentialBlob",
        "Persist",
        "AttributeCount",
        "Attributes",
        "TargetAlias",
        "UserName",
    )
}

internal interface Advapi32CredLib : StdCallLibrary {
    fun CredReadW(
        targetName: WString,
        type: Int,
        flags: Int,
        credential: PointerByReference,
    ): Boolean

    fun CredWriteW(
        credential: WinCredential,
        flags: Int,
    ): Boolean

    fun CredDeleteW(
        targetName: WString,
        type: Int,
        flags: Int,
    ): Boolean

    fun CredFree(buffer: Pointer)
}

/**
 * Windows Credential Manager backend using advapi32.dll generic credentials
 * with CRED_PERSIST_LOCAL_MACHINE (encrypted for the current user logon session
 * with no elevation and no password prompt).
 */
internal class JnaWindowsCredentialBackend(
    private val targetName: String = WindowsCredentialConstants.TARGET_NAME,
) : WindowsCredentialBackend {
    private val library: Advapi32CredLib? by lazy {
        if (!isWindowsOs()) return@lazy null
        runCatching {
            Native.load("advapi32", Advapi32CredLib::class.java)
        }.getOrNull()
    }

    override val isAvailable: Boolean
        get() = library != null

    override fun read(): CredentialReadResult {
        val lib = library ?: return CredentialReadResult.Unavailable
        return try {
            val credRef = PointerByReference()
            val ok = lib.CredReadW(
                targetName = WString(targetName),
                type = WindowsCredentialConstants.CRED_TYPE_GENERIC,
                flags = 0,
                credential = credRef,
            )
            if (!ok) {
                return if (Native.getLastError() == WindowsCredentialConstants.ERROR_NOT_FOUND) {
                    CredentialReadResult.NotFound
                } else {
                    CredentialReadResult.Unavailable
                }
            }
            val ptr = credRef.value ?: return CredentialReadResult.NotFound
            try {
                val cred = WinCredential(ptr)
                val blobSize = cred.CredentialBlobSize
                val blobPtr = cred.CredentialBlob
                if (blobSize <= 0 || blobPtr == null) {
                    CredentialReadResult.NotFound
                } else {
                    val bytes = blobPtr.getByteArray(0, blobSize)
                    try {
                        val decoded = String(bytes, Charsets.UTF_16LE).trim()
                        if (decoded.isEmpty()) {
                            CredentialReadResult.NotFound
                        } else {
                            CredentialReadResult.Found(decoded)
                        }
                    } finally {
                        bytes.fill(0)
                    }
                }
            } finally {
                lib.CredFree(ptr)
            }
        } catch (_: Throwable) {
            CredentialReadResult.Unavailable
        }
    }

    override fun write(secret: String): Boolean {
        val lib = library ?: return false
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) return delete()
        val secretBytes = trimmed.toByteArray(Charsets.UTF_16LE)
        if (secretBytes.isEmpty() || secretBytes.size > WindowsCredentialConstants.MAX_CREDENTIAL_BLOB_BYTES) {
            secretBytes.fill(0)
            return false
        }
        val blobMemory = Memory(secretBytes.size.toLong())
        return try {
            blobMemory.write(0, secretBytes, 0, secretBytes.size)
            val target = WString(targetName)
            val comment = WString(WindowsCredentialConstants.COMMENT)
            val userName = WString(WindowsCredentialConstants.USER_NAME)
            val cred = WinCredential().apply {
                Flags = 0
                Type = WindowsCredentialConstants.CRED_TYPE_GENERIC
                TargetName = target
                Comment = comment
                CredentialBlobSize = secretBytes.size
                CredentialBlob = blobMemory
                Persist = WindowsCredentialConstants.CRED_PERSIST_LOCAL_MACHINE
                AttributeCount = 0
                Attributes = null
                TargetAlias = null
                UserName = userName
            }
            lib.CredWriteW(cred, 0)
        } catch (_: Throwable) {
            false
        } finally {
            secretBytes.fill(0)
            blobMemory.clear()
        }
    }

    override fun delete(): Boolean {
        val lib = library ?: return false
        return try {
            val ok = lib.CredDeleteW(
                targetName = WString(targetName),
                type = WindowsCredentialConstants.CRED_TYPE_GENERIC,
                flags = 0,
            )
            ok || Native.getLastError() == WindowsCredentialConstants.ERROR_NOT_FOUND
        } catch (_: Throwable) {
            false
        }
    }
}
