// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.core.platform

actual fun createPlatformFullscreenController(): FullscreenController = UnsupportedFullscreenController()
