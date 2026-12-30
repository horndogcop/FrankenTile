// SPDX-License-Identifier: Apache-2.0 OR Unlicense

plugins {
    alias(libs.plugins.frankentile.compose.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.coreModel)
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            api(libs.compose.material.icons.extended)
            implementation(libs.calf.ui)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "net.hordeslop.frankentile.ui.design.resources"
}

