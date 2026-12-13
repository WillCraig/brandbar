package dev.willc.brandbar

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.Dimension
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import javax.imageio.ImageIO
import javax.swing.JProgressBar
import javax.swing.UIManager

class BrandThemeHolderTest {
    private var previousUiValue: Any? = null
    private var previousClassMapping: Any? = null

    @Before
    fun captureDefaults() {
        val defaults = UIManager.getDefaults()
        previousUiValue = defaults[BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY]
        previousClassMapping = defaults[BrandProgressBarUI::class.java.name]
        BrandThemeHolder.resetForTests()
    }

    @After
    fun restoreDefaults() {
        BrandProgressBarInstaller.uninstall()
        BrandThemeHolder.resetForTests()
        val defaults = UIManager.getDefaults()
        if (previousUiValue != null) {
            defaults[BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY] = previousUiValue
        } else {
            defaults.remove(BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY)
        }
        if (previousClassMapping != null) {
            defaults[BrandProgressBarUI::class.java.name] = previousClassMapping
        } else {
            defaults.remove(BrandProgressBarUI::class.java.name)
        }
    }

    @Test
    fun badIndeterminateModeLeavesPlatformBarsPaintableAndNotifiesOnce() {
        val failure = BrandThemeException(
            "Invalid value 'SPIN' for 'indeterminateMode' in theme.json; expected one of BOUNCE, TRAVEL",
        )
        val notices = mutableListOf<String>()
        BrandThemeHolder.loadBundledTheme = { throw failure }
        BrandThemeHolder.failureNotifier = { message -> notices.add(message) }

        BrandProgressBarInstaller.install()
        BrandProgressBarInstaller.install()

        assertEquals(listOf(failure.message), notices)
        assertFalse(UIManager.get(BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY) == BrandProgressBarUI::class.java.name)

        val bar = JProgressBar(0, 100).apply {
            value = 40
            size = Dimension(180, 22)
            preferredSize = size
        }
        assertFalse(bar.ui is BrandProgressBarUI)
        val preferred = bar.preferredSize
        assertTrue(preferred.width > 0 && preferred.height > 0)
        val image = BufferedImage(bar.width, bar.height.coerceAtLeast(1), BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            bar.paint(graphics)
        } finally {
            graphics.dispose()
        }
    }

    @Test
    fun failedReloadKeepsTheCachedThemeOnTheBrandPainter() {
        assertTrue(BrandThemeHolder.ensureLoaded())
        val cached = BrandThemeHolder.theme
        BrandProgressBarInstaller.install()

        val notices = mutableListOf<String>()
        BrandThemeHolder.failureNotifier = { message -> notices.add(message) }
        BrandThemeHolder.loadBundledTheme = {
            throw BrandThemeException(
                "Invalid value 'SPIN' for 'indeterminateMode' in theme.json; expected one of BOUNCE, TRAVEL",
            )
        }
        assertFalse(BrandThemeHolder.reload())
        assertFalse(BrandThemeHolder.reload())
        BrandProgressBarInstaller.install()

        assertEquals(1, notices.size)
        assertTrue(notices.single().contains("indeterminateMode"))
        assertTrue(BrandThemeHolder.theme === cached)

        val bar = JProgressBar(0, 100).apply {
            value = 70
            size = Dimension(200, 24)
            preferredSize = size
        }
        assertTrue(bar.ui is BrandProgressBarUI)
        val image = BufferedImage(bar.width, bar.height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            bar.paint(graphics)
        } finally {
            graphics.dispose()
        }
        assertTrue(
            "Cached theme should still paint its trail",
            containsColor(image, Color(0x0D, 0x94, 0x88)),
        )
    }

    @Test
    fun strictJsonCommentsAndTrailingCommasFailTheParse() {
        val commented = tempTheme(
            """
            {
              "name": "Commented",
              // not allowed
              "runnerImage": "runner.png",
              "trailColors": ["#14B8A6"]
            }
            """.trimIndent(),
        )
        val trailingComma = tempTheme(
            """
            {
              "name": "Trailing",
              "runnerImage": "runner.png",
              "trailColors": ["#14B8A6"],
            }
            """.trimIndent(),
        )
        try {
            val commentResult = BrandFolderCheck.check(commented)
            val commaResult = BrandFolderCheck.check(trailingComma)
            assertFalse(commentResult.ok)
            assertFalse(commaResult.ok)
            assertTrue(commentResult.detail.contains(BRAND_JSON_STRICT_MESSAGE))
            assertTrue(commaResult.detail.contains(BRAND_JSON_STRICT_MESSAGE))
            assertTrue(commentResult.detail.contains("FAIL"))
            assertTrue(commaResult.detail.contains("FAIL"))
        } finally {
            commented.toFile().deleteRecursively()
            trailingComma.toFile().deleteRecursively()
        }
    }

    @Test
    fun badModeFolderFailsTheCheckerAndCleanBundledFolderPasses() {
        val broken = tempTheme(
            """
            {
              "name": "Spin",
              "runnerImage": "runner.png",
              "trailColors": ["#14B8A6"],
              "indeterminateMode": "SPIN"
            }
            """.trimIndent(),
        )
        try {
            val brokenResult = BrandFolderCheck.check(broken)
            assertFalse(brokenResult.ok)
            assertTrue(brokenResult.detail.contains("indeterminateMode"))
            assertTrue(brokenResult.detail.contains("SPIN"))
            assertTrue(brokenResult.detail.contains(BRAND_JSON_STRICT_MESSAGE))

            val bundled = BrandFolderCheck.check(Path.of("src/main/resources/brand"))
            assertTrue(bundled.detail, bundled.ok)
        } finally {
            broken.toFile().deleteRecursively()
        }
    }

    @Test
    fun unreadableThemeFileFailsTheCheckerWithAFailLine() {
        val dir = tempTheme(
            """
            {
              "name": "Unreadable",
              "runnerImage": "runner.png",
              "trailColors": ["#112233"]
            }
            """.trimIndent(),
        )
        val themeJson = dir.resolve("theme.json")
        try {
            makeUnreadable(themeJson)
            Assume.assumeFalse(
                "theme.json is still readable (running as root?)",
                Files.isReadable(themeJson),
            )

            val result = BrandFolderCheck.check(dir)

            assertFalse(result.ok)
            assertTrue(result.detail, result.detail.contains("FAIL"))
            assertTrue(result.detail, result.detail.contains(dir.toAbsolutePath().toString()))
            assertTrue(result.detail, result.detail.contains("AccessDeniedException"))
            assertTrue(result.detail, result.detail.contains("theme.json"))
            assertTrue(result.detail, result.detail.contains(BRAND_JSON_STRICT_MESSAGE))
        } finally {
            makeReadable(themeJson)
            dir.toFile().deleteRecursively()
        }
    }

    private fun makeUnreadable(path: Path) {
        try {
            Files.setPosixFilePermissions(path, emptySet())
        } catch (_: Exception) {
            path.toFile().setReadable(false, false)
        }
    }

    private fun makeReadable(path: Path) {
        try {
            Files.setPosixFilePermissions(
                path,
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            )
        } catch (_: Exception) {
            path.toFile().setReadable(true, false)
            path.toFile().setWritable(true, false)
        }
    }

    private fun tempTheme(json: String): Path {
        val dir = Files.createTempDirectory("brandbar-folder-check")
        val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = Color(0x14, 0xB8, 0xA6)
            graphics.fillRect(0, 0, 8, 8)
        } finally {
            graphics.dispose()
        }
        ImageIO.write(image, "PNG", dir.resolve("runner.png").toFile())
        Files.writeString(dir.resolve("theme.json"), json)
        return dir
    }

    private fun containsColor(image: BufferedImage, target: Color): Boolean {
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val pixel = Color(image.getRGB(x, y), true)
                val distance = kotlin.math.abs(pixel.red - target.red) +
                    kotlin.math.abs(pixel.green - target.green) +
                    kotlin.math.abs(pixel.blue - target.blue)
                if (pixel.alpha > 200 && distance <= 12) {
                    return true
                }
            }
        }
        return false
    }
}
