package dev.willc.brandbar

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
        } catch (failure: BrandThemeException) {
            val loaderMessage = failure.message ?: "Brand theme failed to load"
            BrandFolderCheckResult(
                directory = directory,
                ok = false,
                detail = "FAIL ${directory.toAbsolutePath()}\n$loaderMessage\n$BRAND_JSON_STRICT_MESSAGE",
            )
        }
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
            val result = BrandFolderCheck.check(Path.of(arg))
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
