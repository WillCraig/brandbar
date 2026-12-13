package dev.willc.brandbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage

class GalleryImageComparisonTest {
    private fun image(width: Int = 100, height: Int = 100, rgb: Int = 0xFF102030.toInt()): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = Color(rgb, true)
            graphics.fillRect(0, 0, width, height)
        } finally {
            graphics.dispose()
        }
        return image
    }

    private fun setPixel(image: BufferedImage, x: Int, y: Int, rgb: Int) {
        image.setRGB(x, y, rgb or 0xFF000000.toInt())
    }

    @Test
    fun identicalImagesDoNotDiffer() {
        val result = compareGalleryImages(image(), image())
        assertFalse(result.differs)
        assertEquals(0, result.anyDeltaPixels)
        assertEquals(0, result.maxDelta)
    }

    @Test
    fun singlePixelOffByOneDoesNotDiffer() {
        val fresh = image()
        setPixel(fresh, 50, 50, 0x112030)
        val result = compareGalleryImages(image(), fresh)
        assertFalse(result.differs)
        assertEquals(1, result.anyDeltaPixels)
        assertEquals(1, result.maxDelta)
    }

    @Test
    fun dimensionMismatchDiffers() {
        val result = compareGalleryImages(image(100, 100), image(101, 100))
        assertTrue(result.differs)
        assertTrue(result.dimensionMismatch)
    }

    @Test
    fun largeChangeOnManyPixelsDiffers() {
        val fresh = image()
        // 4% of pixels change by 200 in a channel: past the large-delta gate.
        for (y in 0 until 4) {
            for (x in 0 until 100) {
                setPixel(fresh, x, y, 0xFF2030)
            }
        }
        assertTrue(compareGalleryImages(image(), fresh).differs)
    }

    @Test
    fun widespreadSmallChangeDiffers() {
        val fresh = image()
        // 20% of pixels shift by 4 (within the large-delta tolerance): the
        // any-delta gate must still catch a systematic change.
        for (y in 0 until 20) {
            for (x in 0 until 100) {
                setPixel(fresh, x, y, 0x142030)
            }
        }
        val result = compareGalleryImages(image(), fresh)
        assertTrue(result.differs)
        assertEquals(0, result.largeDeltaPixels)
    }

    @Test
    fun largeChangeAtFontSwapScaleDoesNotDiffer() {
        val fresh = image()
        // 2% of pixels change completely: the size of a whole label-font swap
        // (measured Liberation Sans vs Noto Sans captions), still under the
        // large-delta gate.
        for (y in 0 until 2) {
            for (x in 0 until 100) {
                setPixel(fresh, x, y, 0xFFFFFF)
            }
        }
        assertFalse(compareGalleryImages(image(), fresh).differs)
    }

    @Test
    fun largeChangeOnFewPixelsDoesNotDiffer() {
        val fresh = image()
        // 0.5% of pixels change completely (a different label font's glyph
        // edges): well under both gates.
        for (y in 0 until 5) {
            for (x in 0 until 10) {
                setPixel(fresh, x, y, 0xFFFFFF)
            }
        }
        val result = compareGalleryImages(image(), fresh)
        assertFalse(result.differs)
        assertEquals(50, result.largeDeltaPixels)
    }
}
