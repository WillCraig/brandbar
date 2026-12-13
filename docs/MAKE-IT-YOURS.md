# Make It Yours

Brand Bar is built to be rebranded. Forking needs no Kotlin changes: change
the files under `src/main/resources/brand/`, rebuild, and install.

## The brand folder

```text
src/main/resources/brand/
├── theme.json        # colors, dimensions, indeterminate animation
├── runner.svg        # runner graphic (.svg or .png; PNG may add runner@2x.png)
├── runner-*.svg      # optional animation frames listed in runnerFrames (same canvas size)
├── runner-left.svg   # optional dedicated reverse runner for BOUNCE mode
└── trail.png         # optional tiled trail pattern (optional trail@2x.png)
```

### Image rules

- Runner: SVG preferred (crisp at any scale), or PNG with a `@2x` HiDPI twin.
  Keep it small (tens of KB) and roughly 32×24 px logical size; it is scaled
  to the bar height at paint time.
- Trail image: horizontally tileable PNG/SVG, or omit it and use colors.
- File names must stay inside the brand folder (relative names only). At
  least one of `trailImage` / non-empty `trailColors` is required.

### `theme.json` fields

| Field | Meaning |
| --- | --- |
| `name` | Display name used in screenshot sheets and diagnostics. |
| `runnerImage` | Runner file (required, also when frames animate — point it at the first frame). |
| `runnerFrames` | Optional frame files, painted in order and wrapping; null/absent (default) paints the one static `runnerImage` exactly as before. |
| `frameDurationMs` (8–1000) | Ms per frame, advanced by the existing indeterminate timer; requires `runnerFrames`. Null advances one frame per `frameIntervalMs` tick. |
| `reverseRunnerImage` | Optional left-moving runner; if null and `flipRunnerOnReverse` is true, the runner (or current frame) is mirrored instead. A dedicated reverse runner replaces animated frames on the leftward leg. |
| `flipRunnerOnReverse` | Mirror the runner when it bounces back left. Set false for text logos. |
| `trailImage` / `trailColors` / `trailStyle` | Trail tile and/or `#RRGGBB`/`#AARRGGBB` colors, as `STRIPES` or `GRADIENT`. |
| `trackColor` / `borderColor` | Unfilled track and 1px border colors. |
| `barHeightPx` (8–128) / `trailHeightPx` (2–barHeight) / `cornerRadiusPx` (0–64) | Geometry, in logical px before IDE scaling. |
| `indeterminateMode` | `BOUNCE` (reverses end-to-end) or `TRAVEL` (wraps left-to-right). |
| `frameIntervalMs` (8–1000) / `stepPx` (1–128) / `indeterminateSegmentRatio` (0.05–0.95) | Animation timing, step, and moving-segment length. |
| `runnerAnchor` | `INSIDE_TRACK` (default) keeps the sprite inside the track. `ON_FILL` puts its nose on the trail's leading edge, still inside the bar at 0% and 100%. |
| `textColor` / `textColorOnTrail` | Optional percent-text colors on the unfilled track and on the trail. Omit them to keep the look-and-feel colors. |
| `light` / `dark` | Optional objects that override track, border, trail, and percent-text colors for that IDE scheme. A file with only the flat fields paints those colors in both themes. |

## Preview without opening an IDE

```bash
./gradlew renderScreenshots                              # bundled theme
./gradlew renderScreenshots -Pbrandbar.theme=examples/themes/netflix
./gradlew renderExampleScreenshots                       # all examples + gallery
```

Rendered PNGs land in `build/reports/screenshots/` and
`build/reports/example-screenshots/` (0, 25, 50, 75, 100%, plus indeterminate
frames and an overview sheet).

## Path 1: a company rebranding it

1. Fork this repo (or use it as a template).
2. Swap the art and colors in `src/main/resources/brand/` (see above); start
   from any folder in `examples/themes/` as a reference for the format.
3. Change the plugin identity in one place: `brandbar.plugin.id`,
   `brandbar.plugin.name`, `brandbar.plugin.vendor`,
   `brandbar.plugin.vendorEmail`, and `brandbar.plugin.vendorUrl` in
   `gradle.properties`. Then run `./gradlew writePluginIdentity`. That task
   writes `<id>`, `<name>`, and `<vendor>` in
   `src/main/resources/META-INF/plugin.xml`. `./gradlew check` fails when
   those values disagree with the properties. The Gradle
   `intellijPlatform.pluginConfiguration` block reads the same properties.
4. Keep the `NOTICE` file and add a visible
   **"Based on Brand Bar by Will Craig"** line to your plugin description —
   Apache-2.0 section 4(d) requires redistributions to keep `NOTICE`.
5. Run `./gradlew test renderScreenshots` and inspect the screenshots.
6. Build with `./gradlew buildPlugin` (zip in `build/distributions/`), then
   either install from disk on each machine or publish the zip to a private /
   custom plugin repository for your company's IDEs.

## Path 2: an individual making their own

1. Fork the repo, or just clone it.
2. Copy an example theme (for example `examples/themes/will-craig-personal/`,
   `examples/themes/peter-griffin/`, `examples/themes/sailboat/`, or
   `examples/themes/beer/`) into `src/main/resources/brand/`.
3. Edit `theme.json`, drop in your own images, preview headlessly (above).
4. Run `./gradlew buildPlugin`.
5. In your IDE: **Settings → Plugins → ⚙ → Install Plugin from Disk…** and
   pick the zip from `build/distributions/`.

That's it — one person, one folder, no Kotlin required.

## Point at a folder without a new zip

A running IDE can try a folder without `buildPlugin`:

1. Copy an example (for example `examples/themes/sailboat/`) somewhere you can edit.
   Leave `examples/` out of `src/main/resources/`. The setting points at a folder on disk;
   it does not copy those files into the plugin, and the zip still must not contain them.
2. Open **Settings → Appearance & Behavior → Brand Bar**.
3. **Enabled** defaults to on. Turn it off to restore the platform progress bar, and on to install the brand again.
4. **Brand directory** defaults to empty, which keeps the classpath theme shipped in the zip.
   Choose a folder to load it with the same directory sandbox as `loadFromDirectory`, then open bars repaint.
   A folder that fails to load notifies with the loader error and keeps the bundled theme.

Building a zip is still how a company ships that folder inside the plugin (Path 1).

## A custom plugin repository

A company install can point IntelliJ at a feed you host. This is not
JetBrains Marketplace publishing, and it does not sign the zip.

Put `updatePlugins.xml` next to the zip from `./gradlew buildPlugin`:

```text
plugins/
├── updatePlugins.xml
└── brandbar-1.0.0.zip
```

```xml
<?xml version="1.0" encoding="UTF-8"?>
<plugins>
  <plugin id="com.example.brandbar" url="brandbar-1.0.0.zip" version="1.0.0">
    <idea-version since-build="243"/>
    <name>Example Brand Bar</name>
    <vendor email="plugins@example.com" url="https://example.com">Example</vendor>
  </plugin>
</plugins>
```

`id` is the plugin id from `brandbar.plugin.id`. `version` is the `version` in
`gradle.properties`. `since-build` stays `243` unless you change it in both
`plugin.xml` and `build.gradle.kts`. `url` is the zip, relative to
`updatePlugins.xml` or an absolute `https://` URL.

Host that file at an `https://` URL. In the IDE: **Settings → Plugins → ⚙ →
Manage Plugin Repositories…** and add the URL of `updatePlugins.xml`. In the
fork, set `pluginRepositoryUrl` in `gradle.properties` to that same URL.

## License and attribution

Brand Bar is licensed under Apache-2.0 (see `LICENSE`). Under section 4(d),
anyone who redistributes it — including forks and rebranded builds — must
keep the attribution in `NOTICE`. Please also keep a visible
"Based on Brand Bar by Will Craig" line in your plugin description.
