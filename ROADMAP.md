# Brand Bar roadmap

Brand Bar is a brandable progress-bar plugin for IntelliJ-based IDEs (`since-build` 243 / 2024.3 and later). A company or one person replaces `src/main/resources/brand/`, and the painter stays in Kotlin. Fixtures under `examples/themes/` exist for tests and screenshots; `verifyDistributionExcludesExamples` keeps them out of the zip by path, slug, and content hash. Redistributions keep `NOTICE` and a visible "Based on Brand Bar by Will Craig" line (Apache-2.0 section 4(d), as the README already states).

The version on `main` is still `0.1.0` (`gradle.properties`), and `plugin.xml` `<change-notes>` still has one bullet for it. Eight feature PRs have merged since that bullet was written, so "what is on main" and "what a release says" have parted. Nothing is published: no tag, no GitHub release, no Marketplace listing, and `build.gradle.kts` has no `publishing` block. A fork builds its own zip.

What is true on `main` today:

- The painter is a real `ProgressBarUI` and a real task's indicator uses it. `./gradlew integrationTest` boots IDEA Community 2024.3, drives a modal and a background task, and fails if either indicator is a `JProgressBar` with another UI. It does not cover the classic UI, which a fresh 2024.3 config does not offer.
- A broken brand folder cannot take progress down. The bundled theme paints, the loader message is shown once, and the Gradle checker exits non-zero.
- One `theme.json` can describe a light and a dark palette, choose where the runner sits, and color the percent text. No committed theme uses any of it yet.
- A running IDE can enable, disable, or point at a folder without a new zip.
- The indeterminate timer stops when the platform animation preference is off, and the plugin identity lives in `gradle.properties` with a `check` task guarding it.

## How to use this

**Next** is ranked. Item 1 is a visible regression in a shipped setting. Items 2–4 are the brand-folder contract, which is the whole user interface for a fork. Items 5–7 are correctness and accessibility of what shipped. Items 8–10 make the repo honest about what it is.

Each item says what is true now, why it is worth doing, and how to know it is done. New visual options land as `theme.json` fields with defaults that match today's bar, so an existing fork's folder keeps painting the same thing.

**Shipped** is history, kept short. **Later** is real work that should wait. **Leave alone** is the edge of the product.

## Shipped

### The plugin zip (0.1.0)

`BrandProgressBarUI` is a Swing `ProgressBarUI` that reads `BrandThemeHolder`. Horizontal determinate bars fill a rounded track; the runner's left edge moves from the left inset to `inner width - runner width`, so the sprite stays inside the track. Indeterminate bars use one `javax.swing.Timer` per bar at `frameIntervalMs`, advancing `JBUI.scale(stepPx)` per tick, with `BOUNCE` reversing at the ends and `TRAVEL` wrapping. Vertical bars delegate to `BasicProgressBarUI`.

The brand folder is `/brand`, or a folder through `loadFromDirectory`, with a sandbox that rejects blank, absolute, and `..` asset names. `runnerImage` is required; at least one of `trailImage` / non-empty `trailColors` is required; colors are `#RRGGBB` or `#AARRGGBB`; ranges are clamped with named errors. `theme.json` is strict JSON through `BrandJson` — no comments, no trailing commas.

CI builds, tests, renders both screenshot sets, runs the distribution guard, boots the IDE smoke test, and runs Plugin Verifier on `current()` plus the latest stable IDEA Community, IDEA Ultimate, PyCharm, and WebStorm. Weekly `ide-release-watch.yml` repeats it against the newest stable and EAP builds.

### Merged after 0.1.0 and unreleased

| Shipped | PR | What a fork can do now |
| --- | --- | --- |
| Brand folder failure is not fatal | #35 | A typo notifies once and keeps a paintable theme. `verifyBrandFolders` prints the loader error and exits non-zero. |
| Timer only while animation is wanted | #36 | `BrandUiAnimation` follows the platform preference; no repeating timer when animation is off. |
| A fixture that uses the unused schema | #37 | `examples/themes/lantern` is `TRAVEL` with a dedicated reverse runner and a trail tile; the gallery honors its mode. |
| Plugin identity in one place | #38 | `brandbar.plugin.*` drives `plugin.xml` through `writePluginIdentity`; `check` fails on drift. `docs/MAKE-IT-YOURS` documents a private `updatePlugins.xml` feed. |
| Enable, disable, or point at a folder | #40 | Settings → Appearance & Behavior → Brand Bar, no `buildPlugin`. |
| Runner anchor and percent text colors | #41 | `runnerAnchor`, `textColor`, `textColorOnTrail`. |
| Light and dark palettes in one file | #42 | `light` / `dark` objects, selected on look-and-feel change without a restart. |
| Brand the indicator a real task paints | #44 | The smoke test drives a modal and a background task; the public `NewUI` API replaced the internal one. |

### Still open from the last pass

#45 "Brand Bar IDE compatibility needs attention" is open while both verifier channels are green. Its body quotes 12 internal-API usages that #44 removed, and the workflow that owns it only opens and updates, never closes. Item 10 below is the fix.

## Next

### 1. Stop the transparency and border leak when the brand turns off

`BrandProgressBarUI.installDefaults` sets `isOpaque = false` and a `JBUI.Borders.empty(1, 2)` border that is not a `UIResource` (`src/main/kotlin/dev/willc/brandbar/BrandProgressBarUI.kt:36`). `BrandProgressBarInstaller.uninstall` restores only the `ProgressBarUI` key (`src/main/kotlin/dev/willc/brandbar/BrandProgressBarInstaller.kt:182`), so `updateUI` installs the platform painter over a transparent, borderless bar. Measured: 2557 of 4400 pixels differ from a never-branded bar at the same size.

Why: "Off restores the platform progress bar" is the sentence in the settings comment (`BrandBarSettings.kt:110`) and in `docs/MAKE-IT-YOURS.md`, and it is false until the user restarts.

Done when a bar that was branded and then disabled paints identically to a bar that never was, asserted in `BrandProgressBarInstallerTest`, and the bundled `ProgressBar.border` is restored by the same call.

### 2. Fail `theme.json` on keys the loader does not know

`loadFromSource` reads the keys it knows and ignores everything else (`BrandTheme.kt:309`). Measured: a file with `"frameIntervalMS": 500` and `"stepPX": 9` loads cleanly and paints at 32 ms and 4 px.

Why: `theme.json` is the entire public interface of this product, and it is hand-edited by someone following a table. A typo that silently reverts a company's animation is the worst failure this product has.

Done when an unknown top-level key, or an unknown key inside `light` / `dark`, throws `BrandThemeException` naming the key, `verifyBrandFolders` prints it, and all 16 committed folders still load. `docs/MAKE-IT-YOURS.md` and the README field table stay the same.

### 3. Never let a brand folder take progress down

Only `BrandThemeException` is caught on the folder path (`BrandProgressBarInstaller.kt:92`) and in the folder checker (`BrandFolderCheck.kt:21`). Measured: a `NUL` in the settings string makes `Path.of` throw `InvalidPathException`, and a file the user cannot read makes `Files.readAllBytes` throw `AccessDeniedException`. Both escape `ensureLoaded()` into `install()`, into `createUI` and `paint` on the EDT, and crash `./gradlew verifyBrandFolders` with a stack trace instead of a FAIL line.

Why: the setting accepts arbitrary pasted text and any path on disk, and one unreadable file currently breaks every progress bar in the IDE.

Done when any failure to load a folder, of any exception type, produces the one notification, keeps the bundled theme, and makes the checker exit non-zero with a message and no stack trace.

### 4. Make light and dark a real choice, not just a schema

Every `trackColor` committed in this repo is dark — all 15 examples and the placeholder. `withScheme` (`BrandTheme.kt:198`) selects an override that no committed file supplies, so a light IDE still gets a dark pill.

Why: the feature shipped but nobody can see it; a fork has no example of what a light palette looks like.

Done when the placeholder and one example carry both objects, `renderScreenshots` writes the light and dark scheme cards for both, and a look-and-feel switch changes the painted track without a restart.

### 5. A contrast guard, and palettes that pass it

Measured with WCAG relative luminance against each theme's own track, 9 of the 45 committed trail colors are under 3:1: strix-works 1.13:1, sailboat 1.14:1 and 1.69:1, union-home-mortgage 1.23:1, netflix 1.94:1, sherwin-williams 2.33:1, medical-mutual 2.47:1, beer 2.73:1, will-craig-personal 2.94:1. The placeholder's own first stripe is 3.91:1.

Why: the filled/unfilled boundary is the only thing a progress bar communicates, and on three of this repo's own themes it is nearly invisible. The repo already carries an `accessibility` label.

Done when `verifyBrandFolders` warns below a named ratio (3:1 for trail against track, 4.5:1 for text against what it sits on), the list above is fixed, and the check is a dependency of `check`.

### 6. Percent text on the trail has to follow the trail

`paintBarFrame` hands `paintString` `amountFull = layout.trail.width` from the track's left edge (`BrandProgressBarUI.kt:299`), which is only correct because a determinate trail starts at `track.x`. On an indeterminate bar the segment floats, so `textColorOnTrail` never paints. Measured on a 360×28 bar with distinct text colors: 0 trail-colored pixels at offsets 30, 120, 230, and 300; the track color painted the whole string every time.

Why: a shipped field silently does nothing on every indeterminate bar, which is the state users look at most.

Done when an indeterminate bar paints `textColorOnTrail` over its segment, locked by a pixel test, and a determinate bar at 0/25/50/75/100 is unchanged.

### 7. Do not rebuild every progress bar when the user comes back to the IDE

`install()` has no already-installed short-circuit: it writes the key and calls `refreshOpenWindows()`, which calls `updateUI()` on every `JProgressBar` in every window (`BrandProgressBarInstaller.kt:158`, `:197`). `updateUI` constructs a new UI object, so the running `IndeterminateState` is discarded. Measured: offset 120 → 0, and `bar.ui` is a different instance after the refresh.

Why: startup, a look-and-feel change, and `BrandActivationListener` all reach `install()`, so motion restarts under the bar the user is watching.

Done when `install()` returns early when the key already holds this UI and no theme change is pending, and an activated bar keeps its offset and its timer.

### 8. Accept the `theme.json` a Windows editor writes

A UTF-8 BOM fails at byte 0: `Unexpected character '﻿' in JSON at index 0` (`BrandJson.kt:62`). Measured.

Why: the documented fork path is "open `theme.json` in an editor", and Notepad and PowerShell's `Set-Content` add a BOM by default. The error names a character that is not visible in the file.

Done when a BOM-prefixed file loads, a test writes one with `StandardCharsets.UTF_8` plus a BOM, and the strict-JSON message is unchanged for comments and trailing commas.

### 9. Regenerate `docs/gallery`, and fail when it drifts

The committed `docs/gallery/gallery-overview.png` is 1942×1384; a current `renderExampleScreenshots` produces 1942×1566, because lantern and the scheme cards were added after it was committed. The seven committed 50% strips differ from a fresh render in their title band. Nothing in `check` compares them.

Why: the README gallery is the only picture of the product, and it is already wrong.

Done when the committed PNGs come from `renderExampleScreenshots`, and a unit test fails when a committed file no longer matches what the renderer produces.

### 10. Cut 0.2.0

`version` is `0.1.0` (`gradle.properties:2`) and `<change-notes>` has one 0.1.0 bullet while the eight features above have merged. The README now points at `gradle/wrapper/gradle-wrapper.properties` for the Gradle version instead of hard-coding a patch release. The needs-attention workflow never closes its issue, so #45 stays open against green CI.

Why: a fork pins a version, and no release contains the settings page that `docs/MAKE-IT-YOURS.md` tells people to use.

Done when `version`, `<change-notes>`, a tag, and a build agree; the README cites the wrapper that is actually in the repo; and `open_needs_attention.py` closes its issue when a later run passes.

## Later

**Sprite frames and a raster cache.** A runner is one SVG or one static raster, and `SvgBrandSprite.paint` re-renders it on every paint (`BrandTheme.kt:131`). Measured on this machine: 0.55 ms per paint for the 305-byte placeholder SVG at 28 px, 1.14 ms for a 240-path SVG. At `frameIntervalMs` 32 that is a few percent of a core per indeterminate bar, and a real logo costs more. Add an optional frame list plus frame duration in `theme.json`, and cache the sprite for a size, user scale, and flip. The default stays one image, so existing folders keep working.

**More than one saved theme.** The holder is a single cached theme for the whole IDE. Add named themes and an optional per-project choice. One painter, one active theme.

**Right-to-left.** Determinate fill starts at `innerBounds.x` and grows right; `TRAVEL` always faces right. For a right-to-left component, grow the trail from the right and default travel to the left, and write down how that interacts with `flipRunnerOnReverse` and `reverseRunnerImage`.

**A support matrix past the verifier list.** Stable verification covers IDEA Community, IDEA Ultimate, PyCharm, and WebStorm; the booted smoke test is IDEA Community only. An open `untilBuild` plus `com.intellij.modules.platform` lets the zip load in other IntelliJ-based products, which is a weaker claim than "the indicator you watch is branded". Boot one non-IDEA product with the probe and write down whether Rider, CLion, GoLand, DataGrip, Gateway, and Android Studio are part of the promise.

**Indeterminate motion past the modulo jump.** `TRAVEL` wraps by jumping. The segment is a short piece tied to the runner center, not a trail along the whole track. Later fields can ease `stepPx` near the ends, wrap the segment without a pop, or paint a full-track trail under a moving runner. Leave `BOUNCE` and `TRAVEL` byte-compatible until those are new fields or new modes.

**Asset warnings.** Any SVG jsvg accepts, and any raster `ImageIO` reads, will load. `docs/MAKE-IT-YOURS.md` asks for a small file around 32×24 logical pixels and the loader never measures that. Warn from the `verifyBrandFolders` task on file size, pixel size, and a raster runner with no `@2x` sibling.

**Marketplace, as a decision rather than a default.** Listing the placeholder publicly is a separate choice: original art only, the attribution line in the listing text, examples still absent from the zip, and an explicit `untilBuild` policy. Company forks keep their own repository either way.

**A lock for company builds.** The directory box is for a person iterating locally. A company image may need that box hidden so every machine paints the bundled folder. Add the lock when a fork asks for it.

## Leave alone

- Nyan Cat, IKun, and any other progress-bar plugin's code, class names, comments, or artwork. The clean-room section of the README is a product constraint.
- Putting `examples/themes` into the plugin zip, including a file that merely matches an example by hash.
- Removing `NOTICE` or the "Based on Brand Bar by Will Craig" line from redistributions.
- A drawing tool or a visual theme editor. The brand folder is the format.
- Swapping `BrandJson` for another JSON library as its own project. jsvg is already the extra runtime dependency. Replace the parser only if a real theme file confuses the errors it already gives.
- Turning this upstream into a gallery of downloadable brands. Fixtures stay test and screenshot inputs.

## What this document is not

`plugin.xml` `<change-notes>` is the shipped history, and that history is 0.1.0. This roadmap is the order of work after that. It is not a changelog, and until item 10 it is not a promise about a release.
