// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidManifestAndRulesTest {

    private fun resolveAppAndroidFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app-android", relativePath),
            File("frankentile/app-android", relativePath),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativePath from ${File("").absolutePath}")
    }

    private fun parseXml(relativePath: String) =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(resolveAppAndroidFile(relativePath)).apply {
            documentElement.normalize()
        }

    private fun elements(parent: Element, tagName: String): List<Element> {
        val nodes = parent.getElementsByTagName(tagName)
        return buildList(nodes.length) {
            for (i in 0 until nodes.length) {
                val item = nodes.item(i)
                if (item is Element) add(item)
            }
        }
    }

    @Test
    fun androidManifestDeclaresFileProviderBackupRulesAndPermissions() {
        val doc = parseXml("src/main/AndroidManifest.xml")
        val root = doc.documentElement
        assertEquals("manifest", root.tagName)

        val permissions = elements(root, "uses-permission")
            .mapNotNull { it.getAttribute("android:name").takeIf(String::isNotBlank) }
            .toSet()
        assertTrue("android.permission.INTERNET" in permissions)
        assertTrue("android.permission.POST_NOTIFICATIONS" in permissions)
        assertTrue("android.permission.FOREGROUND_SERVICE" in permissions)
        assertTrue("android.permission.FOREGROUND_SERVICE_DATA_SYNC" in permissions)

        val app = elements(root, "application").single()
        assertEquals("true", app.getAttribute("android:allowBackup"))
        assertEquals("@xml/data_extraction_rules", app.getAttribute("android:dataExtractionRules"))
        assertEquals("@xml/backup_rules", app.getAttribute("android:fullBackupContent"))

        val mainActivity = elements(app, "activity")
            .single { it.getAttribute("android:name") == ".MainActivity" }
        assertEquals("true", mainActivity.getAttribute("android:exported"))
        val actions = elements(mainActivity, "action").map { it.getAttribute("android:name") }.toSet()
        assertTrue("android.intent.action.MAIN" in actions)
        assertTrue("android.intent.action.SEND" in actions)

        val fileProvider = elements(app, "provider")
            .single { it.getAttribute("android:name") == "androidx.core.content.FileProvider" }
        assertEquals("\${applicationId}.fileprovider", fileProvider.getAttribute("android:authorities"))
        assertEquals("false", fileProvider.getAttribute("android:exported"))
        assertEquals("true", fileProvider.getAttribute("android:grantUriPermissions"))

        val pathsMeta = elements(fileProvider, "meta-data")
            .single { it.getAttribute("android:name") == "android.support.FILE_PROVIDER_PATHS" }
        assertEquals("@xml/frankentile_file_paths", pathsMeta.getAttribute("android:resource"))

        val service = elements(app, "service")
            .single { it.getAttribute("android:name") == "net.hordeslop.frankentile.core.platform.UpscaleForegroundService" }
        assertEquals("false", service.getAttribute("android:exported"))
        assertEquals("dataSync", service.getAttribute("android:foregroundServiceType"))
    }

    @Test
    fun fileProviderPathsExposesViewerCacheDirectoryOnly() {
        val doc = parseXml("src/main/res/xml/frankentile_file_paths.xml")
        val root = doc.documentElement
        assertEquals("paths", root.tagName)

        val cachePaths = elements(root, "cache-path")
        assertEquals(1, cachePaths.size)
        assertEquals("viewer_images", cachePaths.single().getAttribute("name"))
        assertEquals("viewer/", cachePaths.single().getAttribute("path"))
    }

    @Test
    fun backupAndDataExtractionRulesExcludeSecurePrefsAndBlobCache() {
        val backupDoc = parseXml("src/main/res/xml/backup_rules.xml")
        val backupExcludes = elements(backupDoc.documentElement, "exclude")
            .map { it.getAttribute("domain") to it.getAttribute("path") }
            .toSet()
        assertTrue(("sharedpref" to "frankentile_secure_prefs.xml") in backupExcludes)
        assertTrue(("file" to "frankentile/blobs/") in backupExcludes)

        val extractionDoc = parseXml("src/main/res/xml/data_extraction_rules.xml")
        val cloudBackup = elements(extractionDoc.documentElement, "cloud-backup").single()
        val deviceTransfer = elements(extractionDoc.documentElement, "device-transfer").single()

        for (section in listOf(cloudBackup, deviceTransfer)) {
            val excludes = elements(section, "exclude")
                .map { it.getAttribute("domain") to it.getAttribute("path") }
                .toSet()
            assertTrue(("sharedpref" to "frankentile_secure_prefs.xml") in excludes)
            assertTrue(("file" to "frankentile/blobs/") in excludes)
        }
    }
}
