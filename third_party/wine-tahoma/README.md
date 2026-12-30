# Wine Tahoma (Third-Party Bundled Font)

This directory isolates the licensing, copyright notices, provenance metadata, and **Corresponding Source** for the bundled **Wine Tahoma** font files used by FrankenTile's Classic Win32 visual style.

> **Important:** Unlike FrankenTile's own source code (`Apache-2.0 OR Unlicense`), these font files are **NOT** dedicated to the public domain under The Unlicense and are **NOT** licensed under Apache-2.0.

## Upstream Source & Pinned Revision

- **Repository:** `https://gitlab.winehq.org/wine/wine`
- **Tag:** `wine-11.0`
- **Commit:** `db11d0fe6a169c457e23d007e20404643d067aa8`
- **Upstream Paths:** `fonts/tahoma.ttf`, `fonts/tahomabd.ttf`, `fonts/tahoma.sfd`, `fonts/tahomabd.sfd`, `COPYING.LIB`

## Bundled Binaries & Corresponding Source

| File | Location | Role | Size (bytes) | SHA-256 |
| --- | --- | --- | ---: | --- |
| `wine_tahoma_regular.ttf` | `frankentile/ui-design-system/src/commonMain/composeResources/font/` | Regular (`WineTahoma`, strikes: 8, 9, 10, 11, 12, 13, 15, 16 ppem) | 143884 | `90f1abad4da0ce03da5d2277ee75a9600ce812d37c90eab76e0838ffa7937e55` |
| `wine_tahoma_bold.ttf` | `frankentile/ui-design-system/src/commonMain/composeResources/font/` | Bold (`WineTahomaBold`, strikes: 9, 10, 11, 12, 13, 15, 16 ppem) | 137836 | `508a2acc88cd6abdd399ae79c9965db43fba75a46bb115117b55d2be2272d889` |
| `tahoma.sfd` | `third_party/wine-tahoma/source/` | Corresponding Source (FontForge SFD) | 649240 | `0c1a3182a3a6b3d444113421121cbacf87322111aff245ee616109bd47479710` |
| `tahomabd.sfd` | `third_party/wine-tahoma/source/` | Corresponding Source (FontForge SFD) | 621648 | `90e42b98fc092034e6485a7f8f811195ca2ca148b6704e5d2df56a4c97dfca49` |
| `LICENSE-LGPL-2.1` | `third_party/wine-tahoma/` | GNU LGPL v2.1 (`wine-11.0/COPYING.LIB`) | 26434 | `e237fa56668030e928551ddd60f05df5fe957f75eab874bbd017e085ed722e7c` |
| `LICENSE-BITSTREAM-VERA` | `third_party/wine-tahoma/` | Bitstream Vera Font License (SPDX `Bitstream-Vera`) | 2318 | `5b3b4d3cef4029bda987a71f4bfb6087e40c5e91a2cb853fe7f6ccb78d9d8e38` |

## Copyright Notices

From `wine-11.0/fonts/tahoma.sfd` and `tahomabd.sfd`:

> Copyright (c) 2004 Larry Snyder, Based on Bitstream Vera Sans Copyright (c) 2003 by Bitstream, Inc. Font renamed in accordance with former's license. Please do not contact Bitstream Inc. for any reason regarding this font.

## Applicable Licenses

1. **GNU Lesser General Public License, Version 2.1 or later (`LGPL-2.1-or-later`)** — see [`LICENSE-LGPL-2.1`](LICENSE-LGPL-2.1).
2. **Bitstream Vera Font License** — see [`LICENSE-BITSTREAM-VERA`](LICENSE-BITSTREAM-VERA).

Key compliance terms:
- **Combined distribution notice:** FrankenTile source code remains `Apache-2.0 OR Unlicense`. Distributed binary packages (APK, Desktop, Wasm, iOS) that bundle these `.ttf` assets are subject to `LGPL-2.1-or-later` and the Bitstream Vera Font License with respect to the font files.
- **No standalone resale:** Under the Bitstream Vera Font License, these fonts may be bundled/sold as part of a larger software package, **but may never be sold by themselves**.
- **Rename rule for modifications:** Any modified version of these fonts must remain free of the words `"Bitstream"` and `"Vera"` in its font names. (Wine uses `WineTahoma` / `WineTahomaBold`.)
- **Replaceability & no anti-reverse-engineering blocks:** The `.ttf` files are shipped unencrypted as standalone Compose Multiplatform resource files. Nothing in FrankenTile's license, build configuration, or terms prohibits inspecting, modifying, replacing these font files, or reverse-engineering/re-signing distributed binaries to swap or debug them.

## Rebuilding from Corresponding Source

In upstream Wine (`fonts/Makefile.in` at `wine-11.0`), `.sfd` files are compiled to `.ttf` with FontForge:

```sh
fontforge -lang=ff -c 'Open($1); Generate($2, "", 0x800)' third_party/wine-tahoma/source/tahoma.sfd wine_tahoma_regular.ttf
fontforge -lang=ff -c 'Open($1); Generate($2, "", 0x800)' third_party/wine-tahoma/source/tahomabd.sfd wine_tahoma_bold.ttf
```

To replace the bundled fonts in FrankenTile, overwrite:
- `frankentile/ui-design-system/src/commonMain/composeResources/font/wine_tahoma_regular.ttf`
- `frankentile/ui-design-system/src/commonMain/composeResources/font/wine_tahoma_bold.ttf`

and rebuild (and self-sign on Android/iOS as applicable).
