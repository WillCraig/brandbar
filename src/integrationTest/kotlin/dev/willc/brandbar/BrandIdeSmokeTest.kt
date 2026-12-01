package dev.willc.brandbar

import com.intellij.driver.client.Remote
import com.intellij.driver.model.OnDispatcher
import com.intellij.driver.sdk.openFile
import com.intellij.driver.sdk.ui.components.ideFrame
import com.intellij.driver.sdk.ui.ui
import com.intellij.driver.sdk.waitForIndicators
import com.intellij.ide.starter.driver.engine.runIdeWithDriver
import com.intellij.ide.starter.ide.IdeProductProvider
import com.intellij.ide.starter.models.TestCase
import com.intellij.ide.starter.plugins.PluginConfigurator
import com.intellij.ide.starter.project.LocalProjectInfo
import com.intellij.ide.starter.runner.Starter
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.io.path.Path
import kotlin.time.Duration.Companion.minutes

@Remote(value = "dev.willc.brandbar.BrandIdeProbe", plugin = "dev.willc.brandbar")
interface BrandIdeProbeRef {
    fun verifyInstalled(): String

    fun startModalTask(): String

    fun startBackgroundTask(): String

    fun releaseTasks(): String

    fun captureRealIndicators(outputPngPath: String): String
}

class BrandIdeSmokeTest {
    @Test
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    fun newUiBrandsTheIndicatorARealTaskPaints() {
        runSmoke(pngName = "in-ide-brandbar.png")
    }

    private fun runSmoke(pngName: String) {
        val projectDir = Files.createTempDirectory("brandbar-ide-smoke")
        Files.writeString(
            projectDir.resolve("README.md"),
            "# Brand Bar Smoke Project\n\nVerifies BrandProgressBarUI inside a booted JetBrains IDE.\n",
        )

        val configuredDir = System.getProperty("brandbar.ide.screenshots.dir")
        val screenshotDir = if (!configuredDir.isNullOrBlank()) {
            Path.of(configuredDir)
        } else {
            Path.of("build/reports/ide-screenshots")
        }
        Files.createDirectories(screenshotDir)
        val modalPng = screenshotDir.resolve(pngName).toAbsolutePath()
        val backgroundPng = screenshotDir.resolve(pngName.removeSuffix(".png") + "-background.png").toAbsolutePath()

        val version = System.getProperty("ide.test.version")
        val context = Starter.newContext(
            testName = "brandBarSmoke-$pngName",
            TestCase(IdeProductProvider.IC, LocalProjectInfo(projectDir)).withVersion(version),
        ).apply {
            PluginConfigurator(this).installPluginFromPath(Path(System.getProperty("path.to.build.plugin")))
            applyVMOptionsPatch {
                addSystemProperty("idea.trust.all.projects", "true")
                addSystemProperty("ide.show.tips.on.startup.default.value", "false")
                addSystemProperty("idea.qodana.thirdpartyplugins.accept", "true")
                addSystemProperty("jb.consents.confirmation.enabled", "false")
                addSystemProperty("ide.experimental.ui", "true")
            }
        }

        var registered = ""
        var modalCapture = ""
        var backgroundCapture = ""
        var driverFailure: Throwable? = null
        try {
            context.runIdeWithDriver().useDriverAndCloseIde {
                waitForIndicators(3.minutes)
                openFile("README.md")
                val frame = ui.ideFrame()
                frame.toFront()
                val probe = utility(BrandIdeProbeRef::class)

                registered = withContext(OnDispatcher.EDT) { probe.verifyInstalled() }
                val startedModal = withContext(OnDispatcher.EDT) { probe.startModalTask() }
                check(startedModal.startsWith("STARTED|")) { startedModal }
                modalCapture = awaitIndicator("modal=true") {
                    withContext(OnDispatcher.EDT) { probe.captureRealIndicators(modalPng.toString()) }
                }
                withContext(OnDispatcher.EDT) { probe.releaseTasks() }
                Thread.sleep(1500)

                val startedBackground = withContext(OnDispatcher.EDT) { probe.startBackgroundTask() }
                check(startedBackground.startsWith("STARTED|")) { startedBackground }
                backgroundCapture = awaitIndicator("background=true") {
                    withContext(OnDispatcher.EDT) { probe.captureRealIndicators(backgroundPng.toString()) }
                }
                withContext(OnDispatcher.EDT) { probe.releaseTasks() }
            }
        } catch (failure: Throwable) {
            driverFailure = failure
        }

        try {
            driverFailure?.let { throw it }
            println("BRAND_BAR_REGISTERED $registered")
            println("BRAND_BAR_MODAL $modalCapture")
            println("BRAND_BAR_BACKGROUND $backgroundCapture")
            assertTrue(registered.startsWith("OK|"), "Expected BrandProgressBarUI to be registered, got: $registered")
            assertRealIndicator("modal", modalCapture, modalPng)
            assertRealIndicator("background", backgroundCapture, backgroundPng)
        } finally {
            if (driverFailure == null) {
                projectDir.toFile().deleteRecursively()
            }
        }
    }

    private fun awaitIndicator(flag: String, capture: () -> String): String {
        var last = ""
        repeat(6) {
            Thread.sleep(2000)
            last = capture()
            if (last.startsWith("OK|") && last.contains(flag)) {
                return last
            }
        }
        return last
    }

    private fun assertRealIndicator(kind: String, capture: String, png: Path) {
        assertTrue(
            capture.startsWith("OK|") && capture.contains("badBars=0"),
            "Expected the $kind task indicator to be branded, got: $capture",
        )
        assertTrue(capture.contains("newUi=true"), "Expected the New UI for the $kind capture, got: $capture")
        val brandedBar = Regex("brandBars=[1-9]").containsMatchIn(capture)
        val otherSurface = capture.contains("not-jprogressbar")
        assertTrue(
            brandedBar || otherSurface,
            "Expected the $kind capture to include a real progress surface, got: $capture",
        )
        assertTrue(Files.isRegularFile(png), "Expected in-IDE screenshot at $png")
        assertTrue(Files.size(png) > 4096, "Expected non-trivial in-IDE PNG at $png")
        val decoded = ImageIO.read(png.toFile())
        assertNotNull(decoded, "Expected readable PNG image at $png")
        assertTrue(
            decoded.width >= 640 && decoded.height >= 420,
            "Unexpected IDE screenshot dimensions: ${decoded.width}x${decoded.height}",
        )
    }
}
