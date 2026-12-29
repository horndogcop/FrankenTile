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
    description = "Verifies Android, Desktop, and iosApp/Info.plist version identifiers and commit-count versionCode wiring."

    val canonicalVersion = providers.gradleProperty("frankentile.versionName")
    val resolvedVersionCode = providers.gradleProperty("frankentile.versionCode")
        .map { it.trim().toInt() }
        .orElse(
            providers.exec {
                commandLine("git", "rev-list", "--count", "HEAD")
                isIgnoreExitValue = true
            }.standardOutput.asText.map { out ->
                out.trim().toIntOrNull()?.takeIf { it > 0 } ?: 1
            },
        )
    val infoPlist = layout.projectDirectory.file("iosApp/Info.plist")
    val iosXcodeProj = layout.projectDirectory.file("iosApp/FrankenTile.xcodeproj/project.pbxproj")
    val androidGradle = layout.projectDirectory.file("app-android/build.gradle.kts")
    val desktopGradle = layout.projectDirectory.file("app-desktop/build.gradle.kts")
    inputs.property("canonicalVersion", canonicalVersion)
    inputs.property("resolvedVersionCode", resolvedVersionCode)
    inputs.file(infoPlist)
    inputs.file(iosXcodeProj)
    inputs.file(androidGradle)
    inputs.file(desktopGradle)

    doLast {
        val expectedVersion = canonicalVersion.get().trim()
        if (!Regex("""^\d+\.\d+\.\d+([.-][0-9A-Za-z.-]+)?$""").matches(expectedVersion)) {
            throw GradleException("Invalid frankentile.versionName '$expectedVersion' in gradle.properties.")
        }
        val expectedCode = resolvedVersionCode.get()
        if (expectedCode <= 0) {
            throw GradleException("Resolved versionCode must be > 0, got $expectedCode.")
        }

        val plistText = infoPlist.asFile.readText(Charsets.UTF_8)
        val shortVersionMatch = Regex(
            """<key>CFBundleShortVersionString</key>\s*<string>([^<]+)</string>""",
        ).find(plistText)
            ?: throw GradleException("Could not find CFBundleShortVersionString in iosApp/Info.plist")
        val actualShortVersion = shortVersionMatch.groupValues[1].trim()
        if (actualShortVersion != expectedVersion) {
            throw GradleException(
                "iosApp/Info.plist CFBundleShortVersionString ('$actualShortVersion') does not match " +
                    "frankentile.versionName ('$expectedVersion') in gradle.properties.",
            )
        }

        val bundleVersionMatch = Regex(
            """<key>CFBundleVersion</key>\s*<string>([^<]+)</string>""",
        ).find(plistText)
            ?: throw GradleException("Could not find CFBundleVersion in iosApp/Info.plist")
        val actualBundleVersion = bundleVersionMatch.groupValues[1].trim().toIntOrNull()
            ?: throw GradleException("iosApp/Info.plist CFBundleVersion must be a positive integer.")
        if (actualBundleVersion <= 0) {
            throw GradleException("iosApp/Info.plist CFBundleVersion must be > 0, got $actualBundleVersion.")
        }
        if (!plistText.contains("<key>CFBundleExecutable</key>") ||
            !plistText.contains("<key>CFBundlePackageType</key>")
        ) {
            throw GradleException(
                "iosApp/Info.plist must define CFBundleExecutable and CFBundlePackageType for .app/.ipa packaging.",
            )
        }
        if (!iosXcodeProj.asFile.isFile) {
            throw GradleException("Missing Xcode project at iosApp/FrankenTile.xcodeproj/project.pbxproj.")
        }

        val androidText = androidGradle.asFile.readText(Charsets.UTF_8)
        if (!androidText.contains("gradleProperty(\"frankentile.versionName\")") ||
            !androidText.contains("\"rev-list\", \"--count\", \"HEAD\"")
        ) {
            throw GradleException(
                "app-android/build.gradle.kts must derive versionName from gradle.properties and versionCode from git commit count.",
            )
        }

        val desktopText = desktopGradle.asFile.readText(Charsets.UTF_8)
        if (!desktopText.contains("gradleProperty(\"frankentile.versionName\")")) {
            throw GradleException(
                "app-desktop/build.gradle.kts must derive packageVersion from gradle.properties.",
            )
        }
    }
}
