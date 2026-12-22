# Brand Bar

A brandable progress-bar plugin for IntelliJ-based JetBrains IDEs (`since-build` 243 / 2024.3+). Fork this repository, swap your artwork and colors into `src/main/resources/brand/`, and build a company-skinned progress bar without editing Kotlin.

## Clean-room & artwork notice

Brand Bar is an original, clean-room project licensed under the [Apache License 2.0](LICENSE). See [MAKE-IT-YOURS](docs/MAKE-IT-YOURS.md) for the two rebranding paths (company and individual).

> **Forks and rebranded builds:** please keep a visible **"Based on Brand Bar by Will Craig"** line in your plugin description. Apache-2.0 section 4(d) requires anyone who redistributes Brand Bar — including forks and rebranded builds — to keep the attribution in the [NOTICE](NOTICE) file (`Brand Bar, created by Will Craig (https://github.com/WillCraig/brandbar). Copyright 2026 Will Craig.`).

- It is inspired only by the general idea of custom progress-bar plugins (such as [Nyan Progress Bar](https://plugins.jetbrains.com/plugin/8575-nyan-progress-bar)) and is implemented from scratch in Kotlin using public IntelliJ Platform APIs (`LafManagerListener`, `ApplicationActivationListener`, `JBUI`) and Swing `BasicProgressBarUI`.
- No code, comments, class names, or assets were copied from `batya239/NyanProgressBar` or `TreeFireMen/intellij-pokemon-progress-ikun`.
- This repository ships **no** Nyan Cat artwork (Nyan Cat is copyrighted by Chris Torres / PRguitarman), no Nyan rainbow clone, and no IKun or celebrity basketball artwork. All bundled placeholder graphics under `src/main/resources/brand/` are simple, original geometric assets.

## Gallery — example themes

Example themes live in `examples/themes/` for testing and screenshots only;
they never ship in the plugin zip (enforced by
`verifyDistributionExcludesExamples`). Runners are original SVG
illustrations drawn for this repo in real brand colors — see the
[trademark / fan-art disclaimer](examples/README.md) (not affiliated with or
endorsed by any brand owner). Render all of them with
`./gradlew renderExampleScreenshots`, or one with
`./gradlew renderScreenshots -Pbrandbar.theme=examples/themes/netflix`.
CI uploads the full set (0/25/50/75/100% plus indeterminate frames per theme)
as the `brandbar-example-screenshots` artifact.

![Example theme gallery](docs/gallery/gallery-overview.png)

| Theme | 50% strip |
| --- | --- |
| Netflix (example) | ![Netflix at 50%](docs/gallery/netflix-050.png) |
| Google (example) | ![Google at 50%](docs/gallery/google-050.png) |
| Anthropic (example) | ![Anthropic at 50%](docs/gallery/anthropic-050.png) |
| Peter Griffin — fan art (example) | ![Peter Griffin fan art at 50%](docs/gallery/peter-griffin-050.png) |
| Sailboat — Moby-Dick style (example) | ![Sailboat at 50%](docs/gallery/sailboat-050.png) |
| Beer — pint (example) | ![Beer at 50%](docs/gallery/beer-050.png) |
| Will — personal (example) | ![Personal theme at 50%](docs/gallery/will-craig-personal-050.png) |
| Strix Works (example) | ![Strix Works at 50%](docs/gallery/strix-works-050.png) |

To refresh the committed gallery files above, run
`./gradlew renderExampleScreenshots` and copy
`build/reports/example-screenshots/gallery-overview.png` into `docs/gallery/`,
plus each `build/reports/example-screenshots/<slug>/determinate-050.png` to
`docs/gallery/<slug>-050.png`. `GalleryDriftTest` renders into a temp dir and
fails when a committed file differs from the fresh render by more than
rasterizer/font variance (a pixel comparison with tolerance, since Java2D
antialiasing and font resolution are not byte-stable across machines; it
skips when `docs/gallery` is absent).

Full strips for Meta, Cursor, Medical Mutual, Union Home
Mortgage, Sherwin-Williams, and Apple are in the CI artifact above.

## Fork and brand it

> Full guide: [docs/MAKE-IT-YOURS.md](docs/MAKE-IT-YOURS.md) — a company path
> (change plugin id/name/vendor, ship via a private plugin repository) and a
> short individual path (copy an example, edit `theme.json`, then either point
> **Settings → Appearance & Behavior → Brand Bar** at that folder or build and
> install from disk).

A fork only needs to edit files in **`src/main/resources/brand/`** to reskin the progress bar:

```text
src/main/resources/brand/
├── theme.json        # Colors, dimensions, and indeterminate animation settings
├── runner.svg        # Forward runner graphic (.svg or .png)
├── runner-1.svg      # Optional animation frames when "runnerFrames" is set (runner-2.svg, …)
├── runner.png        # Optional raster alternative (automatically paired with runner@2x.png)
├── runner@2x.png     # Optional 2x HiDPI companion when using raster PNGs
├── trail.png         # Optional horizontally tiled trail overlay/pattern
└── trail@2x.png      # Optional 2x HiDPI companion for trail.png
```

### Step-by-step rebranding

1. **Replace the runner graphic:**
   - Drop your logo or mascot into `src/main/resources/brand/` as an `.svg` (for example `runner.svg`) or `.png` (`runner.png`, plus `runner@2x.png` for HiDPI displays) and point `"runnerImage"` in `theme.json` at that filename.
   - Optionally animate it: add the frame files and list them in `"runnerFrames"` (in paint order) with `"frameDurationMs"`. `"runnerImage"` stays required — point it at the first frame's file and keep every frame on the same canvas size. Frames advance from the existing indeterminate timer (no extra timer), wrap back to the first frame, and follow the same reverse rules as the single runner: a dedicated `"reverseRunnerImage"` replaces them on the leftward leg, otherwise the current frame is mirrored when `"flipRunnerOnReverse"` is true (each flipped form is cached separately, like every other size). Rendered sprites are cached as bitmaps keyed by size, user scale, and flip, so repainting never re-renders an SVG. A folder without `"runnerFrames"` paints its one static runner identically to before.
2. **Configure reverse motion (optional):**
   - In `"BOUNCE"` indeterminate mode, the runner reverses direction from right to left.
   - By default (`"flipRunnerOnReverse": true` and `"reverseRunnerImage": null`), Brand Bar horizontally mirrors `"runnerImage"` when moving left.
   - If your logo contains text or asymmetric details that should not be mirrored, either set `"flipRunnerOnReverse": false` or provide a dedicated `"reverseRunnerImage"` file (for example `"runner-left.svg"` or `"runner-left.png"`).
3. **Customize the trail and track:**
   - Set `"trailColors"` to one or more `#RRGGBB` / `#AARRGGBB` hex colors rendered as horizontal `"STRIPES"` or a horizontal `"GRADIENT"`.
   - Optionally set `"trailImage"` to a tileable `.png` (with optional `@2x.png`) or `.svg` that tiles across the filled trail, or set `"trailImage": null` for pure color fills. At least one of `"trailImage"` or non-empty `"trailColors"` is required.
4. **Preview without opening an IDE:**
   - Run `./gradlew test` or `./gradlew renderScreenshots` and open `build/reports/screenshots/brandbar-overview.png` to inspect 0%, 25%, 50%, 75%, 100%, bounce, and travel frames immediately.
5. **(Optional) Change plugin identity for internal distribution:**
   - Edit `brandbar.plugin.id`, `brandbar.plugin.name`, `brandbar.plugin.vendor`, `brandbar.plugin.vendorEmail`, and `brandbar.plugin.vendorUrl` in `gradle.properties`, then run `./gradlew writePluginIdentity` to regenerate `src/main/resources/META-INF/plugin.xml` from those properties. `./gradlew check` fails via `verifyPluginIdentity` when `plugin.xml` disagrees with them. Then run `./gradlew buildPlugin` to produce the distributable ZIP under `build/distributions/`. See [docs/MAKE-IT-YOURS.md](docs/MAKE-IT-YOURS.md) for the full company and individual rebranding paths, including a private plugin repository.

### `theme.json` reference

| Field | Type | Default | Description |
| --- | --- | --- | --- |
| `name` | `string` | `"Brand Bar"` | Display name shown in headless review sheets and diagnostics (non-blank). |
| `runnerImage` | `string` | *(required)* | Relative filename inside `src/main/resources/brand/` (`.svg` or `.png`). Still required when `runnerFrames` is set; point it at the first frame's file. |
| `runnerFrames` | `string[] \| null` | `null` | Optional animation frames (relative `.svg`/`.png` filenames, painted in order, wrapping). Non-empty when present. `null`/absent keeps the single static `runnerImage`, so existing folders paint identically. |
| `frameDurationMs` | `int \| null` | `null` | How long each frame shows (`8..1000`); requires `runnerFrames`. `null` advances one frame per `frameIntervalMs` tick; larger values advance every `ceil(frameDurationMs / frameIntervalMs)` ticks of the existing animation timer. |
| `reverseRunnerImage` | `string \| null` | `null` | Optional left-moving runner asset used during `"BOUNCE"` return travel. When set, it replaces the animated frames on the leftward leg. |
| `flipRunnerOnReverse` | `boolean` | `true` | Mirror `runnerImage` horizontally when moving left and `reverseRunnerImage` is `null`. |
| `trailImage` | `string \| null` | `null` | Optional tile graphic drawn across the filled progress trail. |
| `trailColors` | `string[]` | `[]` | Hex colors (`#RRGGBB` or `#AARRGGBB`) painted along the trail. |
| `trailStyle` | `"STRIPES" \| "GRADIENT"` | `"STRIPES"` | Horizontal color bands (`STRIPES`) or left-to-right linear gradient (`GRADIENT`). |
| `trackColor` | `string` | `"#1E293B"` | Unfilled progress-bar track background (`#RRGGBB` or `#AARRGGBB`). |
| `borderColor` | `string` | `"#334155"` | Rounded 1px track border color (`#RRGGBB` or `#AARRGGBB`). |
| `barHeightPx` | `int` | `20` | Logical bar height in px before `JBUI.scale` (`8..128`). |
| `trailHeightPx` | `int` | `barHeightPx / 2` | Logical filled trail height in px (`2..barHeightPx`). |
| `cornerRadiusPx` | `int` | `6` | Logical rounded corner radius in px (`0..64`). |
| `indeterminateMode` | `"BOUNCE" \| "TRAVEL"` | `"BOUNCE"` | `"BOUNCE"` reverses end-to-end; `"TRAVEL"` moves left-to-right and wraps. |
| `frameIntervalMs` | `int` | `32` | Indeterminate animation timer interval in milliseconds (`8..1000`). |
| `stepPx` | `int` | `4` | Logical px advanced per animation frame before `JBUI.scale` (`1..128`). |
| `indeterminateSegmentRatio` | `number` | `0.35` | Active trail segment length as a fraction of bar width (`0.05..0.95`). |
| `runnerAnchor` | `"INSIDE_TRACK" \| "ON_FILL"` | `"INSIDE_TRACK"` | `INSIDE_TRACK` keeps the sprite inside the track. `ON_FILL` puts the runner's nose on the trail's leading edge, clamped inside the bar at 0% and 100%. |
| `textColor` | `string \| null` | `null` | Percent text on the unfilled track when the bar paints a string. Null keeps the look-and-feel color. |
| `textColorOnTrail` | `string \| null` | `null` | Percent text on the filled trail. Null keeps the look-and-feel color. |
| `light` / `dark` | `object \| null` | `null` | Optional overrides for `trackColor`, `borderColor`, `trailColors`, `textColor`, and `textColorOnTrail`. The object matching the IDE scheme wins; omitted keys keep the flat value. Omit both objects to paint the flat colors in light and dark themes. |

`./gradlew verifyBrandFolders` warns (naming the theme, both colors, and the ratio) when a `trailColors` entry contrasts its `trackColor` by less than 3:1 or `textColor` / `textColorOnTrail` contrasts what it sits on (`trackColor` / each trail color) by less than 4.5:1; that warning is fatal in `check` for the committed bundled and `examples/themes/` folders, while a folder you select with `-Pbrandbar.brandDir=...` stays warning-only.

## Running tests & verification

Requirements: **JDK 21** (Temurin 21 recommended). Gradle — the version pinned in [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties) — is invoked via `./gradlew`.

```bash
# Compile, build plugin archive, run unit tests, and render headless Java2D screenshots
./gradlew build test

# Render headless Java2D screenshots only
./gradlew renderScreenshots

# Run JetBrains Plugin Verifier against sinceBuild 243 and latest stable IDEs
./gradlew verifyPlugin
# (or check only the baseline 243 IDE locally: ./gradlew verifyPlugin -Pbrandbar.verifierChannel=current)
# (or check latest EAP builds: ./gradlew verifyPlugin -Pbrandbar.verifierChannel=eap)

# Boot IDEA Community 2024.3 in the New UI, drive a modal task and a background task,
# and fail if either indicator is a JProgressBar whose UI is not BrandProgressBarUI
./gradlew integrationTest
```

> On headless Linux hosts without an X display (`ubuntu-latest`), install `xvfb` (`sudo apt-get install -y xvfb`) before running `./gradlew integrationTest`; JetBrains IDE Starter automatically invokes `xvfb-run` when `DISPLAY` is unset.

## Where screenshots and CI artifacts land

Every CI run executes on GitHub-hosted `ubuntu-latest` runners (`.github/workflows/build.yml`) and uploads reviewable artifacts so changes can be inspected without opening an IDE:

| Output | Local path | GitHub Actions artifact |
| --- | --- | --- |
| Headless Java2D renders (0%, 25%, 50%, 75%, 100%, indeterminate bounce & travel frames, plus composite `brandbar-overview.png`). `renderScreenshots` also writes `on-fill-000.png`, `on-fill-050.png`, `on-fill-100.png`, and `string-themed.png`; those cards stay off the overview sheet. A theme with both `light` and `dark` adds `scheme-light.png` and `scheme-dark.png` to that sheet; a theme with `runnerFrames` adds one `runner-frame-<index>.png` card per frame, on the overview sheet too. | `build/reports/screenshots/*.png` | `brandbar-screenshots` |
| Example-theme renders (every `examples/themes/*` theme at 0/25/50/75/100% plus indeterminate, plus `gallery-overview.png`) | `build/reports/example-screenshots/**` | `brandbar-example-screenshots` |
| Live booted IntelliJ IDEA screenshots of a modal task and a background task (`BrandIdeSmokeTest` under Xvfb) | `build/reports/ide-screenshots/in-ide-brandbar.png`, `build/reports/ide-screenshots/in-ide-brandbar-background.png` | `brandbar-ide-screenshot` |
| Plugin Verifier compatibility reports (stable & EAP) | `build/reports/pluginVerifier/**` | `plugin-verifier-stable`, `plugin-verifier-eap` |

## Progress surfaces a real task paints

`./gradlew integrationTest` boots IDEA Community 2024.3.7.1 (build 243.28141.41) in the New UI. It starts a modal task, screenshots the desktop, then starts a background task and screenshots again.

The modal indicator is a `JProgressBar` whose UI is `dev.willc.brandbar.BrandProgressBarUI`. The background-task indicator is also a `JProgressBar` with that UI, drawn in the status bar. The test fails when either one is a `JProgressBar` with a different UI.

While those titles were on screen the probe also saw these platform containers. They are not progress bars, and this plugin leaves them alone:

- `com.intellij.openapi.wm.impl.status.InfoAndProgressPanel$InfoAndProgressPanelImpl`
- `com.intellij.openapi.wm.impl.status.InfoAndProgressPanel$InlineProgressPanel`
- `com.intellij.openapi.wm.impl.status.InlineProgressIndicator$MyComponent`
- `com.intellij.openapi.wm.impl.status.PresentationModeProgressPanel$1`

A fresh 2024.3 config stays on the New UI when the VM is started with `-Dide.experimental.ui=false`. `ExperimentalUI.setNewUIInternal(false, false)` still reports the New UI, so this run does not include the classic UI.

JetBrains and IntelliJ are trademarks of JetBrains s.r.o. This project is not affiliated with JetBrains.
