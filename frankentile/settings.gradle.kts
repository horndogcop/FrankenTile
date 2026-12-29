// SPDX-License-Identifier: Apache-2.0 OR Unlicense

rootProject.name = "FrankenTile"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/horndogcop/resamplers")
            credentials {
                username = providers.gradleProperty("gpr.user")
                    .orElse(providers.environmentVariable("GITHUB_ACTOR"))
                    .orNull
                password = providers.gradleProperty("gpr.key")
                    .orElse(providers.environmentVariable("GITHUB_TOKEN"))
                    .orNull
            }
            mavenContent {
                includeGroup("net.hordeslop")
            }
        }
    }
}

// Core & Support Modules
include(":core-model")
include(":core-platform")
include(":core-imaging")
include(":core-horde")
include(":core-persistence")
include(":core-orchestrator")
include(":core-testing")

// UI & Feature Modules
include(":ui-design-system")
include(":feature-editor")
include(":feature-history")
include(":feature-settings")
include(":ui-shell")

// Platform Targets
include(":composeApp")
include(":app-android")
include(":app-desktop")
include(":app-wasm")
