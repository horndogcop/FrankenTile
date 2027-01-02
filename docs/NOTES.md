# FrankenTile Working Notes

## References

- Repository: `https://github.com/horndogcop/FrankenTile`
- Wasm Pages target: `https://horndogcop.github.io/FrankenTile/`

## Verified AI Horde v2 Facts (December 2026)

1. **Rate-limit headers (CORS-exposed via `access-control-expose-headers`)**
   - Verified via live anonymous `dry_run: true` POST to `https://aihorde.net/api/v2/generate/async`:
     - `X-RateLimit-Reset` is **Unix epoch seconds** (e.g., `1798178209`).
     - `Retry-After` is **delta seconds** (e.g., `1`), present even on `200 OK`.
     - `X-RateLimit-Limit` / `X-RateLimit-Remaining` returned `2` / `1` on anonymous `POST`.
     - Response body includes `resolved` + `kudos`.
2. **Alchemist (`POST /api/v2/interrogate/async`) — verified against `Haidra-Org/ai-horde` source**
   - Model/operation name goes directly in `forms[i].name` (`ModelInterrogationFormStable`).
   - `source_image` accepts **raw base64 (no `data:image/...;base64,` prefix)** or public URL via `ensure_source_image_uploaded(..., force_r2=True)`.
   - Server limits: `MAX_SOURCE_IMAGE_PIXELS = 3072 * 3072`, max `255` `512×512` tiles, waiting queue cap `concurrency * 10`.
   - Server re-encodes **all** uploaded source images (URL or base64, Alchemist or `i2i`) to **R2 WebP `quality=50`**.
   - Transparent-pixel RGB stripping is **recommended ON** by default to prevent lossy WebP color bleed at transparent edges.
   - `InterrogationStatus.state` values: `waiting`, `processing`, `done`, `cancelled`, `faulted`, `partial`.
   - Async TTL is **20 minutes**; `DELETE` returns already-completed partial results.
3. **`i2i` (`POST /api/v2/generate/async`)**
   - Max **input** per tile: `2048 × 2048`.
   - Max **output** per request after inline `post_processing` upscalers: `4096 × 4096` (without inline upscaler, output matches input).
   - Accepts raw `WebP`, `PNG`, or `JPEG` base64 (no data-URL prefix).
4. **Account status (`GET /api/v2/find_user`)**
   - Supports `X-Fields` header (e.g., `username,kudos,concurrency,active_generations`).
   - Invalid API keys return `HTTP 404` with `rc = "UserNotFound"` (mapped alongside `InvalidAPIKey` to `InvalidApiKey`).
   - `active_generations` lists **directly owned** requests only; shared-key requests expose aggregate counts only via `GET /api/v2/sharedkeys/{id}`.
5. **Dual-pass Alchemist → `i2i` automatic re-split (#151)**
   - When Pass-1 remote Alchemist output exceeds Pass-2 `i2i` limits (`AppSettings.MAX_I2I_INPUT_DIMENSION`, optional `maxWorkerI2iDimension`, or `MAX_I2I_OUTPUT_DIMENSION`), the orchestrator merges Pass-1 tiles (or reuses the full-source Pass-1 output), reconciles `RESIZE_BEFORE_I2I` (or safe `SERVER_LATENT_RESIZE`), applies Unsharp Mask once, caches the merged canvas under `pass2_merged` (`JobRecord.pass2SourceBlobKey`), persists a re-split `pass2Plan` with fresh checkpoints, and runs Pass 2 within capped tile sizes (`computePass2MaxTileSize`, floored to ×64).
   - Direct `PreUpscalePipeline.prepareForI2i` and `DefaultTilePlanner.plan` validations still enforce the 2048 px ceiling so standalone callers keep rejecting oversized direct uploads.
   - Resume reloads `pass2SourceBlobKey` directly with zero extra Alchemist submissions; `clearPreUpscaleCache(jobId, null)` deletes the merged blob and resets `pass2Plan`/`pass2SourceBlobKey`. `JobStitchingHelper` resizes stitched Pass-2 output back to `record.plan.outputWidth × outputHeight` when `I2I_AT_NATIVE_THEN_RESIZE` (or fallback `1.0×` scale) is used.
   - `KtorHordeClient.fetchWorkerMaxI2iDimension` queries `GET /api/v2/workers?type=image` (cached via `modelCacheTtlMs`) to tighten Pass-2 caps from active online `img2img` worker `max_pixels`, and `PreUpscalePipeline.planPass2DryRunPreview` + `JobAndHistoryCoordinator.estimateCost` preview re-split tile counts, dimensions, and total kudos before execution (`DryRunEstimate`).

## Platform Notes

- **iOS**: Best-effort only — compiled on `macos-latest` CI on pull requests, manual dispatch, and `v*` release tags (keeping normal `main` pushes fast); no local iOS/macOS device available for manual testing. `calf-navigation` is excluded in favor of `commonMain` Compose navigation.
- **Android**: AGP 9 `com.android.kotlin.multiplatform.library` disables Android resource processing by default; `FrankenTileKmpLibraryPlugin` enables `androidResources { enable = true }` for any module with `src/commonMain/composeResources` so bundled license texts and Wine Tahoma fonts are packaged into AARs/APKs, and `app-android/proguard-rules.pro` keeps `org.jetbrains.compose.resources.**` and `ui.design.resources.Res` intact under R8 (#150).
- **Desktop**: Cross-platform portable JAR/deb/msi packaging configured via Compose Desktop + `.github/workflows/release.yml`.
- **Wasm**: Manifest-only PWA with SVG icon (`"display": "fullscreen"`, `"display_override": ["fullscreen", "standalone"]`, chromeless meta tags in `index.html`, and no asset-caching service worker, preventing stale `skiko.wasm`/JS on GitHub Pages). `PlatformFullscreen.wasmJs.kt` (`FullscreenController`) binds browser `requestFullscreen`/`exitFullscreen` and `fullscreenchange` events when `document.fullscreenEnabled` is true (#196). Browser `<canvas>` pixel limits apply only on Wasm. `WasmBlobStorage` guards async IndexedDB callbacks (`atob` legacy base64, cursor scans, `onblocked`, and upgrade errors), closes DB handles cleanly via single-settlement helpers, falls back to in-memory storage on DB-level unavailability errors, and degrades reads gracefully on single-record corruption without hiding real write/quota errors.
  - **#149 Android Kromite investigation (December 2026)**: Blank screen with `IllegalStateException: Check failed.` and `535a862412054bda7998.wasm:0x22a47e RangeError: Maximum call stack size exceeded` occurred with prior site data and resolved after clearing site data. Live checks against `https://horndogcop.github.io/FrankenTile/` loaded cleanly across desktop/tablet/mobile viewports, Modern/Classic light/dark themes, navigation/layout modes, saved jobs across statuses, Alchemist/Img2Img, corrupt JSON, API key set, blocked `localStorage`/`indexedDB`, rejected font load, blocked `getImageData`, WebGL context loss / disabled WebGL2, and `--stack-size=160`. Custom `check()` messages remain intact in the Wasm binary (so bare `"Check failed."` came from an internal 1-arg `check(...)`), and offset `0x22a47e` is the entry byte of an 85-byte slot-table helper without direct self-recursion. Directly reproduced startup crashes were (1) `indexedDB.open` succeeding while `db.transaction()` throws `InvalidStateError` (fixed in #182) and (2) `localStorage.setItem` throwing `QuotaExceededError` with a saved API key via `markApiKeyInteracted()` (fixed in #183), plus a missing `window.visualViewport` throwing `NullPointerException`. Regression tests in `WasmPlatformContractTest` (corrupt legacy base64, unsupported IDB value types, DB handle close, `InvalidStateError`, `onblocked`, upgrade errors) and `SettingsAndKeyControllerTest` (cache scan throw, key read throw, settings write throw) cover these paths (#184).

## CI Status

- GitHub Actions CI (`ci.yml`) runs license header checks, JVM tests across core modules and `:ui-shell:jvmTest`, `:app-desktop:compileKotlin`, Android Debug + R8 Release + bundled Compose resource APK check + Lint, Wasm production bundle + `:core-platform:wasmJsBrowserTest` + GitHub Pages deploy, and PR/tag iOS compilation.
- Release packaging workflow (`release.yml`) triggers on `v*` tags to build and attach Android, Wasm, and Desktop artifacts via GitHub Release.
- Container environment has Node.js only (no JDK/Kotlin/Gradle); full compilation and tests run in GitHub Actions CI.

## Win32 Wine Tahoma Font Audit (#153)

- `rememberWin32TahomaFontFamily()` now memoizes the `FontFamily` with `remember { ... }` instead of reallocating on every recomposition.
- Audit found **25 raw `TextStyle(...)` / unstyled `Text(...)` sites** in Classic Win32 chrome & controls (`ClassicWin32SkinRenderer`, `Win32Bevels`, `Win32MenuBar`) that omitted `fontFamily`. In particular, both `BasicTextField` inputs (`LabeledField` and `SliderNumericField`) ignored `LocalTextStyle` entirely and rendered in the platform system font instead of Wine Tahoma.
- All Win32 controls now call `win32TextStyle(...)`, which explicitly reads `LocalFrankenTileSkin.current.typography.bodyMedium.fontFamily`. (`FontFamily.Monospace` in `ThirdPartyLicensesDialog` remains intentional for verbatim license texts.)

## Multi-Model AI Horde `generate/async` Dispatch (#175)
- `HordeRequestBuilders.buildI2iRequest` submits `models = mode.effectiveModels()` (trimmed, deduplicated list; empty list falls back to AI Horde automatic routing so whichever eligible worker frees up first handles each tile).
- `KtorHordeClient.fetchWorkerMaxI2iDimension(models, trustedWorkers)` computes the minimum per-model worker cap across all selected models so dual-pass re-split sizing remains safe for every candidate model in the dispatch list.
- Legacy persisted jobs and settings with `"model": "..."` deserialize seamlessly via `Img2ImgSerializer` (`Img2ImgSurrogate`) into `models = listOf("...")` without requiring a destructive store migration.
