package dev.willc.brandbar

import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.system.exitProcess

data class BrandFolderCheckResult(
    val directory: Path,
    val ok: Boolean,
    val detail: String,
    /** WCAG contrast warnings for the loaded theme; empty when it fails to load. */
    val warnings: List<String> = emptyList(),
)

object BrandFolderCheck {
    fun check(directory: Path): BrandFolderCheckResult {
        return try {
            val theme = BrandThemeLoader.loadFromDirectory(directory)
            BrandFolderCheckResult(
                directory = directory,
                ok = true,
                detail = "OK ${directory.toAbsolutePath()} (${theme.name})",
                warnings = BrandContrast.warningsFor(theme).map { it.message },
            )
        } catch (failure: Exception) {
            val loaderMessage = wrapBrandThemeLoadFailure(directory.toString(), failure).message
                ?: "Brand theme failed to load"
            BrandFolderCheckResult(
                directory = directory,
                ok = false,
                detail = "FAIL ${directory.toAbsolutePath()}\n$loaderMessage\n$BRAND_JSON_STRICT_MESSAGE",
            )
        }
    }
}

/**
 * Wraps a non-[BrandThemeException] load failure (for example an
 * [InvalidPathException] from `Path.of` on a setting containing a NUL, or an
 * `AccessDeniedException` from reading an unreadable `theme.json`) in a
 * [BrandThemeException] naming the directory and the exception type.
 * [BrandThemeException]s pass through unchanged so existing loader messages stay exact.
 */
internal fun wrapBrandThemeLoadFailure(directory: String, failure: Exception): BrandThemeException {
    if (failure is BrandThemeException) {
        return failure
    }
    val type = failure.javaClass.simpleName
    val detail = failure.message ?: type
    return if (failure is InvalidPathException) {
        BrandThemeException(
            "Brand directory is not a valid path: '$directory' ($type: $detail)",
            failure,
        )
    } else {
        BrandThemeException(
            "Failed to load brand theme from directory '$directory': $type: $detail",
            failure,
        )
    }
}

object VerifyBrandFolderCli {
    private const val STRICT_CONTRAST_FLAG = "--strict-contrast"

    @JvmStatic
    fun main(args: Array<String>) {
        // --strict-contrast (what the Gradle task passes for the folders this repo
        // ships) makes contrast warnings fatal; without it a user's own folder
        // stays warning-only and only a load failure exits non-zero.
        val strictContrast = args.contains(STRICT_CONTRAST_FLAG)
        val directories = args.filter { it != STRICT_CONTRAST_FLAG }
        if (directories.isEmpty()) {
            System.err.println("Usage: VerifyBrandFolderCli [--strict-contrast] <brand-directory>...")
            System.err.println(BRAND_JSON_STRICT_MESSAGE)
            exitProcess(2)
        }
        println(BRAND_JSON_STRICT_MESSAGE)
        var failed = false
        for (arg in directories) {
            val directory = try {
                Path.of(arg)
            } catch (failure: InvalidPathException) {
                failed = true
                val loaderMessage = wrapBrandThemeLoadFailure(arg, failure).message
                    ?: "Brand theme failed to load"
                System.err.println("FAIL $arg\n$loaderMessage\n$BRAND_JSON_STRICT_MESSAGE")
                continue
            }
            val result = BrandFolderCheck.check(directory)
            if (result.ok) {
                println(result.detail)
            } else {
                failed = true
                System.err.println(result.detail)
            }
            for (warning in result.warnings) {
                System.err.println("WARN $warning")
                if (strictContrast) {
                    failed = true
                }
            }
        }
        if (failed) {
            exitProcess(1)
        }
    }
}
