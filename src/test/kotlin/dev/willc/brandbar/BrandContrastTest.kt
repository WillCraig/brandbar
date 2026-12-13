package dev.willc.brandbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class BrandContrastTest {
    private val examplesRoot: Path = System.getProperty("brandbar.examples.dir")
        ?.takeIf { it.isNotBlank() }
        ?.let { Path.of(it) }
        ?: Path.of("examples/themes")

    private class StubSprite : BrandSprite {
        override val logicalWidth: Int = 8
        override val logicalHeight: Int = 8

        override fun paint(
            g: Graphics2D,
            x: Int,
            y: Int,
            width: Int,
            height: Int,
            flipHorizontal: Boolean,
        ) = Unit

        override fun toBufferedImage(
            width: Int,
            height: Int,
            scale: Double,
            flipHorizontal: Boolean,
        ): BufferedImage = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
    }

    private fun theme(
        name: String = "Contrast Probe",
        trailColors: List<Color>,
        trackColor: Color,
        textColor: Color? = null,
        textColorOnTrail: Color? = null,
        light: BrandPalette? = null,
        dark: BrandPalette? = null,
    ): BrandTheme = BrandTheme(
        name = name,
        runner = StubSprite(),
        reverseRunner = null,
        flipRunnerOnReverse = true,
        trailTile = null,
        trailColors = trailColors,
        trailStyle = TrailStyle.STRIPES,
        trackColor = trackColor,
        borderColor = trackColor,
        barHeightPx = 20,
        trailHeightPx = 10,
        cornerRadiusPx = 6,
        indeterminateMode = IndeterminateMode.BOUNCE,
        frameIntervalMs = 32,
        stepPx = 4,
        indeterminateSegmentRatio = 0.35,
        textColor = textColor,
        textColorOnTrail = textColorOnTrail,
        light = light,
        dark = dark,
    )

    @Test
    fun wcagLuminanceAndRatioForKnownColors() {
        assertEquals(0.0, BrandContrast.relativeLuminance(Color.BLACK), 1e-9)
        assertEquals(1.0, BrandContrast.relativeLuminance(Color.WHITE), 1e-9)
        assertEquals(21.0, BrandContrast.contrastRatio(Color.BLACK, Color.WHITE), 0.01)
        assertEquals(1.0, BrandContrast.contrastRatio(Color.BLACK, Color.BLACK), 1e-9)
        // The strix-works pair that motivated this check: near-black slate on near-black track.
        val strixTrack = Color(0x03, 0x07, 0x12)
        val strixTrail = Color(0x11, 0x18, 0x27)
        assertEquals(1.13, BrandContrast.contrastRatio(strixTrack, strixTrail), 0.02)
        assertEquals("#14B8A6", BrandContrast.formatHex(Color(0x14, 0xB8, 0xA6)))
        assertEquals("#8014B8A6", BrandContrast.formatHex(Color(0x14, 0xB8, 0xA6, 0x80)))
    }

    @Test
    fun warningsNameThemeBothColorsAndRatioForTrailTextAndTextOnTrail() {
        val probe = theme(
            trailColors = listOf(Color(0x11, 0x11, 0x11), Color.WHITE),
            trackColor = Color.BLACK,
            textColor = Color(0x22, 0x22, 0x22),
            textColorOnTrail = Color(0x11, 0x11, 0x11),
        )

        val warnings = BrandContrast.warningsFor(probe)

        assertEquals(3, warnings.size)
        val trailWarning = warnings.single { it.foregroundField == "trailColors[0]" }
        assertTrue(trailWarning.message, trailWarning.message.contains("Contrast Probe"))
        assertTrue(trailWarning.message, trailWarning.message.contains("trailColors[0] #111111 vs trackColor #000000"))
        assertTrue(trailWarning.message, trailWarning.message.contains("below 3.00:1"))
        val textWarning = warnings.single { it.foregroundField == "textColor" }
        assertTrue(textWarning.message, textWarning.message.contains("textColor #222222 vs trackColor #000000"))
        assertTrue(textWarning.message, textWarning.message.contains("below 4.50:1"))
        val textOnTrailWarning = warnings.single { it.foregroundField == "textColorOnTrail" }
        assertTrue(
            textOnTrailWarning.message,
            textOnTrailWarning.message.contains("textColorOnTrail #111111 vs trailColors[0] #111111"),
        )
        assertTrue(textOnTrailWarning.message, textOnTrailWarning.message.contains("below 4.50:1"))
        // The white trail passes against the black track, so it earns no warning.
        assertTrue(warnings.none { it.foregroundField == "trailColors[1]" })
    }

    @Test
    fun passingThemeHasNoWarnings() {
        val probe = theme(
            trailColors = listOf(Color.WHITE),
            trackColor = Color.BLACK,
            textColor = Color.WHITE,
            textColorOnTrail = Color.BLACK,
        )
        assertTrue(BrandContrast.warningsFor(probe).toString(), BrandContrast.warningsFor(probe).isEmpty())
    }

    @Test
    fun darkPaletteOverrideIsCheckedAndLabelled() {
        val probe = theme(
            trailColors = listOf(Color.WHITE),
            trackColor = Color.BLACK,
            dark = BrandPalette(trackColor = Color.WHITE),
        )

        val warnings = BrandContrast.warningsFor(probe)

        assertEquals(1, warnings.size)
        assertEquals("dark", warnings.single().schemeLabel)
        assertTrue(warnings.single().message, warnings.single().message.contains("(dark)"))
        assertTrue(
            warnings.single().message,
            warnings.single().message.contains("trailColors[0] #FFFFFF vs trackColor #FFFFFF"),
        )
    }

    @Test
    fun translucentTrailIsCompositedOverTrackBeforeChecking() {
        // Raw white would pass 21:1 against black; at ~30% alpha over the track it does not.
        val probe = theme(
            trailColors = listOf(Color(255, 255, 255, 76)),
            trackColor = Color.BLACK,
        )
        val warnings = BrandContrast.warningsFor(probe)
        assertEquals(1, warnings.size)
        assertTrue(warnings.single().message, warnings.single().minimum == BrandContrast.MIN_TRAIL_CONTRAST)
    }

    @Test
    fun committedBundledAndExampleThemesPassContrast() {
        val bundled = BrandThemeLoader.loadBundled()
        val bundledWarnings = BrandContrast.warningsFor(bundled)
        assertTrue("bundled theme: $bundledWarnings", bundledWarnings.isEmpty())

        val slugs = Files.list(examplesRoot).use { stream ->
            stream.filter { Files.isDirectory(it) }.map { it.fileName.toString() }.sorted().toList()
        }
        assertTrue("examples/themes must exist at $examplesRoot", slugs.isNotEmpty())
        for (slug in slugs) {
            val theme = BrandThemeLoader.loadFromDirectory(examplesRoot.resolve(slug))
            val warnings = BrandContrast.warningsFor(theme)
            assertTrue("$slug: ${warnings.map { it.message }}", warnings.isEmpty())
        }
    }

    @Test
    fun folderCheckReportsWarningsButStillLoadsTheTheme() {
        val dir = Files.createTempDirectory("brandbar-contrast-check")
        try {
            val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            try {
                graphics.color = Color(0x14, 0xB8, 0xA6)
                graphics.fillRect(0, 0, 8, 8)
            } finally {
                graphics.dispose()
            }
            ImageIO.write(image, "PNG", dir.resolve("runner.png").toFile())
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Low Contrast",
                  "runnerImage": "runner.png",
                  "trailColors": ["#111827"],
                  "trackColor": "#030712"
                }
                """.trimIndent(),
            )

            val result = BrandFolderCheck.check(dir)

            assertTrue(result.detail, result.ok)
            assertEquals(1, result.warnings.size)
            assertTrue(result.warnings.single(), result.warnings.single().contains("Low Contrast"))
            assertTrue(result.warnings.single(), result.warnings.single().contains("#111827"))
            assertTrue(result.warnings.single(), result.warnings.single().contains("#030712"))
            assertTrue(result.warnings.single(), result.warnings.single().contains("below 3.00:1"))

            val bundled = BrandFolderCheck.check(Path.of("src/main/resources/brand"))
            assertTrue(bundled.detail, bundled.ok)
            assertTrue("bundled warnings: ${bundled.warnings}", bundled.warnings.isEmpty())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
