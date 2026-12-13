package dev.willc.brandbar

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.Dimension
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.JProgressBar

class BrandProgressBarUiTest {
    @After
    fun clearAnimationOverride() {
        BrandUiAnimation.enabledOverride = null
    }

    @Test
    fun paintsDeterminateProgressWithMonotonicFillAcrossValues() {
        val theme = BrandThemeLoader.loadBundled()
        val values = listOf(0, 25, 50, 75, 100)
        val renders = values.map { value ->
            renderProgressBar(
                theme = theme,
                indeterminate = false,
                value = value,
            )
        }

        val rightmostActiveColumns = renders.map { image ->
            rightmostNonBackgroundColumn(image, theme.trackColor, theme.borderColor)
        }

        for (i in 1 until rightmostActiveColumns.size) {
            assertTrue(
                "Expected active leading edge at ${values[i]}% (${rightmostActiveColumns[i]}) > ${values[i - 1]}% (${rightmostActiveColumns[i - 1]})",
                rightmostActiveColumns[i] > rightmostActiveColumns[i - 1],
            )
            assertFalse(
                "Consecutive progress renders must not be identical",
                imagesEqual(renders[i], renders[i - 1]),
            )
        }
    }

    @Test
    fun paintsIndeterminateBounceAndTravelFrames() {
        val baseTheme = BrandThemeLoader.loadBundled()
        val bounceTheme = baseTheme.copy(indeterminateMode = IndeterminateMode.BOUNCE)
        val frame0 = renderProgressBar(
            theme = bounceTheme,
            indeterminate = true,
            state = IndeterminateState(offsetPx = 12, direction = TravelDirection.RIGHT),
        )
        val frame1 = renderProgressBar(
            theme = bounceTheme,
            indeterminate = true,
            state = IndeterminateState(offsetPx = 140, direction = TravelDirection.RIGHT),
        )
        val frameReverse = renderProgressBar(
            theme = bounceTheme,
            indeterminate = true,
            state = IndeterminateState(offsetPx = 140, direction = TravelDirection.LEFT),
        )

        assertFalse(imagesEqual(frame0, frame1))
        assertFalse(imagesEqual(frame1, frameReverse))

        val travelTheme = baseTheme.copy(indeterminateMode = IndeterminateMode.TRAVEL)
        val travelBar = JProgressBar().apply {
            isIndeterminate = true
            size = Dimension(320, 28)
            preferredSize = size
        }
        val ui = BrandProgressBarUI { travelTheme }
        travelBar.setUI(ui)
        val beforeStep = paintComponent(travelBar, scale = 1.0)
        repeat(6) { ui.stepAnimation() }
        val afterStep = paintComponent(travelBar, scale = 1.0)
        assertFalse(imagesEqual(beforeStep, afterStep))
    }

    @Test
    fun forkRebrandDirectoryChangesRenderedAppearanceWithoutEditingCode() {
        val customDir = Files.createTempDirectory("brandbar-fork-rebrand")
        try {
            val customRunner = BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB)
            customRunner.createGraphics().also { g ->
                g.color = Color(0xFF, 0x00, 0x7F)
                g.fillOval(1, 1, 18, 18)
                g.dispose()
            }
            ImageIO.write(customRunner, "PNG", customDir.resolve("runner.png").toFile())
            Files.writeString(
                customDir.resolve("theme.json"),
                """
                {
                  "name": "Forked Company Brand",
                  "runnerImage": "runner.png",
                  "trailColors": ["#7C3AED", "#C026D3"],
                  "trailStyle": "STRIPES",
                  "trackColor": "#1E1B4B",
                  "borderColor": "#4338CA",
                  "barHeightPx": 22,
                  "trailHeightPx": 12,
                  "cornerRadiusPx": 8,
                  "indeterminateMode": "BOUNCE",
                  "frameIntervalMs": 30,
                  "stepPx": 4,
                  "indeterminateSegmentRatio": 0.35
                }
                """.trimIndent(),
            )

            val defaultRender = renderProgressBar(BrandThemeLoader.loadBundled(), indeterminate = false, value = 50)
            val customTheme = BrandThemeLoader.loadFromDirectory(customDir)
            val customRender = renderProgressBar(customTheme, indeterminate = false, value = 50)

            assertFalse(imagesEqual(defaultRender, customRender))
            assertTrue(
                "Custom render should contain custom trail color",
                containsColor(customRender, Color(0x7C, 0x3A, 0xED)),
            )
        } finally {
            customDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun threeFrameRunnerChangesOnConsecutiveStepAnimationTicks() {
        val dir = writeAnimatedThemeDir(frameDurationMs = 32)
        try {
            val theme = BrandThemeLoader.loadFromDirectory(dir)
            val ui = BrandProgressBarUI { theme }
            val bar = indeterminateBar(ui)
            val frameColors = listOf(
                Color(0xDC, 0x26, 0x26),
                Color(0x16, 0xA3, 0x4A),
                Color(0x25, 0x63, 0xEB),
            )

            val renders = mutableListOf<BufferedImage>()
            for (expectedIndex in listOf(0, 1, 2, 0)) {
                assertEquals(expectedIndex, ui.runnerFrameIndex)
                val render = paintComponent(bar, scale = 1.0)
                renders += render
                val expectedColor = frameColors[expectedIndex]
                assertTrue(
                    "tick for frame $expectedIndex should show its runner color",
                    containsColor(render, expectedColor),
                )
                for ((index, other) in frameColors.withIndex()) {
                    if (index != expectedIndex) {
                        assertFalse(
                            "tick for frame $expectedIndex must not show frame $index's runner",
                            containsColor(render, other),
                        )
                    }
                }
                ui.stepAnimation()
            }
            for (i in 1 until renders.size) {
                assertFalse("consecutive ticks must not paint identically", imagesEqual(renders[i], renders[i - 1]))
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun frameDurationGatesAdvancementAcrossTimerTicks() {
        val dir = writeAnimatedThemeDir(frameDurationMs = 96)
        try {
            val theme = BrandThemeLoader.loadFromDirectory(dir)
            val ui = BrandProgressBarUI { theme }
            val bar = indeterminateBar(ui)
            val red = Color(0xDC, 0x26, 0x26)
            val green = Color(0x16, 0xA3, 0x4A)

            // frameIntervalMs is 32, so a 96ms frame lasts three ticks.
            assertTrue(containsColor(paintComponent(bar, scale = 1.0), red))
            ui.stepAnimation()
            assertEquals(0, ui.runnerFrameIndex)
            assertTrue(containsColor(paintComponent(bar, scale = 1.0), red))
            ui.stepAnimation()
            assertEquals(0, ui.runnerFrameIndex)
            assertTrue(containsColor(paintComponent(bar, scale = 1.0), red))
            ui.stepAnimation()
            assertEquals(1, ui.runnerFrameIndex)
            val advanced = paintComponent(bar, scale = 1.0)
            assertTrue(containsColor(advanced, green))
            assertFalse(containsColor(advanced, red))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun staticRunnerStaysOnFrameZeroAcrossStepAnimationTicks() {
        val theme = BrandThemeLoader.loadBundled()
        val ui = BrandProgressBarUI { theme }
        indeterminateBar(ui)
        repeat(5) { ui.stepAnimation() }
        assertEquals(0, ui.runnerFrameIndex)
    }

    private fun writeAnimatedThemeDir(frameDurationMs: Int): java.nio.file.Path {
        val dir = Files.createTempDirectory("brandbar-animated-ui")
        val frameColors = listOf(
            Color(0xDC, 0x26, 0x26),
            Color(0x16, 0xA3, 0x4A),
            Color(0x25, 0x63, 0xEB),
        )
        frameColors.forEachIndexed { index, color ->
            val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            image.createGraphics().also { g ->
                g.color = color
                g.fillRect(0, 0, 16, 16)
                g.dispose()
            }
            ImageIO.write(image, "PNG", dir.resolve("frame-$index.png").toFile())
        }
        Files.writeString(
            dir.resolve("theme.json"),
            """
            {
              "name": "Animated UI",
              "runnerImage": "frame-0.png",
              "runnerFrames": ["frame-0.png", "frame-1.png", "frame-2.png"],
              "frameDurationMs": $frameDurationMs,
              "trailColors": ["#222222", "#333333"],
              "trackColor": "#111827",
              "borderColor": "#374151",
              "barHeightPx": 20,
              "trailHeightPx": 10,
              "cornerRadiusPx": 4,
              "indeterminateMode": "BOUNCE",
              "frameIntervalMs": 32,
              "stepPx": 4,
              "indeterminateSegmentRatio": 0.35
            }
            """.trimIndent(),
        )
        return dir
    }

    @Test
    fun animationForcedOffPaintsTwoIdenticalFramesAndSkipsTheTimer() {
        BrandUiAnimation.enabledOverride = false
        val theme = BrandThemeLoader.loadBundled()
        val ui = BrandProgressBarUI { theme }
        val bar = indeterminateBar(ui)
        val first = paintComponent(bar, scale = 1.0)
        val second = paintComponent(bar, scale = 1.0)
        assertTrue(imagesEqual(first, second))
        assertNull(ui.animationTimerForTest())
    }

    @Test
    fun leavingIndeterminateAndUninstallNullTheTimer() {
        BrandUiAnimation.enabledOverride = true
        val theme = BrandThemeLoader.loadBundled()
        val ui = BrandProgressBarUI { theme }
        val bar = indeterminateBar(ui)
        try {
            ui.startAnimationForTest()
            assertTrue(ui.animationTimerForTest()?.isRunning == true)

            bar.isIndeterminate = false
            assertNull(ui.animationTimerForTest())

            bar.isIndeterminate = true
            ui.startAnimationForTest()
            assertTrue(ui.animationTimerForTest()?.isRunning == true)
            ui.uninstallUI(bar)
            assertNull(ui.animationTimerForTest())
        } finally {
            ui.animationTimerForTest()?.stop()
        }
    }

    @Test
    fun headlessRunsReadAnimationAsDisabled() {
        BrandUiAnimation.enabledOverride = null
        if (GraphicsEnvironment.isHeadless()) {
            assertFalse(BrandUiAnimation.isEnabled())
        }
    }

    @Test
    fun supportsHiDpiScaleAndPaintedProgressString() {
        val theme = BrandThemeLoader.loadBundled()
        val bar = JProgressBar(0, 100).apply {
            value = 60
            isStringPainted = true
            string = "Building… 60%"
            size = Dimension(320, 28)
            preferredSize = size
            setUI(BrandProgressBarUI { theme })
        }
        val hiDpi = paintComponent(bar, scale = 2.0)
        assertNotEquals(0, hiDpi.width)
        assertTrue(hiDpi.width == 640 && hiDpi.height == 56)
    }

    @Test
    fun stringPaintedBarUsesThemeTextColors() {
        val onTrack = Color(0xFF, 0x00, 0xAA)
        val onTrail = Color(0xCC, 0xFF, 0x00)
        val theme = BrandThemeLoader.loadBundled().copy(
            textColor = onTrack,
            textColorOnTrail = onTrail,
        )
        val empty = paintStringBar(theme, value = 0)
        val full = paintStringBar(theme, value = 100)
        assertTrue(containsColor(empty, onTrack, tolerance = 48))
        assertFalse(containsColor(empty, onTrail, tolerance = 48))
        assertTrue(containsColor(full, onTrail, tolerance = 48))
    }

    @Test
    fun indeterminateStringPaintedBarUsesTrailTextColorOverSegment() {
        val onTrack = Color(0xFF, 0x00, 0xAA)
        val onTrail = Color(0xCC, 0xFF, 0x00)
        val theme = BrandThemeLoader.loadBundled().copy(
            textColor = onTrack,
            textColorOnTrail = onTrail,
        )
        // Offsets where the moving segment overlaps the centered glyphs, in
        // both travel directions: the on-trail pass must land on them.
        val overlappingCases = listOf(
            180 to TravelDirection.RIGHT,
            230 to TravelDirection.RIGHT,
            300 to TravelDirection.RIGHT,
            100 to TravelDirection.LEFT,
        )
        for ((offsetPx, direction) in overlappingCases) {
            val image = paintIndeterminateStringBar(theme, offsetPx, direction)
            assertTrue(
                "Indeterminate offset=$offsetPx direction=$direction should paint textColorOnTrail over the segment",
                countColor(image, onTrail, tolerance = 48) > 0,
            )
        }
        // Negative control: at offset 30 the segment sits far from the centered
        // glyphs, so no glyph pixel may take the on-trail color.
        val awayFromSegment = paintIndeterminateStringBar(theme, offsetPx = 30, direction = TravelDirection.RIGHT)
        assertTrue(countColor(awayFromSegment, onTrack, tolerance = 48) > 0)
        assertFalse(
            "Indeterminate offset=30 segment does not reach the glyphs, so textColorOnTrail must not appear",
            countColor(awayFromSegment, onTrail, tolerance = 48) > 0,
        )
    }

    @Test
    fun switchingSchemeChangesThePaintedTrackWithoutReloading() {
        val flatTrack = Color(0x11, 0x11, 0x11)
        val lightTrack = Color(0xFD, 0xE0, 0x47)
        val darkTrack = Color(0x7C, 0x3A, 0xED)
        val theme = BrandThemeLoader.loadBundled().copy(
            trackColor = flatTrack,
            light = BrandPalette(trackColor = lightTrack, textColor = Color(0x11, 0x18, 0x27)),
            dark = BrandPalette(trackColor = darkTrack, textColor = Color(0xF8, 0xFA, 0xFC)),
        )
        val listener = BrandLafListener()
        try {
            listener.applyScheme(dark = false)
            val light = paintStringBar(theme, value = 0)
            listener.applyScheme(dark = true)
            val dark = paintStringBar(theme, value = 0)
            assertTrue(containsColor(light, lightTrack, tolerance = 8))
            assertFalse(containsColor(light, darkTrack, tolerance = 8))
            assertTrue(containsColor(dark, darkTrack, tolerance = 8))
            assertTrue(containsColor(light, Color(0x11, 0x18, 0x27), tolerance = 48))
            assertTrue(containsColor(dark, Color(0xF8, 0xFA, 0xFC), tolerance = 48))
        } finally {
            BrandColorScheme.resetForTests()
            BrandProgressBarInstaller.uninstall()
        }

        val flat = theme.copy(light = null, dark = null)
        try {
            BrandColorScheme.capture(false)
            val lightFlat = paintStringBar(flat, value = 0)
            BrandColorScheme.capture(true)
            val darkFlat = paintStringBar(flat, value = 0)
            assertTrue(containsColor(lightFlat, flatTrack, tolerance = 8))
            assertTrue(containsColor(darkFlat, flatTrack, tolerance = 8))
        } finally {
            BrandColorScheme.resetForTests()
        }
    }

    private fun indeterminateBar(ui: BrandProgressBarUI): JProgressBar =
        JProgressBar().apply {
            isIndeterminate = true
            isOpaque = false
            size = Dimension(320, 28)
            preferredSize = size
            setUI(ui)
        }

    private fun renderProgressBar(
        theme: BrandTheme,
        indeterminate: Boolean,
        value: Int = 0,
        state: IndeterminateState = IndeterminateState(),
    ): BufferedImage {
        val ui = BrandProgressBarUI { theme }.also {
            it.indeterminateState = state
        }
        val bar = JProgressBar(0, 100).apply {
            isIndeterminate = indeterminate
            if (!indeterminate) {
                this.value = value
            }
            isOpaque = false
            size = Dimension(360, 28)
            preferredSize = size
            setUI(ui)
        }
        return paintComponent(bar, scale = 1.0)
    }

    private fun paintStringBar(theme: BrandTheme, value: Int): BufferedImage {
        val ui = BrandProgressBarUI { theme }
        val bar = JProgressBar(0, 100).apply {
            this.value = value
            isStringPainted = true
            string = "MMMM"
            font = Font(Font.SANS_SERIF, Font.BOLD, 16)
            isOpaque = false
            size = Dimension(360, 28)
            preferredSize = size
            setUI(ui)
        }
        return paintComponent(bar, scale = 1.0)
    }

    private fun paintIndeterminateStringBar(
        theme: BrandTheme,
        offsetPx: Int,
        direction: TravelDirection,
    ): BufferedImage {
        val ui = BrandProgressBarUI { theme }.also {
            it.indeterminateState = IndeterminateState(offsetPx = offsetPx, direction = direction)
        }
        val bar = JProgressBar(0, 100).apply {
            // A real value stays on the model so the percent remains available
            // to assistive technology while indeterminate.
            value = 50
            isIndeterminate = true
            isStringPainted = true
            string = "MMMMMMMM"
            font = Font(Font.SANS_SERIF, Font.BOLD, 16)
            isOpaque = false
            size = Dimension(360, 28)
            preferredSize = size
            setUI(ui)
        }
        return paintComponent(bar, scale = 1.0)
    }

    private fun paintComponent(bar: JProgressBar, scale: Double): BufferedImage {
        val pixelW = (bar.width * scale).toInt()
        val pixelH = (bar.height * scale).toInt()
        val image = BufferedImage(pixelW, pixelH, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        try {
            if (scale != 1.0) {
                g.scale(scale, scale)
            }
            bar.paint(g)
        } finally {
            g.dispose()
        }
        return image
    }

    private fun rightmostNonBackgroundColumn(
        image: BufferedImage,
        trackColor: Color,
        borderColor: Color,
    ): Int {
        for (x in image.width - 5 downTo 5) {
            for (y in 6 until image.height - 6) {
                val pixel = Color(image.getRGB(x, y), true)
                if (pixel.alpha > 200 && !isCloseToEither(pixel, trackColor, borderColor)) {
                    return x
                }
            }
        }
        return -1
    }

    private fun isCloseToEither(pixel: Color, a: Color, b: Color): Boolean =
        colorDistance(pixel, a) <= 45 || colorDistance(pixel, b) <= 45

    private fun colorDistance(c1: Color, c2: Color): Int =
        kotlin.math.abs(c1.red - c2.red) +
            kotlin.math.abs(c1.green - c2.green) +
            kotlin.math.abs(c1.blue - c2.blue)

    private fun containsColor(image: BufferedImage, target: Color, tolerance: Int = 6): Boolean =
        countColor(image, target, tolerance) > 0

    private fun countColor(image: BufferedImage, target: Color, tolerance: Int = 6): Int {
        var count = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (colorDistance(Color(image.getRGB(x, y), true), target) <= tolerance) {
                    count++
                }
            }
        }
        return count
    }

    private fun imagesEqual(a: BufferedImage, b: BufferedImage): Boolean {
        if (a.width != b.width || a.height != b.height) return false
        for (y in 0 until a.height) {
            for (x in 0 until a.width) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) return false
            }
        }
        return true
    }
}
