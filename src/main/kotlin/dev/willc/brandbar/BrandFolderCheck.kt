package dev.willc.brandbar

import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.system.exitProcess

data class BrandFolderCheckResult(
    val directory: Path,
    val ok: Boolean,
    val detail: String,
)

object BrandFolderCheck {
    fun check(directory: Path): BrandFolderCheckResult {
        return try {
            val theme = BrandThemeLoader.loadFromDirectory(directory)
            BrandFolderCheckResult(
                directory = directory,
                ok = true,
                detail = "OK ${directory.toAbsolutePath()} (${theme.name})",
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
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            System.err.println("Usage: VerifyBrandFolderCli <brand-directory>...")
            System.err.println(BRAND_JSON_STRICT_MESSAGE)
            exitProcess(2)
        }
        println(BRAND_JSON_STRICT_MESSAGE)
        var failed = false
        for (arg in args) {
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
        }
        if (failed) {
            exitProcess(1)
        }
    }
}
