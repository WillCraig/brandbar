package dev.willc.brandbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class BrandThemeTest {
    @Test
    fun loadsBundledBrandTheme() {
        val theme = BrandThemeLoader.loadBundled()
        assertTrue(theme.name.isNotBlank())
        assertTrue(theme.runner.logicalWidth > 0)
        assertTrue(theme.runner.logicalHeight > 0)
        assertTrue(theme.trailTile != null || theme.trailColors.isNotEmpty())
        assertTrue(theme.barHeightPx >= theme.trailHeightPx)
        assertTrue(theme.frameIntervalMs > 0)
        assertTrue(theme.stepPx > 0)
        assertEquals(RunnerAnchor.INSIDE_TRACK, theme.runnerAnchor)
        assertNull(theme.textColor)
        assertNull(theme.textColorOnTrail)
    }

    @Test
    fun parsesRgbAndArgbHexColorsAndRejectsInvalidValues() {
        assertEquals(Color(0x0F, 0x76, 0x6E), BrandThemeLoader.parseHexColor("#0F766E", "trackColor"))
        val translucent = BrandThemeLoader.parseHexColor("#8014B8A6", "trailColor")
        assertEquals(0x80, translucent.alpha)
        assertEquals(0x14, translucent.red)
        assertEquals(0xB8, translucent.green)
        assertEquals(0xA6, translucent.blue)

        for (bad in listOf("", "0F766E", "#12345", "#1234567", "#GGGGGG", "rgb(1,2,3)")) {
            assertThrows(BrandThemeException::class.java) {
                BrandThemeLoader.parseHexColor(bad, "trackColor")
            }
        }
    }

    @Test
    fun loadsCustomDirectoryWithRetinaPngAndDedicatedReverseRunner() {
        val dir = Files.createTempDirectory("brandbar-custom-png")
        try {
            writeSolidPng(dir.resolve("runner.png"), 16, 16, Color(0xE1, 0x1D, 0x48))
            writeSolidPng(dir.resolve("runner@2x.png"), 32, 32, Color(0x25, 0x63, 0xEB))
            writeSolidPng(dir.resolve("runner-left.png"), 16, 16, Color(0x16, 0xA3, 0x4A))
            writeSolidPng(dir.resolve("trail.png"), 8, 8, Color(0xF5, 0x9E, 0x0B))
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Acme Custom",
                  "runnerImage": "runner.png",
                  "reverseRunnerImage": "runner-left.png",
                  "flipRunnerOnReverse": true,
                  "trailImage": "trail.png",
                  "trailColors": ["#F59E0B", "#EF4444"],
                  "trailStyle": "STRIPES",
                  "trackColor": "#111827",
                  "borderColor": "#374151",
                  "barHeightPx": 22,
                  "trailHeightPx": 12,
                  "cornerRadiusPx": 6,
                  "indeterminateMode": "BOUNCE",
                  "frameIntervalMs": 28,
                  "stepPx": 5,
                  "indeterminateSegmentRatio": 0.4
                }
                """.trimIndent(),
            )

            val theme = BrandThemeLoader.loadFromDirectory(dir)
            assertEquals("Acme Custom", theme.name)
            assertNotNull(theme.reverseRunner)
            assertNotNull(theme.trailTile)
            assertEquals(22, theme.barHeightPx)
            assertEquals(12, theme.trailHeightPx)

            // 1x uses runner.png (crimson), 2x uses runner@2x.png (royal blue).
            val img1x = theme.runner.toBufferedImage(16, 16, scale = 1.0)
            val img2x = theme.runner.toBufferedImage(16, 16, scale = 2.0)
            assertEquals(32, img2x.width)
            assertEquals(Color(0xE1, 0x1D, 0x48).rgb, img1x.getRGB(8, 8))
            assertEquals(Color(0x25, 0x63, 0xEB).rgb, img2x.getRGB(16, 16))

            // Dedicated reverseRunner paints green when moving LEFT.
            val leftCanvas = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            val g = leftCanvas.createGraphics()
            try {
                theme.paintRunner(g, 0, 0, 16, 16, TravelDirection.LEFT)
            } finally {
                g.dispose()
            }
            assertEquals(Color(0x16, 0xA3, 0x4A).rgb, leftCanvas.getRGB(8, 8))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun flipsAsymmetricRunnerHorizontallyWhenReverseRunnerOmitted() {
        val dir = Files.createTempDirectory("brandbar-flip-test")
        try {
            // Left half red, right half cyan so horizontal mirroring is unmistakable.
            val asymmetric = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val color = if (x < 8) Color(0xDC, 0x26, 0x26) else Color(0x06, 0xB6, 0xD4)
                    asymmetric.setRGB(x, y, color.rgb)
                }
            }
            ImageIO.write(asymmetric, "PNG", dir.resolve("runner.png").toFile())
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Flip Check",
                  "runnerImage": "runner.png",
                  "flipRunnerOnReverse": true,
                  "trailColors": ["#06B6D4"],
                  "trackColor": "#0F172A",
                  "borderColor": "#334155",
                  "barHeightPx": 20,
                  "trailHeightPx": 10,
                  "cornerRadiusPx": 4,
                  "indeterminateMode": "BOUNCE",
                  "frameIntervalMs": 30,
                  "stepPx": 4,
                  "indeterminateSegmentRatio": 0.35
                }
                """.trimIndent(),
            )

            val theme = BrandThemeLoader.loadFromDirectory(dir)
            assertNull(theme.reverseRunner)

            val rightCanvas = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            rightCanvas.createGraphics().also { g ->
                theme.paintRunner(g, 0, 0, 16, 16, TravelDirection.RIGHT)
                g.dispose()
            }
            val leftCanvas = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            leftCanvas.createGraphics().also { g ->
                theme.paintRunner(g, 0, 0, 16, 16, TravelDirection.LEFT)
                g.dispose()
            }

            assertEquals(Color(0xDC, 0x26, 0x26).rgb, rightCanvas.getRGB(2, 8))
            assertEquals(Color(0x06, 0xB6, 0xD4).rgb, rightCanvas.getRGB(13, 8))
            assertEquals(Color(0x06, 0xB6, 0xD4).rgb, leftCanvas.getRGB(2, 8))
            assertEquals(Color(0xDC, 0x26, 0x26).rgb, leftCanvas.getRGB(13, 8))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun loadsSvgRunnerAtStandardAndHiDpiScales() {
        val dir = Files.createTempDirectory("brandbar-svg-test")
        try {
            Files.writeString(
                dir.resolve("runner.svg"),
                """
                <svg xmlns="http://www.w3.org/2000/svg" width="20" height="20" viewBox="0 0 20 20">
                  <rect x="2" y="2" width="16" height="16" rx="3" fill="#7C3AED"/>
                </svg>
                """.trimIndent(),
            )
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Vector Brand",
                  "runnerImage": "runner.svg",
                  "trailColors": ["#7C3AED", "#EC4899"],
                  "trailStyle": "GRADIENT",
                  "trackColor": "#18181B",
                  "borderColor": "#3F3F46",
                  "barHeightPx": 20,
                  "trailHeightPx": 8,
                  "cornerRadiusPx": 6,
                  "indeterminateMode": "TRAVEL",
                  "frameIntervalMs": 32,
                  "stepPx": 4,
                  "indeterminateSegmentRatio": 0.3
                }
                """.trimIndent(),
            )

            val theme = BrandThemeLoader.loadFromDirectory(dir)
            val raster1x = theme.runner.toBufferedImage(20, 20, scale = 1.0)
            val raster2x = theme.runner.toBufferedImage(20, 20, scale = 2.0)
            assertEquals(20, raster1x.width)
            assertEquals(40, raster2x.width)
            assertEquals(Color(0x7C, 0x3A, 0xED).rgb, raster1x.getRGB(10, 10))
            assertEquals(Color(0x7C, 0x3A, 0xED).rgb, raster2x.getRGB(20, 20))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun validatesMissingFilesMalformedJsonAndOutOfBoundsSettings() {
        val emptyDir = Files.createTempDirectory("brandbar-empty")
        try {
            assertThrows(BrandThemeException::class.java) {
                BrandThemeLoader.loadFromDirectory(emptyDir)
            }

            Files.writeString(emptyDir.resolve("theme.json"), "{ invalid json ")
            assertThrows(BrandThemeException::class.java) {
                BrandThemeLoader.loadFromDirectory(emptyDir)
            }
        } finally {
            emptyDir.toFile().deleteRecursively()
        }

        assertInvalidThemeJson(
            """{"name":"MissingRunner","runnerImage":"missing.png","trailColors":["#14B8A6"]}""",
            createRunner = false,
        )
        assertInvalidThemeJson(
            """{"name":"MissingReverse","runnerImage":"runner.png","reverseRunnerImage":"missing-rev.png","trailColors":["#14B8A6"]}""",
        )
        assertInvalidThemeJson(
            """{"name":"MissingTrailTile","runnerImage":"runner.png","trailImage":"missing-trail.png","trailColors":["#14B8A6"]}""",
        )
        assertInvalidThemeJson(
            """{"name":"NoTrailDefined","runnerImage":"runner.png","trailColors":[]}""",
        )
        assertInvalidThemeJson(
            """{"name":"TrailTallerThanBar","runnerImage":"runner.png","trailColors":["#14B8A6"],"barHeightPx":16,"trailHeightPx":20}""",
        )
        assertInvalidThemeJson(
            """{"name":"ZeroStep","runnerImage":"runner.png","trailColors":["#14B8A6"],"stepPx":0}""",
        )
        assertInvalidThemeJson(
            """{"name":"BadRatio","runnerImage":"runner.png","trailColors":["#14B8A6"],"indeterminateSegmentRatio":1.2}""",
        )
        assertInvalidThemeJson(
            """{"name":"BadMode","runnerImage":"runner.png","trailColors":["#14B8A6"],"indeterminateMode":"TELEPORT"}""",
        )
        assertInvalidThemeJson(
            """{"name":"BadAnchor","runnerImage":"runner.png","trailColors":["#14B8A6"],"runnerAnchor":"ABOVE"}""",
        )
        assertFalse(false)
    }

    @Test
    fun loadsRunnerAnchorAndTextColorsFromThemeJson() {
        val dir = Files.createTempDirectory("brandbar-anchor")
        try {
            writeSolidPng(dir.resolve("runner.png"), 8, 8, Color(0x11, 0x22, 0x33))
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Anchored",
                  "runnerImage": "runner.png",
                  "trailColors": ["#14B8A6"],
                  "runnerAnchor": "ON_FILL",
                  "textColor": "#FF00AA",
                  "textColorOnTrail": "#CCFF00"
                }
                """.trimIndent(),
            )
            val theme = BrandThemeLoader.loadFromDirectory(dir)
            assertEquals(RunnerAnchor.ON_FILL, theme.runnerAnchor)
            assertEquals(Color(0xFF, 0x00, 0xAA), theme.textColor)
            assertEquals(Color(0xCC, 0xFF, 0x00), theme.textColorOnTrail)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun lightAndDarkObjectsOverrideColorsAndFlatThemesStayPut() {
        val dir = Files.createTempDirectory("brandbar-palettes")
        try {
            writeSolidPng(dir.resolve("runner.png"), 8, 8, Color(0x11, 0x22, 0x33))
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Two schemes",
                  "runnerImage": "runner.png",
                  "trailColors": ["#112233"],
                  "trackColor": "#111111",
                  "borderColor": "#222222",
                  "textColor": "#333333",
                  "textColorOnTrail": "#444444",
                  "light": {
                    "trackColor": "#F8FAFC",
                    "borderColor": "#CBD5E1",
                    "trailColors": ["#0F766E", "#14B8A6"],
                    "textColor": "#0F172A",
                    "textColorOnTrail": null
                  },
                  "dark": {
                    "trackColor": "#020617"
                  }
                }
                """.trimIndent(),
            )
            val theme = BrandThemeLoader.loadFromDirectory(dir)
            val light = theme.withScheme(dark = false)
            assertEquals(Color(0xF8, 0xFA, 0xFC), light.trackColor)
            assertEquals(Color(0xCB, 0xD5, 0xE1), light.borderColor)
            assertEquals(listOf(Color(0x0F, 0x76, 0x6E), Color(0x14, 0xB8, 0xA6)), light.trailColors)
            assertEquals(Color(0x0F, 0x17, 0x2A), light.textColor)
            assertEquals(Color(0x44, 0x44, 0x44), light.textColorOnTrail)

            val dark = theme.withScheme(dark = true)
            assertEquals(Color(0x02, 0x06, 0x17), dark.trackColor)
            assertEquals(Color(0x22, 0x22, 0x22), dark.borderColor)
            assertEquals(listOf(Color(0x11, 0x22, 0x33)), dark.trailColors)
            assertEquals(Color(0x33, 0x33, 0x33), dark.textColor)

            val flat = theme.copy(light = null, dark = null)
            assertEquals(flat.trackColor, flat.withScheme(dark = false).trackColor)
            assertEquals(flat.trackColor, flat.withScheme(dark = true).trackColor)
            assertEquals(flat.trailColors, flat.withScheme(dark = true).trailColors)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun paletteFieldMustBeAnObject() {
        assertInvalidThemeJson(
            """{"name":"BadPalette","runnerImage":"runner.png","trailColors":["#14B8A6"],"light":["#FFFFFF"]}""",
        )
    }

    @Test
    fun unknownTopLevelKeyThrowsNamingTheKeyWithDidYouMeanForNearMisses() {
        val nearMiss = loadFailure(
            """{"name":"Typo","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"frameIntervalMS":500,"stepPX":9,"flipRunnerOnReverse":false}""",
        )
        assertTrue(nearMiss.message, nearMiss.message!!.contains("frameIntervalMS"))
        assertTrue(
            nearMiss.message,
            nearMiss.message!!.contains("did you mean 'frameIntervalMs'"),
        )

        val farMiss = loadFailure(
            """{"name":"Far","runnerImage":"runner.png","trailColors":["#112233"],"bogusKeyXYZ":1}""",
        )
        assertTrue(farMiss.message, farMiss.message!!.contains("bogusKeyXYZ"))
        assertFalse(farMiss.message, farMiss.message!!.contains("did you mean"))
    }

    @Test
    fun unknownPaletteKeyThrowsNamingTheKeyWithDidYouMeanForNearMisses() {
        val darkFailure = loadFailure(
            """{"name":"PaletteTypo","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"dark":{"trailColours":["#445566"]}}""",
        )
        assertTrue(darkFailure.message, darkFailure.message!!.contains("trailColours"))
        assertTrue(
            darkFailure.message,
            darkFailure.message!!.contains("did you mean 'trailColors'"),
        )

        val lightFailure = loadFailure(
            """{"name":"LightTypo","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"light":{"trackColour":"#445566"}}""",
        )
        assertTrue(lightFailure.message, lightFailure.message!!.contains("trackColour"))
        assertTrue(
            lightFailure.message,
            lightFailure.message!!.contains("did you mean 'trackColor'"),
        )
    }

    @Test
    fun bundledAndExplicitNullRunnerFramesStayStatic() {
        val bundled = BrandThemeLoader.loadBundled()
        assertNull(bundled.runnerFrames)
        assertNull(bundled.frameDurationMs)
        assertFalse(bundled.hasAnimatedRunner)

        val explicitNulls = loadFromBytes(
            (
                """{"name":"Static","runnerImage":"runner.png","trailColors":["#112233"],""" +
                    """"runnerFrames":null,"frameDurationMs":null}"""
                ).toByteArray(StandardCharsets.UTF_8),
        )
        assertNull(explicitNulls.runnerFrames)
        assertNull(explicitNulls.frameDurationMs)
        assertFalse(explicitNulls.hasAnimatedRunner)
    }

    @Test
    fun loadsThreeRunnerFramesAndPaintsThemByIndex() {
        val dir = Files.createTempDirectory("brandbar-runner-frames")
        try {
            writeSolidPng(dir.resolve("frame-0.png"), 16, 16, Color(0xDC, 0x26, 0x26))
            writeSolidPng(dir.resolve("frame-1.png"), 16, 16, Color(0x16, 0xA3, 0x4A))
            writeSolidPng(dir.resolve("frame-2.png"), 16, 16, Color(0x25, 0x63, 0xEB))
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Animated",
                  "runnerImage": "frame-0.png",
                  "runnerFrames": ["frame-0.png", "frame-1.png", "frame-2.png"],
                  "frameDurationMs": 96,
                  "trailColors": ["#112233"]
                }
                """.trimIndent(),
            )

            val theme = BrandThemeLoader.loadFromDirectory(dir)
            assertEquals(3, theme.runnerFrames?.size)
            assertEquals(96, theme.frameDurationMs)
            assertTrue(theme.hasAnimatedRunner)

            fun paintedCenter(frameIndex: Int): Int {
                val canvas = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
                val g = canvas.createGraphics()
                try {
                    theme.paintRunner(g, 0, 0, 16, 16, TravelDirection.RIGHT, frameIndex = frameIndex)
                } finally {
                    g.dispose()
                }
                return canvas.getRGB(8, 8)
            }

            assertEquals(Color(0xDC, 0x26, 0x26).rgb, paintedCenter(0))
            assertEquals(Color(0x16, 0xA3, 0x4A).rgb, paintedCenter(1))
            assertEquals(Color(0x25, 0x63, 0xEB).rgb, paintedCenter(2))
            // Indices wrap, including negative ones.
            assertEquals(Color(0xDC, 0x26, 0x26).rgb, paintedCenter(3))
            assertEquals(Color(0x25, 0x63, 0xEB).rgb, paintedCenter(-1))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun animatedRunnerFlipsCurrentFrameOnReverseAndDedicatedReverseWins() {
        val dir = Files.createTempDirectory("brandbar-runner-frames-reverse")
        try {
            val asymmetric = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val color = if (x < 8) Color(0xDC, 0x26, 0x26) else Color(0x06, 0xB6, 0xD4)
                    asymmetric.setRGB(x, y, color.rgb)
                }
            }
            ImageIO.write(asymmetric, "PNG", dir.resolve("asym.png").toFile())
            writeSolidPng(dir.resolve("reverse.png"), 16, 16, Color(0x16, 0xA3, 0x4A))
            Files.writeString(
                dir.resolve("theme.json"),
                """
                {
                  "name": "Animated Reverse",
                  "runnerImage": "asym.png",
                  "runnerFrames": ["asym.png"],
                  "reverseRunnerImage": "reverse.png",
                  "flipRunnerOnReverse": true,
                  "trailColors": ["#112233"]
                }
                """.trimIndent(),
            )
            val theme = BrandThemeLoader.loadFromDirectory(dir)

            fun paint(direction: TravelDirection): BufferedImage {
                val canvas = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
                val g = canvas.createGraphics()
                try {
                    theme.paintRunner(g, 0, 0, 16, 16, direction, frameIndex = 0)
                } finally {
                    g.dispose()
                }
                return canvas
            }

            // Right: the frame as authored. Left: the dedicated reverse runner wins.
            assertEquals(Color(0xDC, 0x26, 0x26).rgb, paint(TravelDirection.RIGHT).getRGB(2, 8))
            assertEquals(Color(0x16, 0xA3, 0x4A).rgb, paint(TravelDirection.LEFT).getRGB(8, 8))

            // Without a dedicated reverse runner the current frame flips.
            val flipped = theme.copy(reverseRunner = null)
            val leftCanvas = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
            val g = leftCanvas.createGraphics()
            try {
                flipped.paintRunner(g, 0, 0, 16, 16, TravelDirection.LEFT, frameIndex = 0)
            } finally {
                g.dispose()
            }
            assertEquals(Color(0x06, 0xB6, 0xD4).rgb, leftCanvas.getRGB(2, 8))
            assertEquals(Color(0xDC, 0x26, 0x26).rgb, leftCanvas.getRGB(13, 8))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun invalidRunnerFramesAndFrameDurationAreRejected() {
        val empty = loadFailure(
            """{"name":"EmptyFrames","runnerImage":"runner.png","trailColors":["#112233"],"runnerFrames":[]}""",
        )
        assertTrue(empty.message, empty.message!!.contains("runnerFrames"))
        assertTrue(empty.message, empty.message!!.contains("empty"))

        val orphanDuration = loadFailure(
            """{"name":"OrphanDuration","runnerImage":"runner.png","trailColors":["#112233"],"frameDurationMs":32}""",
        )
        assertTrue(orphanDuration.message, orphanDuration.message!!.contains("frameDurationMs"))
        assertTrue(orphanDuration.message, orphanDuration.message!!.contains("requires 'runnerFrames'"))

        for (duration in listOf(7, 1001)) {
            val outOfRange = loadFailure(
                """{"name":"BadDuration","runnerImage":"runner.png","trailColors":["#112233"],""" +
                    """"runnerFrames":["runner.png"],"frameDurationMs":$duration}""",
            )
            assertTrue(outOfRange.message, outOfRange.message!!.contains("frameDurationMs"))
            assertTrue(outOfRange.message, outOfRange.message!!.contains("between 8 and 1000"))
        }

        val fractional = loadFailure(
            """{"name":"FractionalDuration","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"runnerFrames":["runner.png"],"frameDurationMs":32.5}""",
        )
        assertTrue(fractional.message, fractional.message!!.contains("frameDurationMs"))
        assertTrue(fractional.message, fractional.message!!.contains("must be an integer"))

        val missingFrame = loadFailure(
            """{"name":"MissingFrame","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"runnerFrames":["runner.png","missing-frame.png"],"frameDurationMs":32}""",
        )
        assertTrue(missingFrame.message, missingFrame.message!!.contains("runnerFrames[1]"))
        assertTrue(missingFrame.message, missingFrame.message!!.contains("missing-frame.png"))

        val blankFrame = loadFailure(
            """{"name":"BlankFrame","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"runnerFrames":["runner.png"," "],"frameDurationMs":32}""",
        )
        assertTrue(blankFrame.message, blankFrame.message!!.contains("blank"))

        val nonStringFrame = loadFailure(
            """{"name":"NumericFrame","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"runnerFrames":[123],"frameDurationMs":32}""",
        )
        assertTrue(nonStringFrame.message, nonStringFrame.message!!.contains("runnerFrames"))
        assertTrue(nonStringFrame.message, nonStringFrame.message!!.contains("must be a string"))

        val stringInsteadOfList = loadFailure(
            """{"name":"StringFrames","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"runnerFrames":"runner.png","frameDurationMs":32}""",
        )
        assertTrue(
            stringInsteadOfList.message,
            stringInsteadOfList.message!!.contains("array of strings or null"),
        )

        // Frames are a top-level animation sequence, not a per-scheme palette field.
        val paletteFrame = loadFailure(
            """{"name":"PaletteFrame","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"dark":{"runnerFrames":["runner.png"]}}""",
        )
        assertTrue(paletteFrame.message, paletteFrame.message!!.contains("runnerFrames"))
        assertTrue(paletteFrame.message, paletteFrame.message!!.contains("theme.json 'dark'"))

        val singularTypo = loadFailure(
            """{"name":"FrameTypo","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"runnerFrame":["runner.png"]}""",
        )
        assertTrue(singularTypo.message, singularTypo.message!!.contains("did you mean 'runnerFrames'"))
    }

    @Test
    fun utf8BomPrefixedThemeJsonLoadsWithSameNameAndColors() {
        val json =
            """{"name":"Bom Brand","runnerImage":"runner.png","trailColors":["#112233"],""" +
                """"trackColor":"#445566","borderColor":"#778899"}"""
        val bomBytes = ("\uFEFF" + json).toByteArray(StandardCharsets.UTF_8)
        val theme = loadFromBytes(bomBytes)
        assertEquals("Bom Brand", theme.name)
        assertEquals(listOf(Color(0x11, 0x22, 0x33)), theme.trailColors)
        assertEquals(Color(0x44, 0x55, 0x66), theme.trackColor)
        assertEquals(Color(0x77, 0x88, 0x99), theme.borderColor)
        // And it paints.
        val img = theme.runner.toBufferedImage(16, 16, scale = 1.0)
        assertTrue(img.width > 0 && img.height > 0)
    }

    @Test
    fun doubleBomAndUtf16BomFailClearlyAndStrictJsonIsUnchanged() {
        val json = """{"name":"Bom","runnerImage":"runner.png","trailColors":["#112233"]}"""

        // Only a single BOM is stripped; a second one still fails the parse.
        val doubleBom = ("\uFEFF\uFEFF" + json).toByteArray(StandardCharsets.UTF_8)
        assertThrows(BrandThemeException::class.java) { loadFromBytes(doubleBom) }

        // UTF-16 BOM gets a clear error, not gibberish.
        val utf16Bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            json.toByteArray(StandardCharsets.UTF_16LE)
        val utf16Failure = loadFailure(utf16Bytes)
        assertTrue(utf16Failure.message, utf16Failure.message!!.contains("UTF-16"))
        assertTrue(utf16Failure.message, utf16Failure.message!!.contains("UTF-8"))

        // BrandJson stays strict even once the BOM is stripped.
        val trailingComma = loadFailure(
            ("\uFEFF" + """{"name":"Bom","runnerImage":"runner.png","trailColors":["#112233"],}""")
                .toByteArray(StandardCharsets.UTF_8),
        )
        assertTrue(
            trailingComma.message,
            trailingComma.message!!.contains(BRAND_JSON_STRICT_MESSAGE),
        )
    }

    private fun loadFromBytes(themeJsonBytes: ByteArray): BrandTheme {
        val dir = Files.createTempDirectory("brandbar-bytes")
        try {
            writeSolidPng(dir.resolve("runner.png"), 16, 16, Color.WHITE)
            Files.write(dir.resolve("theme.json"), themeJsonBytes)
            return BrandThemeLoader.loadFromDirectory(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun loadFailure(themeJsonBytes: ByteArray): BrandThemeException {
        val dir = Files.createTempDirectory("brandbar-bytes-invalid")
        try {
            writeSolidPng(dir.resolve("runner.png"), 16, 16, Color.WHITE)
            Files.write(dir.resolve("theme.json"), themeJsonBytes)
            return assertThrows(BrandThemeException::class.java) {
                BrandThemeLoader.loadFromDirectory(dir)
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun loadFailure(json: String): BrandThemeException =
        loadFailure(json.toByteArray(StandardCharsets.UTF_8))

    private fun assertInvalidThemeJson(json: String, createRunner: Boolean = true) {
        val dir = Files.createTempDirectory("brandbar-invalid")
        try {
            if (createRunner) {
                writeSolidPng(dir.resolve("runner.png"), 16, 16, Color.WHITE)
            }
            Files.writeString(dir.resolve("theme.json"), json)
            assertThrows(BrandThemeException::class.java) {
                BrandThemeLoader.loadFromDirectory(dir)
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun writeSolidPng(path: Path, width: Int, height: Int, color: Color) {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        try {
            g.color = color
            g.fillRect(0, 0, width, height)
        } finally {
            g.dispose()
        }
        ImageIO.write(img, "PNG", path.toFile())
    }
}
