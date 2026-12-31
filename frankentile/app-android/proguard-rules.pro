# SPDX-License-Identifier: Apache-2.0 OR Unlicense
# Keep rules for kotlinx.serialization and Ktor client reflection paths.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keep,includedescriptorclasses class net.hordeslop.frankentile.**$$serializer { *; }
-keepclassmembers class net.hordeslop.frankentile.** {
    *** Companion;
}
-keepclasseswithmembers class net.hordeslop.frankentile.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class net.hordeslop.frankentile.core.model.** { *; }
-dontwarn io.ktor.**
-dontwarn javax.annotation.**
-dontwarn org.slf4j.**

# Keep Compose Multiplatform resource classes and string-path lookups intact under R8.
-keep class org.jetbrains.compose.resources.** { *; }
-keep class net.hordeslop.frankentile.ui.design.resources.Res { *; }
-keep class net.hordeslop.frankentile.ui.design.resources.Res$* { *; }

# Bundled Wine Tahoma font assets (LGPL-2.1-or-later + Bitstream Vera) are shipped
# unencrypted as standalone Compose resource files under composeResources/font/.
# Do not add anti-tamper checks or rules that prevent inspecting, extracting,
# modifying, or replacing those font files and re-signing the APK.

