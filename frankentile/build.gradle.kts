// SPDX-License-Identifier: Apache-2.0 OR Unlicense

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.frankentile.kmp.library) apply false
    alias(libs.plugins.frankentile.compose.library) apply false
}

tasks.register("checkLicenseHeaders") {
    group = "verification"
    description = "Verifies SPDX dual-license headers across Kotlin, Gradle, and Swift source files."

    val projectDirPath = layout.projectDirectory.asFile
    doLast {
        val expectedHeader = "SPDX-License-Identifier: Apache-2.0 OR Unlicense"
        val extensions = setOf("kt", "kts", "swift")
        val excludedDirs = setOf(".git", ".gradle", "build", "node_modules", "dist", ".aistudio")

        val violations = projectDirPath.walkTopDown()
            .onEnter { dir -> dir.name !in excludedDirs }
            .filter { file -> file.isFile && file.extension in extensions }
            .filter { file ->
                val head = file.useLines { lines -> lines.take(5).joinToString("\n") }
                !head.contains(expectedHeader)
            }
            .map { file -> file.relativeTo(projectDirPath).path }
            .sorted()
            .toList()

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Missing '$expectedHeader' header in:\n" + violations.joinToString("\n") { "  - $it" },
            )
        }
    }
}

tasks.register("checkVersionSync") {
    group = "verification"
    description = "Verifies iosApp/Info.plist CFBundleShortVersionString matches frankentile.versionName."

    val canonicalVersion = providers.gradleProperty("frankentile.versionName")
    val infoPlist = layout.projectDirectory.file("iosApp/Info.plist")
    inputs.property("canonicalVersion", canonicalVersion)
    inputs.file(infoPlist)

    doLast {
        val expected = canonicalVersion.get().trim()
        val plistText = infoPlist.asFile.readText(Charsets.UTF_8)
        val match = Regex(
            """<key>CFBundleShortVersionString</key>\s*<string>([^<]+)</string>""",
        ).find(plistText)
            ?: throw GradleException("Could not find CFBundleShortVersionString in iosApp/Info.plist")
        val actual = match.groupValues[1].trim()
        if (actual != expected) {
            throw GradleException(
                "iosApp/Info.plist CFBundleShortVersionString ('$actual') does not match " +
                    "frankentile.versionName ('$expected') in gradle.properties.",
            )
        }
    }
}
