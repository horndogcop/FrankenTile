# FrankenTile

**FrankenTile** (`net.hordeslop.frankentile`) is a 100% client-side, open-source tiled image upscaler for [AI Horde](https://aihorde.net).

It breaks large images into overlapping tiles, upscales them remotely using **Alchemist** or **img2img (`i2i`)**, and stitches the results back together with premultiplied-alpha feathered overlap blending and source-anchored linear-RGB color matching — across **Android, iOS *(best-effort)*, Desktop (JVM), and Web (Wasm)**.

## Highlights

- **Zero backend servers, zero telemetry** — traffic goes strictly between your device and AI Horde.
- **Kudos-safe workflow** — pre-flight `dry_run` cost estimates, single-tile test mode, crash-resumable checkpoints, and separate **Pause** (keep active Horde tasks alive) and **Cancel** (`DELETE` active tasks) controls.
- **Clean seams** — premultiplied-alpha feathering (`Cosine`, `Smoothstep`, `Linear`), edge padding, optional transparent-pixel RGB stripping, source-anchored linear-RGB color matching, and offline re-stitching at zero kudos cost.
- **Multiple formats** — upload as `WebP`, `PNG`, or `JPEG`; export as `Match Source`, `WebP`, `PNG`, or `JPEG`.
- **Built-in local benchmark samples** — deterministic procedural test images (pixel art sprite, diagonal lines & micro-text, botanical foliage, portrait alpha cutout, and seam test grid) generated locally with zero downloads or kudos until you submit a job.
- **Customizable Material 3 theming** — Modern mode supports 10 palette variants (Default Teal through Expressive, Vibrant, Rainbow, and Monochrome), 4 contrast levels (Reduced to High), curated or custom hex seed colors, and Android 12+ Material You dynamic color, alongside the Classic Win32 workstation style.

## Documentation

- [Development Guide](docs/DEVELOPMENT.md) — repository layout, modules, toolchain baseline, CI, and roadmap status.
- [Contributing](docs/CONTRIBUTING.md) — licensing rules, commit message policy, and workflow.
- [Working Notes](docs/NOTES.md) — verified AI Horde v2 behavior and platform constraints.

## Links

- Web target (GitHub Pages): `https://horndogcop.github.io/FrankenTile/`
- Source: `https://github.com/horndogcop/FrankenTile`

## License

FrankenTile source code is dual-licensed under your choice of [Apache-2.0](LICENSE-APACHE) or [Unlicense](LICENSE-UNLICENSE).

Bundled **Wine Tahoma** font assets used by the Classic Win32 visual style (`wine_tahoma_regular.ttf` / `wine_tahoma_bold.ttf`, sourced from Wine `wine-11.0`) are **not** Apache-2.0 or Unlicense: they are licensed under **GNU LGPL v2.1 or later (`LGPL-2.1-or-later`)** and the **Bitstream Vera Font License**. Distributed binaries (including Android APKs) containing these fonts carry those obligations for the font assets. See [NOTICE](NOTICE) and [`third_party/wine-tahoma/`](third_party/wine-tahoma/) for full license texts, Corresponding Source (`.sfd` files), and replacement notes.

