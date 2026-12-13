package dev.willc.brandbar

import org.junit.Assert.fail
import org.junit.Assume
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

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
                } else if (!Files.readAllBytes(file).contentEquals(Files.readAllBytes(fresh))) {
                    drifted += "$fileName (committed $file vs fresh $fresh)"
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
                    "Committed docs/gallery PNG(s) differ byte-for-byte from a fresh " +
                        "renderExampleScreenshots render: $drifted. " +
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
