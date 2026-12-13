package dev.willc.brandbar

import org.junit.Assert.fail
import org.junit.Assume
import org.junit.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max

class GalleryDriftTest {
    private val examplesRoot: Path = System.getProperty("brandbar.examples.dir")
        ?.takeIf { it.isNotBlank() }
        ?.let { Path.of(it) }
        ?: Path.of("examples/themes")

    private val galleryDir: Path = System.getProperty("brandbar.gallery.dir")
        ?.takeIf { it.isNotBlank() }
        ?.let { Path.of(it) }
        ?: Path.of("docs/gallery")

    @Test
    fun committedGalleryMatchesFreshRender() {
        Assume.assumeTrue(
            "Skipping gallery drift check: docs/gallery is absent at $galleryDir " +
                "(a fork that deletes it is not blocked)",
            Files.isDirectory(galleryDir),
        )
        val committed = Files.list(galleryDir).use { stream ->
            stream.filter { Files.isRegularFile(it) }.sorted().toList()
        }
        Assume.assumeTrue(
            "Skipping gallery drift check: docs/gallery at $galleryDir contains no files",
            committed.isNotEmpty(),
        )
        Assume.assumeTrue(
            "Skipping gallery drift check: examples/themes is absent at $examplesRoot",
            Files.isDirectory(examplesRoot),
        )

        val freshDir = Files.createTempDirectory("brandbar-gallery-drift")
        try {
            BrandScreenshotRenderer.renderGallery(freshDir, examplesRoot)
            val drifted = mutableListOf<String>()
            val withoutCounterpart = mutableListOf<String>()
            for (file in committed) {
                val fileName = file.fileName.toString()
                val fresh = freshCounterpart(fileName, freshDir)
                if (fresh == null || !Files.isRegularFile(fresh)) {
                    withoutCounterpart += fileName
                    continue
                }
                val committedImage = ImageIO.read(file.toFile())
                val freshImage = ImageIO.read(fresh.toFile())
                if (committedImage == null || freshImage == null) {
                    drifted += "$fileName (committed or fresh PNG does not decode)"
                    continue
                }
                val comparison = compareGalleryImages(committedImage, freshImage)
                if (comparison.differs) {
                    drifted += "$fileName (committed $file vs fresh $fresh: ${comparison.describe()})"
                }
            }
            if (withoutCounterpart.isNotEmpty()) {
                fail(
                    "Committed docs/gallery file(s) have no fresh counterpart from " +
                        "renderExampleScreenshots: $withoutCounterpart. " +
                        regenerationHint(),
                )
            }
            if (drifted.isNotEmpty()) {
                fail(
                    "Committed docs/gallery PNG(s) differ from a fresh " +
                        "renderExampleScreenshots render by more than rasterizer/font variance: $drifted. " +
                        regenerationHint(),
                )
            }
        } finally {
            freshDir.toFile().deleteRecursively()
        }
    }

    private fun freshCounterpart(fileName: String, freshDir: Path): Path? = when {
        fileName == "gallery-overview.png" -> freshDir.resolve(fileName)
        fileName.endsWith("-050.png") ->
            freshDir.resolve(fileName.removeSuffix("-050.png")).resolve("determinate-050.png")
        else -> null
    }

    private fun regenerationHint(): String =
        "Regenerate with ./gradlew renderExampleScreenshots, then copy " +
            "build/reports/example-screenshots/gallery-overview.png to docs/gallery/ and each " +
            "build/reports/example-screenshots/<slug>/determinate-050.png to " +
            "docs/gallery/<slug>-050.png."
}

/**
 * Outcome of comparing a committed gallery PNG against a fresh render.
 * [differs] is the drift verdict; the counts explain it in failure output.
 */
internal data class GalleryComparison(
    val differs: Boolean,
    val dimensionMismatch: Boolean = false,
    val totalPixels: Int = 0,
    val anyDeltaPixels: Int = 0,
    val largeDeltaPixels: Int = 0,
    val maxDelta: Int = 0,
) {
    fun describe(): String =
        if (dimensionMismatch) {
            "image dimensions differ"
        } else {
            "%.3f%% of pixels differ at all, %.3f%% by more than %d/255 in a channel, max delta %d".format(
                100.0 * anyDeltaPixels / totalPixels.coerceAtLeast(1),
                100.0 * largeDeltaPixels / totalPixels.coerceAtLeast(1),
                LARGE_DELTA,
                maxDelta,
            )
        }

    companion object {
        /** Per-channel delta above which a pixel counts as "large". */
        const val LARGE_DELTA = 8

        /** Fail when more than this fraction of pixels differs at all. */
        const val MAX_ANY_DELTA_FRACTION = 0.05

        /** Fail when more than this fraction of pixels differs by > [LARGE_DELTA]. */
        const val MAX_LARGE_DELTA_FRACTION = 0.03
    }
}

/**
 * Pixel comparison with rasterizer/font-variance tolerance.
 *
 * Java2D rendering is not byte-stable across environments: SVG shape
 * antialiasing coverage rounds differently between JDK builds/OSes, and
 * fontconfig resolves `Font.SANS_SERIF` to different fonts (changing card
 * label glyphs) on different distros. Measured on the committed gallery:
 * byte-identical on the machine that generated it, but a fresh render on
 * another Linux box differs by at most 1/255 on <=0.05% of pixels (runner
 * edges in beer/google/peter-griffin), and GitHub's ubuntu runners differ
 * on every file. Byte-for-byte equality can therefore never pass
 * everywhere, and regenerating on one machine just moves the failure to
 * the others.
 *
 * Genuine drift (bar geometry, colors, runner artwork) changes orders of
 * magnitude more pixels, so fail only when the change is widespread:
 * dimensions differ, >5% of pixels differ at all (catches systematic
 * small shifts), or >3% differ by more than [GalleryComparison.LARGE_DELTA]
 * in a channel. The 3% gate is sized from measurement: swapping the whole
 * label font (Liberation Sans vs Noto Sans, AA off) changes up to 2.0% of a
 * strip card's pixels (the longest caption) with large deltas, so the gate
 * must sit above a full font swap for environments where the renderer's
 * pinned font is unavailable. The geometry/color drift this test was
 * written for changed far more than that.
 */
internal fun compareGalleryImages(committed: BufferedImage, fresh: BufferedImage): GalleryComparison {
    if (committed.width != fresh.width || committed.height != fresh.height) {
        return GalleryComparison(differs = true, dimensionMismatch = true)
    }
    val width = committed.width
    val height = committed.height
    val total = width * height
    val committedPixels = IntArray(total)
    val freshPixels = IntArray(total)
    committed.getRGB(0, 0, width, height, committedPixels, 0, width)
    fresh.getRGB(0, 0, width, height, freshPixels, 0, width)
    var anyDelta = 0
    var largeDelta = 0
    var maxDelta = 0
    for (i in 0 until total) {
        val a = committedPixels[i]
        val b = freshPixels[i]
        val delta = max(
            abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
            max(
                abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)),
                abs((a and 0xFF) - (b and 0xFF)),
            ),
        )
        if (delta > 0) {
            anyDelta++
            if (delta > GalleryComparison.LARGE_DELTA) largeDelta++
            if (delta > maxDelta) maxDelta = delta
        }
    }
    val differs = total > 0 && (
        anyDelta.toDouble() / total > GalleryComparison.MAX_ANY_DELTA_FRACTION ||
            largeDelta.toDouble() / total > GalleryComparison.MAX_LARGE_DELTA_FRACTION
        )
    return GalleryComparison(
        differs = differs,
        totalPixels = total,
        anyDeltaPixels = anyDelta,
        largeDeltaPixels = largeDelta,
        maxDelta = maxDelta,
    )
}
