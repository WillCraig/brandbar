package dev.willc.brandbar

import com.intellij.util.xmlb.XmlSerializer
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

class BrandBarSettingsTest {
    private val examplesRoot: Path = System.getProperty("brandbar.examples.dir")
        ?.let(Path::of)
        ?: Path.of("examples/themes")
    private val sailboatDirectory: Path = examplesRoot.resolve("sailboat")
    private val sailboatName = "Sailboat — Moby-Dick style (example)"

    private var previousUiValue: Any? = null
    private var previousClassMapping: Any? = null

    @Before
    fun captureDefaults() {
        val defaults = UIManager.getDefaults()
        previousUiValue = defaults[BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY]
        previousClassMapping = defaults[BrandProgressBarUI::class.java.name]
        BrandThemeHolder.resetForTests()
        BrandBarPreferences.resetForTests()
    }

    @After
    fun restoreDefaults() {
        BrandProgressBarInstaller.uninstall()
        BrandThemeHolder.resetForTests()
        BrandBarPreferences.resetForTests()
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
    fun disablingUninstallsTheBrandUiAndEnablingInstallsItAgain() {
        BrandProgressBarInstaller.install()
        assertTrue(JProgressBar().ui is BrandProgressBarUI)

        BrandBarPreferences.apply(enabled = false, brandDirectory = "")
        assertFalse(JProgressBar().ui is BrandProgressBarUI)

        // Look-and-feel and activation listeners call install() again. Disabled stays off.
        BrandProgressBarInstaller.install()
        assertFalse(JProgressBar().ui is BrandProgressBarUI)

        BrandBarPreferences.apply(enabled = true, brandDirectory = "")
        assertTrue(JProgressBar().ui is BrandProgressBarUI)
        assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)
    }

    @Test
    fun blankBrandDirectoryKeepsTheBundledClasspathTheme() {
        BrandBarPreferences.apply(enabled = true, brandDirectory = "  ")
        assertEquals("", BrandBarPreferences.brandDirectory)
        assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)
        assertEquals("Brand Bar Placeholder", BrandThemeLoader.loadBundled().name)
    }

    @Test
    fun validDirectoryLoadsFromDiskRefreshesWindowsAndPaintsThatRunner() {
        var refreshes = 0
        BrandBarPreferences.refreshWindows = { refreshes++ }

        BrandBarPreferences.apply(enabled = true, brandDirectory = sailboatDirectory.toString())

        assertEquals(sailboatName, BrandThemeHolder.theme.name)
        assertEquals(1, refreshes)
        assertEquals("Brand Bar Placeholder", BrandThemeLoader.loadBundled().name)

        val bar = JProgressBar(0, 100).apply {
            value = 40
            size = Dimension(320, 36)
            preferredSize = size
        }
        assertTrue(bar.ui is BrandProgressBarUI)
        val image = paint(bar)
        assertTrue(
            "Sailboat runner hull should be painted from the directory theme",
            containsColor(image, Color(0x4A, 0x37, 0x28)),
        )
        assertTrue(
            "Sailboat track should replace the placeholder track",
            containsColor(image, Color(0x06, 0x1A, 0x2B)),
        )
    }

    @Test
    fun clearingTheDirectoryReturnsToTheBundledTheme() {
        BrandBarPreferences.apply(enabled = true, brandDirectory = sailboatDirectory.toString())
        assertEquals(sailboatName, BrandThemeHolder.theme.name)

        BrandBarPreferences.apply(enabled = true, brandDirectory = "")

        assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)
        val bar = JProgressBar(0, 100).apply {
            value = 70
            size = Dimension(220, 28)
            preferredSize = size
        }
        val image = paint(bar)
        assertTrue(containsColor(image, Color(0x0D, 0x94, 0x88)))
        assertFalse(containsColor(image, Color(0x06, 0x1A, 0x2B)))
    }

    @Test
    fun badDirectoryNotifiesOnceAndKeepsTheBundledTheme() {
        val broken = tempTheme(
            """
            {
              "name": "Spin",
              "runnerImage": "runner.png",
              "trailColors": ["#112233"],
              "indeterminateMode": "SPIN"
            }
            """.trimIndent(),
        )
        val notices = mutableListOf<String>()
        BrandThemeHolder.failureNotifier = { message -> notices.add(message) }
        try {
            BrandBarPreferences.apply(enabled = true, brandDirectory = broken.toString())
            BrandBarPreferences.apply(enabled = true, brandDirectory = broken.toString())

            assertEquals(1, notices.size)
            assertTrue(notices.single().contains("indeterminateMode"))
            assertTrue(notices.single().contains("SPIN"))
            assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)
            assertTrue(JProgressBar().ui is BrandProgressBarUI)
            val image = paint(
                JProgressBar(0, 100).apply {
                    value = 55
                    size = Dimension(220, 28)
                    preferredSize = size
                },
            )
            assertTrue(containsColor(image, Color(0x0D, 0x94, 0x88)))
        } finally {
            broken.toFile().deleteRecursively()
        }
    }

    @Test
    fun nulInBrandDirectoryNotifiesOnceKeepsBundledThemeAndPaints() {
        val notices = mutableListOf<String>()
        BrandThemeHolder.failureNotifier = { message -> notices.add(message) }

        BrandBarPreferences.apply(enabled = true, brandDirectory = "bad\u0000directory")
        BrandBarPreferences.apply(enabled = true, brandDirectory = "bad\u0000directory")

        assertEquals(1, notices.size)
        assertTrue(notices.single(), notices.single().contains("Brand directory is not a valid path"))
        assertTrue(notices.single(), notices.single().contains("InvalidPathException"))
        assertTrue(notices.single(), notices.single().contains("bad"))
        assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)
        assertTrue(JProgressBar().ui is BrandProgressBarUI)
        val image = paint(
            JProgressBar(0, 100).apply {
                value = 55
                size = Dimension(220, 28)
                preferredSize = size
            },
        )
        assertTrue(containsColor(image, Color(0x0D, 0x94, 0x88)))
    }

    @Test
    fun unreadableThemeFileNotifiesOnceKeepsBundledThemeAndPaints() {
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
        val notices = mutableListOf<String>()
        BrandThemeHolder.failureNotifier = { message -> notices.add(message) }
        try {
            makeUnreadable(themeJson)
            Assume.assumeFalse(
                "theme.json is still readable (running as root?)",
                Files.isReadable(themeJson),
            )

            BrandBarPreferences.apply(enabled = true, brandDirectory = dir.toString())
            BrandBarPreferences.apply(enabled = true, brandDirectory = dir.toString())

            assertEquals(1, notices.size)
            assertTrue(notices.single(), notices.single().contains("AccessDeniedException"))
            assertTrue(notices.single(), notices.single().contains(dir.toString()))
            assertTrue(notices.single(), notices.single().contains("theme.json"))
            assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)
            assertTrue(JProgressBar().ui is BrandProgressBarUI)
            val image = paint(
                JProgressBar(0, 100).apply {
                    value = 55
                    size = Dimension(220, 28)
                    preferredSize = size
                },
            )
            assertTrue(containsColor(image, Color(0x0D, 0x94, 0x88)))
        } finally {
            makeReadable(themeJson)
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun directorySettingRejectsAssetNamesThatLeaveTheFolder() {
        val dir = tempTheme(
            """
            {
              "name": "Escape",
              "runnerImage": "../runner.png",
              "trailColors": ["#112233"]
            }
            """.trimIndent(),
        )
        val notices = mutableListOf<String>()
        BrandThemeHolder.failureNotifier = { message -> notices.add(message) }
        try {
            BrandBarPreferences.apply(enabled = true, brandDirectory = dir.toString())
            assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)
            assertTrue(notices.single().contains("Invalid brand asset file name"))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun emptyCacheLoadsTheConfiguredDirectory() {
        BrandBarPreferences.restore(enabled = true, brandDirectory = sailboatDirectory.toString())
        assertTrue(BrandThemeHolder.ensureLoaded())
        assertEquals(sailboatName, BrandThemeHolder.theme.name)
    }

    @Test
    fun savedDirectoryReplacesAThemeCachedBeforeSettingsLoad() {
        assertTrue(BrandThemeHolder.ensureLoaded())
        assertEquals("Brand Bar Placeholder", BrandThemeHolder.theme.name)

        BrandBarPreferences.restore(enabled = true, brandDirectory = sailboatDirectory.toString())
        assertTrue(BrandThemeHolder.reloadIfCached())

        assertEquals(sailboatName, BrandThemeHolder.theme.name)
    }

    @Test
    fun persistedStateRoundTripsAndLoadStateHonorsEnabled() {
        val settings = BrandBarSettings()
        settings.enabled = false
        settings.brandDirectory = sailboatDirectory.toString()
        val element = XmlSerializer.serialize(settings.state)
        val restored = XmlSerializer.deserialize(element, BrandBarSettings.State::class.java)
        assertFalse(restored.enabled)
        assertEquals(sailboatDirectory.toString(), restored.brandDirectory)

        BrandProgressBarInstaller.install()
        assertTrue(JProgressBar().ui is BrandProgressBarUI)
        settings.loadState(restored)
        assertFalse(BrandBarPreferences.enabled)
        assertEquals(sailboatDirectory.toString(), BrandBarPreferences.brandDirectory)
        assertFalse(JProgressBar().ui is BrandProgressBarUI)

        val enabled = BrandBarSettings.State()
        enabled.enabled = true
        enabled.brandDirectory = sailboatDirectory.toString()
        settings.loadState(enabled)
        assertEquals(sailboatName, BrandThemeHolder.theme.name)
        assertTrue(JProgressBar().ui is BrandProgressBarUI)
    }

    @Test
    fun pluginXmlRegistersTheSettingsPageAndService() {
        val configurable = BrandBarConfigurable()
        assertEquals("dev.willc.brandbar.settings", configurable.id)
        assertEquals("Brand Bar", configurable.displayName)

        val xml = Files.readString(Path.of("src/main/resources/META-INF/plugin.xml"))
        assertTrue(xml.contains("""instance="dev.willc.brandbar.BrandBarConfigurable""""))
        assertTrue(xml.contains("""id="dev.willc.brandbar.settings""""))
        assertTrue(xml.contains("""serviceImplementation="dev.willc.brandbar.BrandBarSettings""""))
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
        val dir = Files.createTempDirectory("brandbar-settings")
        val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = Color(0x11, 0x22, 0x33)
            graphics.fillRect(0, 0, 8, 8)
        } finally {
            graphics.dispose()
        }
        ImageIO.write(image, "PNG", dir.resolve("runner.png").toFile())
        Files.writeString(dir.resolve("theme.json"), json)
        return dir
    }

    private fun paint(bar: JProgressBar): BufferedImage {
        val image = BufferedImage(bar.width, bar.height.coerceAtLeast(1), BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            bar.paint(graphics)
        } finally {
            graphics.dispose()
        }
        return image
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
