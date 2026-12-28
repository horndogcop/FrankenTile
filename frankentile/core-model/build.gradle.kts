// SPDX-License-Identifier: Apache-2.0 OR Unlicense

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.frankentile.kmp.library)
    alias(libs.plugins.kotlin.serialization)
}

abstract class GenerateBuildInfoTask : DefaultTask() {
    @get:Input
    abstract val appVersion: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val version = appVersion.get().trim()
        if (!Regex("""^\d+\.\d+\.\d+([.-][0-9A-Za-z.-]+)?$""").matches(version)) {
            throw GradleException("Invalid frankentile.versionName '$version'")
        }
        val outFile = outputDir.file("net/hordeslop/frankentile/core/model/FrankenTileBuildInfo.kt").get().asFile
        outFile.parentFile.mkdirs()
        outFile.writeText(
            """
            // SPDX-License-Identifier: Apache-2.0 OR Unlicense
            package net.hordeslop.frankentile.core.model

            internal object FrankenTileBuildInfo {
                const val APP_VERSION: String = "$version"
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
    }
}

val appVersionProvider = providers.gradleProperty("frankentile.versionName")
val generateBuildInfo = tasks.register<GenerateBuildInfoTask>("generateBuildInfo") {
    appVersion.set(appVersionProvider)
    outputDir.set(layout.buildDirectory.dir("generated/source/frankentileVersion/commonMain/kotlin"))
}

kotlin {
    sourceSets {
        commonMain {
            kotlin.srcDir(generateBuildInfo.flatMap { it.outputDir })
            dependencies {
                api(libs.kotlinx.serialization.json)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
