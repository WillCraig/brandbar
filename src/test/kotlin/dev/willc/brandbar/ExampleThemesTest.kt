package dev.willc.brandbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class ExampleThemesTest {
    private val examplesRoot: Path = System.getProperty("brandbar.examples.dir")
        ?.takeIf { it.isNotBlank() }
        ?.let { Path.of(it) }
        ?: Path.of("examples/themes")

    companion object {
        val EXPECTED_SLUGS = listOf(
            "anthropic",
            "apple",
            "beer",
            "cursor",
            "google",
            "lantern",
            "medical-mutual",
            "meta",
            "netflix",
            "peter-griffin",
            "sailboat",
            "sherwin-williams",
            "strix-works",
            "union-home-mortgage",
            "will-craig-personal",
        )
    }

    @Test
    fun everyExpectedExampleThemeExistsAndLoads() {
        assertTrue("examples/themes must exist at $examplesRoot", Files.isDirectory(examplesRoot))
        val found = Files.list(examplesRoot).use { stream ->
            stream.filter { Files.isDirectory(it) }.map { it.fileName.toString() }.sorted().toList()
        }
        assertEquals(EXPECTED_SLUGS, found)
        for (slug in EXPECTED_SLUGS) {
            val dir = examplesRoot.resolve(slug)
            val theme = BrandThemeLoader.loadFromDirectory(dir)
            assertTrue("$slug: name blank", theme.name.isNotBlank())
            assertTrue("$slug: runner empty", theme.runner.logicalWidth > 0 && theme.runner.logicalHeight > 0)
            assertTrue("$slug: no trail", theme.trailTile != null || theme.trailColors.isNotEmpty())
            assertTrue("$slug: missing SOURCES.md", Files.isRegularFile(dir.resolve("SOURCES.md")))
        }
        val lantern = BrandThemeLoader.loadFromDirectory(examplesRoot.resolve("lantern"))
        assertEquals(IndeterminateMode.TRAVEL, lantern.indeterminateMode)
        assertTrue(lantern.reverseRunner != null)
        assertTrue(lantern.trailTile != null)
    }

    @Test
    fun examplesAreOutsidePluginResources() {
        val bundled = Path.of("src/main/resources/brand")
        for (slug in EXPECTED_SLUGS) {
            assertTrue("$slug leaked into plugin resources", !Files.exists(bundled.resolve(slug)))
        }
    }

    @Test
    fun rendersGalleryWithFramePerTheme() {
        val out = Files.createTempDirectory("brandbar-gallery")
        val written = BrandScreenshotRenderer.renderGallery(out, examplesRoot)
        assertTrue(Files.isRegularFile(out.resolve("gallery-overview.png")))
        for (slug in EXPECTED_SLUGS) {
            val frames = if (slug == "lantern") {
                listOf(
                    "determinate-000.png", "determinate-025.png", "determinate-050.png",
                    "determinate-075.png", "determinate-100.png",
                    "indeterminate-travel-1.png", "indeterminate-travel-2.png",
                    "reverse-runner.png",
                )
            } else {
                listOf(
                    "determinate-000.png", "determinate-025.png", "determinate-050.png",
                    "determinate-075.png", "determinate-100.png",
                    "indeterminate-bounce-1.png",
                )
            }
            for (frame in frames) {
                val p = out.resolve(slug).resolve(frame)
                assertTrue("missing $p", Files.isRegularFile(p) && Files.size(p) > 256)
                assertTrue(ImageIO.read(p.toFile()) != null)
            }
        }
        val lanternDir = out.resolve("lantern")
        assertFalse(Files.exists(lanternDir.resolve("indeterminate-bounce-1.png")))
        val determinate = ImageIO.read(lanternDir.resolve("determinate-050.png").toFile())
        val reverse = ImageIO.read(lanternDir.resolve("reverse-runner.png").toFile())
        assertTrue("trail tile should be visible", containsColor(determinate, Color(0xFF, 0x2D, 0x95)))
        assertTrue("reverse runner should be visible", containsColor(reverse, Color(0x7B, 0x2C, 0xBF)))
        assertFalse(containsColor(determinate, Color(0x7B, 0x2C, 0xBF)))
        assertTrue(written.size >= EXPECTED_SLUGS.size * 6)
    }

    private fun containsColor(image: BufferedImage, target: Color): Boolean {
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val pixel = Color(image.getRGB(x, y), true)
                val distance = kotlin.math.abs(pixel.red - target.red) +
                    kotlin.math.abs(pixel.green - target.green) +
                    kotlin.math.abs(pixel.blue - target.blue)
                if (pixel.alpha > 180 && distance <= 36) {
                    return true
                }
            }
        }
        return false
    }
}
