# Brand Bar roadmap

Brand Bar 0.1.0 is a fork-and-rebrand kit for IntelliJ-based IDEs (`since-build` 243 / 2024.3 and later). A company or one person replaces `src/main/resources/brand/`, builds a zip, and installs it. The painter stays in Kotlin. Fixtures under `examples/themes/` exist for tests and screenshots; `verifyDistributionExcludesExamples` keeps them out of the zip by path, slug, and content hash. Redistributions keep `NOTICE` and a visible "Based on Brand Bar by Will Craig" line (Apache-2.0 section 4(d), as the README already states).

The engine and the proof harness are in place. A company rollout is still early. The in-IDE screenshot is a banner of synthetic bars, not the indicator a task paints. A bad `theme.json` — the file a fork is told to edit — throws `BrandThemeException` out of the theme holder. Every committed palette is one dark track, so a light IDE gets that same dark pill. Changing a color means building a new zip.

Next makes the branded bar the one people watch, keeps a broken brand folder from taking progress down, and lets one folder describe light and dark. A settings path for a local brand folder comes after that. Motion, sprite frames, and any Marketplace listing wait until those are true.

This file describes `main` at version `0.1.0` (`gradle.properties`, and the only bullet in `plugin.xml` `<change-notes>`). It does not claim a later release.

## How to use this

Build **Next** in order. Items 1 and 2 are the rollout blockers. Item 3 is the look on a light IDE. Item 4 is the individual edit loop. Items 5–8 make a fork feel finished.

Each item keeps the 0.1.0 placeholder look unless it says the default changes, keeps examples out of the zip, and adds a headless screenshot plus a unit test. **Later** is real work that should wait. **Leave alone** is the edge of the product.

New visual options should land as `theme.json` fields with defaults that match 0.1.0, so an existing fork's folder keeps painting the same bar.

## Shipped in 0.1.0

### Painter

`BrandProgressBarUI` is the Swing `ProgressBarUI`. `createUI` always reads `BrandThemeHolder`. The constructor accepts another theme supplier; unit tests and `BrandScreenshotRenderer` use that, and the IDE path does not.

Horizontal determinate bars fill a rounded track from the left. Trail width is the progress fraction times the inner width. The runner's left edge moves from the left inset to `inner width - runner width`, so the sprite stays inside the track. Those are separate interpolations in `BrandBarGeometry.computeDeterminate`. At 50% the trail's right edge meets the runner's center. At other fractions they differ by about half a runner width times the distance from 50%. The trail is clipped to the rounded track. The runner is painted after that clip is restored, so the sprite covers the rounded corner where it sits.

Horizontal indeterminate bars use one `javax.swing.Timer` per bar. The interval is `frameIntervalMs` (default 32, clamped to 8–1000). Each tick advances `JBUI.scale(stepPx)` pixels (`stepPx` default 4). `BOUNCE` runs to the far end, switches `TravelDirection`, and comes back. A dedicated `reverseRunnerImage` is drawn on the way back; otherwise the runner is mirrored when `flipRunnerOnReverse` is true (the default). `TRAVEL` always faces right and wraps with modulo, so the sprite jumps from the right end back to the left. The visible trail segment is `indeterminateSegmentRatio` of the bar (default 0.35): it ends at the runner's center while moving right, and starts there while moving left. `advanceIndeterminate` takes `segmentRatio` and does not read it (`@Suppress("UNUSED_PARAMETER")`); the length is applied in `computeIndeterminate`.

Vertical bars take their thickness from scaled `barHeightPx`, then `paintDeterminate` and `paintIndeterminate` delegate to `BasicProgressBarUI`. The brand painter draws horizontal bars.

When `isStringPainted` is set, `BasicProgressBarUI.paintString` draws the text. The filled width passed in is the trail width (the segment width, on an indeterminate bar). The colors are the look-and-feel selection colors. `theme.json` has no text-color field. The HiDPI unit test checks that a 2x paint of a string-painted bar is 640×56 for a 320×28 component; it does not check glyph contrast.

Lengths go through `JBUI.scale`. Preferred thickness is the scaled bar height plus insets. Minimum length on the long axis is 48 scaled pixels.

### Brand folder

`BrandThemeLoader.loadBundled` reads classpath `/brand`. `loadFromDirectory` reads a folder. Directory loads reject a missing directory; blank, absolute, or `..` asset names; and files that resolve outside the folder.

The README field table matches the loader. Summary of what 0.1.0 actually enforces:

- `runnerImage` is required, `.svg` (jsvg 2.2.0) or a raster `ImageIO` can decode. A raster's `@2x` sibling is used when the graphics scale is above 1.25. A missing `@2x` file is skipped.
- `reverseRunnerImage` is optional. `flipRunnerOnReverse` defaults to true and applies only when no reverse runner is set.
- At least one of `trailImage` and a non-empty `trailColors` is required. `STRIPES` paints one full-width band per color, stacked top to bottom. `GRADIENT` paints left to right; a single color is a solid fill. A trail image is tiled on top of the colors, left to right, at the trail height.
- Colors are `#RRGGBB` or `#AARRGGBB`. `BrandThemeTest` covers alpha. No committed theme uses an 8-digit hex.
- `barHeightPx` is 8–128 (default 20). `trailHeightPx` is 2 through the bar height (default half the bar, at least 4). `cornerRadiusPx` is 0–64 (default 6).
- `indeterminateMode` is `BOUNCE` (default) or `TRAVEL`. `frameIntervalMs` is 8–1000. `stepPx` is 1–128. `indeterminateSegmentRatio` is 0.05–0.95.
- `name` defaults to "Brand Bar" and must be non-blank. Unknown enum tokens, wrong JSON types, and out-of-range numbers throw `BrandThemeException` with the field name.

`theme.json` is parsed by `BrandJson`: one JSON object, no comments, no trailing commas.

The live placeholder is named "Brand Bar Placeholder". It paints `runner.svg` (original geometry) and tiles `trail.png` over three stripes (`#0D9488`, `#14B8A6`, `#38BDF8`), mode `BOUNCE`. `trail@2x.png` is the HiDPI tile. `runner.png` and `runner@2x.png` sit in `src/main/resources/brand/` and are not named by `theme.json`, so the running placeholder does not paint them.

`SvgBrandSprite.paint` renders the SVG on every paint. There is no frame list and no bitmap cache. `BrandThemeHolder` caches the bundled theme for the IDE session. `reload()` loads that classpath theme again.

### Examples

`ExampleThemesTest.EXPECTED_SLUGS` lists fourteen fixtures, each with `theme.json`, `runner.svg`, and `SOURCES.md`: anthropic, apple, beer, cursor, google, medical-mutual, meta, netflix, peter-griffin, sailboat, sherwin-williams, strix-works, union-home-mortgage, will-craig-personal. Art is original approximation or fan-style geometry. The PNC fixture was removed in PR #17 before the repository was public.

What those files actually change is the palette, the trail style, and one geometry. `STRIPES`: google, peter-griffin, sherwin-williams, strix-works. `GRADIENT`: the other ten. Sailboat is the only one that leaves the shared geometry (`barHeightPx` 22, `trailHeightPx` 12, `cornerRadiusPx` 5). All fourteen set `indeterminateMode` to `BOUNCE`, `reverseRunnerImage` to null, `flipRunnerOnReverse` to true, `trailImage` to null, `frameIntervalMs` to 32, `stepPx` to 4, and `indeterminateSegmentRatio` to 0.35. Every `trackColor` in the repo, placeholder included, is a dark hex (the placeholder is `#1E293B`; apple is `#000000`).

`renderScreenshots` and `renderExampleScreenshots` write determinate frames at 0, 25, 50, 75, and 100 percent, three bounce frames, two travel frames, and an overview sheet. Bounce and travel specs set `modeOverride` on a copy of the loaded theme, so a JSON file that says `BOUNCE` still gets travel cards, and a file that said `TRAVEL` would still get bounce cards. `docs/gallery/` commits the overview and the seven 50% strips the README table shows. The other seven themes' full strips are the CI artifact `brandbar-example-screenshots`.

### IDE lifecycle

`plugin.xml` registers `BrandLafListener`, `BrandActivationListener`, `BrandDynamicPluginListener`, and `BrandStartupActivity`. That is the whole extension list: no settings page, no action, no toolbar button.

- Look-and-feel changes call `BrandProgressBarInstaller.install()`.
- Application activation calls `install()` again. There is no deactivation callback, so timers keep running when the IDE is in the background.
- Startup installs on the EDT via `Application.invokeLater` when an application is present.
- Dynamic load of plugin id `dev.willc.brandbar` installs. `beforePluginUnload` uninstalls.

`install` stores the previous `ProgressBarUI` value when it is not already this UI's class name, writes the class name into `UIDefaults`, and on the dispatch thread walks `Window.getWindows()` calling `updateUI` on every `JProgressBar`. `uninstall` restores the stored value, or `BasicProgressBarUI`'s class name when nothing was stored.

`BrandIdeSmokeTest` boots IDEA Community with Starter and Driver (`IdeProductProvider.IC`; version from `ide.test.version` when that property is set), installs the built zip, and runs `BrandIdeProbe` on the EDT. The probe checks that `UIManager` `ProgressBarUI` is `dev.willc.brandbar.BrandProgressBarUI`, that three synthetic bars (25%, 65% with string "Indexing workspace… 65%", and indeterminate) received that UI, and writes `build/reports/ide-screenshots/in-ide-brandbar.png` of a banner added to the frame's layered pane. The probe removes the banner afterward. The test asserts the probe returned `OK|…` and that the PNG is at least 640×420 and larger than 4 KB.

### Build, CI, and how a fork ships

| Piece | What 0.1.0 ships |
| --- | --- |
| Version | `0.1.0` |
| Coordinates | id `dev.willc.brandbar`, name Brand Bar, vendor Will Craig (`24501963+WillCraig@users.noreply.github.com`) |
| IDE range | `since-build` 243 in `plugin.xml` and in Gradle. Gradle sets `untilBuild` to null. `depends` is `com.intellij.modules.platform` only. |
| Compile target | IntelliJ IDEA Community `2024.3.7.1`, JDK 21, Kotlin 2.4.21, IntelliJ Platform Gradle Plugin 2.20.1, wrapper Gradle 9.9.2 |
| Runtime dependency | jsvg 2.2.0. Kotlin stdlib is not bundled (`kotlin.stdlib.default.dependency = false`). |
| Unit tests | JUnit 4, headless, plus screenshot output under `build/reports/screenshots`. |
| IDE test | JUnit Jupiter, `integrationTest`, 25-minute Gradle timeout, Xvfb on Linux when `DISPLAY` is unset. |
| Zip guard | `verifyDistributionExcludesExamples` is a dependency of `check`. |

The README section "Running tests & verification" still says Gradle 9.8.1. The wrapper is 9.9.2.

Push CI (`.github/workflows/build.yml`; same-repo pull requests are skipped because the push already ran) builds, tests, renders both screenshot sets, runs the distribution guard, boots the IDE smoke test, and runs Plugin Verifier. The default verifier channel includes `current()` plus the latest stable IDEA Community, IDEA Ultimate, PyCharm, and WebStorm since build 243. The EAP job verifies the latest IDEA Community and Ultimate EAP, uses `continue-on-error`, and on failure runs `.github/scripts/open_needs_attention.py` to open or update "Brand Bar IDE compatibility needs attention" (`needs-attention`, assignee WillCraig). That EAP failure does not fail the pull request.

`ide-release-watch.yml` runs Mondays at 06:23 UTC and on manual dispatch. It records the latest release and EAP builds for product codes IIC, IIU, PCP, and WS, then runs unit tests and both verifier channels. A failure of that workflow opens the same issue. Dependabot groups Gradle and GitHub Actions updates weekly.

`build.gradle.kts` has no `publishing` block and no signing configuration. `gradle.properties` sets `pluginRepositoryUrl` to `https://github.com/WillCraig/brandbar`. The documented install paths, in `docs/MAKE-IT-YOURS.md`, are `./gradlew buildPlugin` and then **Settings → Plugins → Install Plugin from Disk…**, or a private/custom plugin repository the fork hosts itself. The company path also edits `<id>`, `<name>`, and `<vendor>` in `plugin.xml` and `id` / `name` in `intellijPlatform.pluginConfiguration`.

The implementation note in the README matches the code: `LafManagerListener`, `ApplicationActivationListener`, `JBUI`, and `BasicProgressBarUI`, written as a clean-room project. No Nyan Cat or IKun artwork ships. The placeholder graphics are the original files under `src/main/resources/brand/`.

## Next

### 1. Brand the progress UI a real task paints

`BrandIdeSmokeTest` proves registration and proves that a `JProgressBar` constructed after `install()` uses `BrandProgressBarUI`. The PNG is the probe's own banner.

On IDEA Community for build 243 and on a current release, drive a modal progress dialog and a background task, in the New UI and in the classic UI when that build still offers it. Record which of those surfaces are `JProgressBar`s whose UI is `BrandProgressBarUI`, and which are a different component. Extend the probe so the smoke screenshot includes one real indicator, and fail the test when that indicator is a `JProgressBar` with some other UI.

For a surface that is not a `JProgressBar`, paint it with the same `BrandTheme` and `BrandBarGeometry`, or write it down in the README as platform UI that this plugin leaves alone. Only list surfaces the probe has shown.

Vertical bars: if one of those real surfaces is vertical, paint it with the brand (fill and runner move along the bar; `BOUNCE` reverses). If the IDE never shows a vertical bar, stop applying `barHeightPx` to the vertical preferred size so a bar this UI does not paint keeps the platform thickness.

Done when `in-ide-brandbar.png` shows the placeholder theme on a real task indicator, and the vertical outcome is either that paint path or a README sentence backed by the same run.

### 2. A bad brand folder must leave progress usable

The first call to `BrandThemeHolder.theme` calls `loadBundled()` and lets `BrandThemeException` propagate. `createUI` has already installed `BrandProgressBarUI`. A typo in the file `MAKE-IT-YOURS` tells people to hand-edit becomes an exception on the EDT during preferred size or paint.

On load failure, notify once with the exception message (it already names the field). Leave `ProgressBarUI` on the fallback `install()` saved, until a later load succeeds. If a good theme was cached earlier in the session, keep painting that theme instead of the platform bar.

Add a Gradle task next to `renderScreenshots` that runs `loadFromDirectory` on a chosen folder and prints the loader message. Point it at the bundled folder and at each `examples/themes/*` directory from `check`. The message should state that `theme.json` is the strict JSON `BrandJson` accepts: comments and trailing commas fail the parse.

Done when a fixture whose `indeterminateMode` is a value other than `BOUNCE` or `TRAVEL` still lets progress bars paint, the notification quotes the loader error, and the Gradle task exits non-zero with that text. A clean bundled folder exits zero.

### 3. One theme file, two IDE color schemes

Every track color committed in this repo is dark. `BrandLafListener` reinstalls the same colors after a look-and-feel change.

Add optional `light` and `dark` objects in `theme.json` that override track, border, and trail colors. A file that only has today's flat fields keeps painting those colors in both IDE themes, so current forks stay stable. On `lookAndFeelChanged`, select the matching object and repaint open bars through the existing `refreshOpenWindows()` walk.

When both objects exist, the headless sheet should show both. The placeholder can stay a single dark palette until someone picks light hex values; the schema and the switch are the work. Text colors from item 5 should live in the same objects once that field exists.

Done when one fixture with both objects produces two different screenshot cards, and switching the IDE look and feel changes the painted track without a restart.

### 4. Enable, disable, or point at a folder without a new zip

The individual path in `MAKE-IT-YOURS` is: copy a theme, edit JSON, `buildPlugin`, install the zip, repeat. `loadFromDirectory` already loads that folder for tests and for `renderScreenshots -Pbrandbar.theme=…`. `BrandThemeHolder.reload()` only calls `loadBundled()`.

Add a settings page:

- **Enabled**, default on. Off calls `uninstall()`. On calls `install()`.
- **Brand directory**, default empty. Empty keeps the classpath theme shipped inside the zip, which is the company path. A directory calls `loadFromDirectory`, then `refreshOpenWindows()`. A bad directory uses the failure path from item 2 and keeps the bundled theme.
- The directory sandbox in `DirectoryBrandSource` stays the loader for this path.

The installed plugin must still contain no `examples/` bytes. The setting points at a folder on disk; it does not embed fixtures.

Done when a running IDE can aim the setting at a copy of `examples/themes/sailboat`, paint that runner on the next frame, clear the setting and return to the placeholder, and turn the brand off and get the platform progress bar, without `buildPlugin`.

### 5. Choose where the runner sits, and color the percent text

`INSIDE_TRACK`, the 0.1.0 behavior, keeps the sprite fully inside the track and lets the trail width be a plain fraction of the bar. Percent text then sits on whatever trail colors the fork chose, in look-and-feel selection colors.

Add fields that default to today's behavior:

- `runnerAnchor`: `INSIDE_TRACK` (default) or `ON_FILL`. `ON_FILL` puts the runner's nose (the right edge while traveling right, the left edge while traveling left) on the trail's leading edge, clamped so the sprite is still fully inside the inner bounds at 0% and at 100%.
- `textColor` and `textColorOnTrail`, used when `isStringPainted` is true.

Lock both in `BrandBarGeometryTest`: `ON_FILL` nose equals the trail end at 25, 50, and 75 percent; `INSIDE_TRACK` keeps the current formulas. Screenshot the placeholder at 0, 50, and 100 for both anchors, plus one string-painted frame that uses the theme colors.

Done when the default placeholder overview matches the previous `INSIDE_TRACK` geometry, and the new cards show `ON_FILL` and themed text.

### 6. Run the timer only while the bar is indeterminate and animation is wanted

Each indeterminate UI starts a repeating Swing timer in `startAnimationTimer`. `stopAnimationTimer` runs from `uninstallUI` and when the timer is replaced. Nothing consults an IDE animation preference. `BrandActivationListener` only handles activation.

When the IDE is configured to reduce or disable UI animation, skip the timer and paint one stable segment from the current `IndeterminateState`. Bind that to the platform's real preference on 2024.3; keep the check behind a small function tests can force on. When a bar leaves the indeterminate state, or its UI is uninstalled, the timer is stopped and nulled.

Done when a test with animation forced off produces two identical paints, and a test that sets `indeterminate` back to false asserts the timer reference is null.

### 7. One fixture that uses the schema the other examples skip

`MAKE-IT-YOURS` says to copy an example folder. Every example is `BOUNCE`, with a mirrored runner and no trail tile. Dedicated reverse runners, `TRAVEL`, and trail tiles are covered by `BrandThemeTest` and, for travel, by `modeOverride` in the screenshot renderer. They are absent from the folder a person is told to copy.

Add one original fixture (its own `SOURCES.md`, same rules as sailboat and beer) whose JSON sets `indeterminateMode` to `TRAVEL`, sets `reverseRunnerImage`, and sets `trailImage`. Register it in `EXPECTED_SLUGS`. Teach the gallery renderer to honor the file's indeterminate mode for that theme's indeterminate frames instead of forcing both modes over it. Keep the zip guard green.

Original art only. PR #17 removed a real-company fixture before this repo was public; another trademark palette is a worse use of this slot than a folder that shows the unused fields.

Done when `renderExampleScreenshots` writes that theme's indeterminate frames from its JSON mode, the reverse runner is visible on a left-facing frame, the trail tile is visible on a determinate frame, and `verifyDistributionExcludesExamples` passes.

### 8. Make the company zip match the files the guide tells people to edit

`MAKE-IT-YOURS` edits plugin id, name, and vendor in `plugin.xml` and id and name again in `intellijPlatform.pluginConfiguration`. Those copies can drift. `<change-notes>` is a single 0.1.0 bullet. The README still names Gradle 9.8.1 while `gradle/wrapper/gradle-wrapper.properties` is 9.9.2.

Fail `check` when the Gradle id or name disagrees with `plugin.xml`. Offer one property set (or one task) that writes both, so a fork has a single place to type the company id. When the README is next edited, cite the wrapper version that is actually in the repo. Add the next release's notes to `<change-notes>` when that release exists; this roadmap is not a release.

Distribution for a company stays a repository they host. Extend `MAKE-IT-YOURS` with the `updatePlugins.xml` layout IntelliJ expects for a custom plugin repository, and say how a fork should set `pluginRepositoryUrl` at that feed. That is the shipping doc. It is not JetBrains Marketplace publishing, and it does not add signing.

Done when a deliberate id mismatch fails `check`, the README's Gradle sentence matches the wrapper, and the company guide shows a private-repository directory layout a fork can copy.

## Later

**Sprite frames and a raster cache.** A runner is one SVG or one static raster. Indeterminate mode repaints on every `frameIntervalMs`, and each paint re-renders the SVG through jsvg. Add an optional frame list and frame duration in `theme.json`, and cache the sprite for a size, user scale, and flip. The default remains one image, so 0.1.0 folders stay valid. This is the piece that lets a sailboat or a pint move. It waits until items 1–5, so the work goes into a bar the IDE is actually showing.

**More than one saved theme.** The holder is a single cached theme for the whole IDE. After item 4, add named themes and an optional per-project choice. One painter, one active theme.

**Right-to-left.** Determinate fill starts at `innerBounds.x` and grows right. `TRAVEL` faces right. For a right-to-left component, grow the trail from the right and default travel to the left. Write down how that interacts with `flipRunnerOnReverse` and `reverseRunnerImage`, so a wordmark is mirrored only when the theme asked for a mirror.

**Contrast.** The repo has an `accessibility` label. The painter has no contrast check. Extend the item 2 task to warn when trail-against-track, or text-against-trail, is under a ratio the task names. Keep the control a real `JProgressBar` with a real value so the percent stays available to assistive tech. On a high-contrast IDE theme, allow platform track colors and still draw the runner.

**A support matrix past the verifier list.** Stable verification covers IDEA Community, IDEA Ultimate, PyCharm, and WebStorm. The booted smoke test is IDEA Community only. EAP verification on pull requests is Community and Ultimate and is allowed to fail; the weekly watch is not. An open `untilBuild` plus `com.intellij.modules.platform` means the zip can load in other IntelliJ-based products. Loading is a weaker claim than "the indicator you watch is branded." After the item 1 probe exists, boot one non-IDEA product with it, and write down whether Rider, CLion, GoLand, DataGrip, Gateway, and Android Studio are part of the promise.

**Indeterminate motion past the modulo jump.** `TRAVEL` wraps by jumping. The segment is a short piece tied to the runner center, not a trail along the whole track. Later fields can ease `stepPx` near the ends, wrap the segment without a pop, or paint a full-track trail under a moving runner. Leave `BOUNCE` and `TRAVEL` byte-compatible until those are new fields or new modes.

**Asset warnings.** Any SVG jsvg accepts, and any raster `ImageIO` reads, will load. `MAKE-IT-YOURS` asks for a small file and a runner around 32×24 logical pixels, and the loader never measures that. Warn from the item 2 task on file size, pixel size, and a raster runner with no `@2x` sibling.

**Marketplace, as a decision rather than a default.** Nothing in `build.gradle.kts` publishes. The product in the README is a template and a private zip. Listing the placeholder publicly is a separate choice: original art only, the attribution line in the listing text, examples still absent from the zip, and an explicit `untilBuild` policy. Company forks keep their own repository either way.

**A lock for company builds.** Item 4's directory box is for a person iterating locally. A company image may need that box hidden so every machine paints the bundled folder. Add the lock when a fork asks for it, after the setting exists.

## Leave alone

- Nyan Cat, IKun, and any other progress-bar plugin's code, class names, comments, or artwork. The clean-room section of the README is a product constraint.
- Putting `examples/themes` into the plugin zip, including a file that merely matches an example by hash.
- Removing `NOTICE` or the "Based on Brand Bar by Will Craig" line from redistributions.
- A drawing tool or a visual theme editor. The brand folder is the format.
- Swapping `BrandJson` for another JSON library as its own project. jsvg is already the extra runtime dependency. Replace the parser only if item 2 hits real theme files the current errors cannot explain.
- Turning this upstream into a gallery of downloadable brands. Fixtures stay test and screenshot inputs.

## What this document is not

`plugin.xml` `<change-notes>` is the shipped history, and that history is 0.1.0. This roadmap is the order of work after that. It is not a changelog and not a second release.
