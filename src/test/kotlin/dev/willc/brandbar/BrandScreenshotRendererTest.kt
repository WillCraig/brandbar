package dev.willc.brandbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import javax.imageio.ImageIO

class BrandScreenshotRendererTest {
    @Test
    fun rendersDeterminateAndIndeterminatePngScreenshots() {
        val configuredDir = System.getProperty("brandbar.screenshots.dir")
        val outputDir = if (!configuredDir.isNullOrBlank()) {
            Path.of(configuredDir)
        } else {
            Files.createTempDirectory("brandbar-screenshots")
        }

        val written = BrandScreenshotRenderer.renderAll(outputDir)
        assertEquals(11, written.size)

        val hashes = mutableSetOf<String>()
        for (path in written) {
            assertTrue("Expected screenshot file at $path", Files.isRegularFile(path))
            assertTrue("Expected non-empty PNG at $path", Files.size(path) > 256)
            val decoded = ImageIO.read(path.toFile())
            assertTrue("Expected valid PNG dimensions for $path", decoded != null && decoded.width >= 800 && decoded.height >= 100)
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(Files.readAllBytes(path))
                .joinToString("") { "%02x".format(it) }
            hashes += digest
        }

        assertEquals(
            "Every rendered determinate and indeterminate screenshot should be visually distinct",
            written.size,
            hashes.size,
        )
    }

    @Test
    fun placeholderCardsShowOnFillAndThemedPercentText() {
        val outputDir = Files.createTempDirectory("brandbar-anchor-cards")
        try {
            val written = BrandScreenshotRenderer.renderAll(outputDir, includeAnchorCards = true)
            val byName = written.associateBy { it.fileName.toString() }
            for (name in listOf("on-fill-000.png", "on-fill-050.png", "on-fill-100.png", "string-themed.png")) {
                assertTrue("Missing $name", byName.containsKey(name))
            }
            val inside = Files.readAllBytes(byName.getValue("determinate-050.png"))
            val onFill = Files.readAllBytes(byName.getValue("on-fill-050.png"))
            assertFalse(inside.contentEquals(onFill))

            val themed = ImageIO.read(byName.getValue("string-themed.png").toFile())
            assertTrue(containsColor(themed, Color(0xFF, 0x00, 0xAA)))
            assertTrue(containsColor(themed, Color(0xCC, 0xFF, 0x00)))

            val plainDir = Files.createTempDirectory("brandbar-anchor-plain")
            try {
                val plain = BrandScreenshotRenderer.renderAll(plainDir)
                val overviewWithCards = Files.readAllBytes(byName.getValue("brandbar-overview.png"))
                val overviewPlain = Files.readAllBytes(
                    plain.first { it.fileName.toString() == "brandbar-overview.png" },
                )
                assertTrue(overviewWithCards.contentEquals(overviewPlain))
            } finally {
                plainDir.toFile().deleteRecursively()
            }
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun dualPaletteSheetShowsTwoDifferentSchemeCards() {
        val lightTrack = Color(0xFD, 0xE0, 0x47)
        val darkTrack = Color(0x7C, 0x3A, 0xED)
        val theme = BrandThemeLoader.loadBundled().copy(
            light = BrandPalette(trackColor = lightTrack),
            dark = BrandPalette(trackColor = darkTrack),
        )
        val outputDir = Files.createTempDirectory("brandbar-schemes")
        val flatDir = Files.createTempDirectory("brandbar-schemes-flat")
        try {
            val written = BrandScreenshotRenderer.renderAll(outputDir, theme)
            val byName = written.associateBy { it.fileName.toString() }
            assertTrue(byName.containsKey("scheme-light.png"))
            assertTrue(byName.containsKey("scheme-dark.png"))
            val lightBytes = Files.readAllBytes(byName.getValue("scheme-light.png"))
            val darkBytes = Files.readAllBytes(byName.getValue("scheme-dark.png"))
            assertFalse(lightBytes.contentEquals(darkBytes))

            val lightImage = ImageIO.read(byName.getValue("scheme-light.png").toFile())
            val darkImage = ImageIO.read(byName.getValue("scheme-dark.png").toFile())
            assertTrue(containsColor(lightImage, lightTrack))
            assertTrue(containsColor(darkImage, darkTrack))

            val flat = BrandScreenshotRenderer.renderAll(flatDir, theme.copy(light = null, dark = null))
            val dualOverview = ImageIO.read(byName.getValue("brandbar-overview.png").toFile())
            val flatOverview = ImageIO.read(flat.first { it.fileName.toString() == "brandbar-overview.png" }.toFile())
            assertTrue(dualOverview.height > flatOverview.height)
        } finally {
            outputDir.toFile().deleteRecursively()
            flatDir.toFile().deleteRecursively()
            BrandColorScheme.resetForTests()
        }
    }

    private fun containsColor(image: BufferedImage, target: Color): Boolean {
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val pixel = Color(image.getRGB(x, y), true)
                val distance = kotlin.math.abs(pixel.red - target.red) +
                    kotlin.math.abs(pixel.green - target.green) +
                    kotlin.math.abs(pixel.blue - target.blue)
                if (pixel.alpha > 80 && distance <= 48) {
                    return true
                }
            }
        }
        return false
    }
}
