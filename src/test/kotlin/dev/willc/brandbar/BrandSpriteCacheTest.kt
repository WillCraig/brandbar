package dev.willc.brandbar

import com.github.weisj.jsvg.parser.LoaderContext
import com.github.weisj.jsvg.parser.SVGLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

class BrandSpriteCacheTest {
    @Test
    fun cachedPlaceholderSvgPaintIsPixelIdenticalToDirectPaint() {
        val bytes = javaClass.getResourceAsStream("/brand/runner.svg").readBytes()
        val raw = svgSprite(bytes)
        val cached = CachedBrandSprite(raw)

        for (scale in listOf(1.0, 2.0)) {
            for (flip in listOf(false, true)) {
                val direct = paintSprite(raw, width = 48, height = 40, scale = scale, flip = flip)
                val firstCached = paintSprite(cached, width = 48, height = 40, scale = scale, flip = flip)
                // Second paint is the cache hit; it must match just like the build paint.
                val secondCached = paintSprite(cached, width = 48, height = 40, scale = scale, flip = flip)
                assertImagesEqual(
                    "scale=$scale flip=$flip first paint",
                    direct, firstCached,
                )
                assertImagesEqual(
                    "scale=$scale flip=$flip cache hit",
                    direct, secondCached,
                )
            }
        }
    }

    @Test
    fun cachedRasterPaintIsPixelIdenticalToDirectPaintWhenFlippedAndScaled() {
        val source = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                val color = if (x < 8) Color(0xDC, 0x26, 0x26) else Color(0x06, 0xB6, 0xD4)
                source.setRGB(x, y, color.rgb)
            }
        }
        val raw = RasterBrandSprite(source, null)
        val cached = CachedBrandSprite(raw)

        for ((width, height, scale) in listOf(Triple(16, 16, 1.0), Triple(32, 32, 1.0), Triple(16, 16, 2.0))) {
            for (flip in listOf(false, true)) {
                val direct = paintSprite(raw, width = width, height = height, scale = scale, flip = flip)
                val cachedPaint = paintSprite(cached, width = width, height = height, scale = scale, flip = flip)
                assertImagesEqual(
                    "size=${width}x$height scale=$scale flip=$flip",
                    direct, cachedPaint,
                )
            }
        }
    }

    @Test
    fun cachedToBufferedImageReturnsFreshOwnedImages() {
        val raw = svgSprite(PLACEHOLDER_SVG)
        val cached = CachedBrandSprite(raw)

        val first = cached.toBufferedImage(24, 20, scale = 1.0)
        val second = cached.toBufferedImage(24, 20, scale = 1.0)
        assertNotSame(first, second)
        assertImagesEqual("delegate toBufferedImage results", first, second)

        // Mutating a returned image must not leak into later calls or paints.
        first.setRGB(12, 10, Color.BLACK.rgb)
        val third = cached.toBufferedImage(24, 20, scale = 1.0)
        assertImagesEqual("mutating a returned image must not corrupt later results", second, third)
        val painted = paintSprite(cached, width = 24, height = 20, scale = 1.0, flip = false)
        assertImagesEqual("mutating a returned image must not corrupt the cache", second, painted)
    }

    @Test
    fun twoHundredFortyPathSvgPaintsFasterFromCacheThanByReRendering() {
        val raw = svgSprite(logo240Svg())
        val cached = CachedBrandSprite(raw)

        // Warm up JIT and build the cached bitmap before timing either side.
        val canvas = BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        try {
            repeat(WARMUP_PAINTS) {
                raw.paint(g, 0, 0, 64, 48, flipHorizontal = false)
                cached.paint(g, 0, 0, 64, 48, flipHorizontal = false)
            }
        } finally {
            g.dispose()
        }

        fun timed(sprite: BrandSprite): Long {
            val graphics = canvas.createGraphics()
            try {
                val start = System.nanoTime()
                repeat(TIMED_PAINTS) {
                    sprite.paint(graphics, 0, 0, 64, 48, flipHorizontal = false)
                }
                return System.nanoTime() - start
            } finally {
                graphics.dispose()
            }
        }

        val directNanos = timed(raw)
        val cachedNanos = timed(cached)
        val directMs = directNanos / 1_000_000.0
        val cachedMs = cachedNanos / 1_000_000.0
        println(
            "240-path SVG paint over $TIMED_PAINTS paints: direct=${"%.1f".format(directMs)}ms " +
                "cached=${"%.1f".format(cachedMs)}ms " +
                "per paint direct=${"%.3f".format(directMs / TIMED_PAINTS)}ms " +
                "cached=${"%.3f".format(cachedMs / TIMED_PAINTS)}ms",
        )
        assertTrue(
            "cached paint (${cachedMs}ms) should be a fraction of direct paint (${directMs}ms)",
            cachedNanos * 2 < directNanos,
        )
    }

    private fun paintSprite(
        sprite: BrandSprite,
        width: Int,
        height: Int,
        scale: Double,
        flip: Boolean,
    ): BufferedImage {
        val image = BufferedImage(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1),
            BufferedImage.TYPE_INT_ARGB,
        )
        val g = image.createGraphics()
        try {
            if (scale != 1.0) {
                g.scale(scale, scale)
            }
            sprite.paint(g, 0, 0, width, height, flipHorizontal = flip)
        } finally {
            g.dispose()
        }
        return image
    }

    private fun assertImagesEqual(message: String, expected: BufferedImage, actual: BufferedImage) {
        assertEquals("$message: width", expected.width, actual.width)
        assertEquals("$message: height", expected.height, actual.height)
        for (y in 0 until expected.height) {
            for (x in 0 until expected.width) {
                assertEquals(
                    "$message: pixel ($x,$y)",
                    expected.getRGB(x, y),
                    actual.getRGB(x, y),
                )
            }
        }
    }

    private fun svgSprite(bytes: ByteArray): SvgBrandSprite {
        val document = ByteArrayInputStream(bytes).use { stream ->
            SVGLoader().load(stream, null, LoaderContext.createDefault())
        } ?: error("test SVG failed to parse")
        val size = document.size()
        return SvgBrandSprite(
            document,
            size.width.roundToInt().coerceAtLeast(1),
            size.height.roundToInt().coerceAtLeast(1),
        )
    }

    private fun logo240Svg(): ByteArray {
        val palette = listOf("#DC2626", "#EA580C", "#F59E0B", "#16A34A", "#0F766E", "#2563EB", "#7C3AED", "#EC4899")
        val paths = StringBuilder()
        for (index in 0 until 240) {
            val x = (index % 16) * 4
            val y = (index / 16) * 3
            val fill = palette[index % palette.size]
            paths.append(
                """<path d="M$x $y h3 v2 h-3 Z" fill="$fill"/>""",
            )
        }
        val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="64" height="48" viewBox="0 0 64 48">$paths</svg>"""
        return svg.toByteArray(StandardCharsets.UTF_8)
    }

    private companion object {
        const val WARMUP_PAINTS = 40
        const val TIMED_PAINTS = 300

        val PLACEHOLDER_SVG = """
            <svg xmlns="http://www.w3.org/2000/svg" width="24" height="20" viewBox="0 0 24 20">
              <polygon points="3,6 8,10 3,14 1,10" fill="#F59E0B"/>
              <polygon points="4,2 23,10 8,10" fill="#F8FAFC"/>
              <polygon points="8,10 23,10 4,18" fill="#38BDF8"/>
              <polygon points="6,10 23,10 8,12" fill="#0F766E"/>
            </svg>
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
    }
}
