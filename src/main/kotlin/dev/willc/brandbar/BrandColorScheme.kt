package dev.willc.brandbar

import com.intellij.ide.ui.LafManager
import com.intellij.openapi.application.ApplicationManager

internal object BrandColorScheme {
    @Volatile
    var darkOverride: Boolean? = null

    @Volatile
    private var capturedDark: Boolean? = null

    fun isDark(): Boolean = darkOverride ?: capturedDark ?: detectDark()

    fun capture(dark: Boolean) {
        capturedDark = dark
    }

    fun resetForTests() {
        darkOverride = null
        capturedDark = null
    }

    fun detectDark(): Boolean {
        val application = try {
            ApplicationManager.getApplication()
        } catch (_: Throwable) {
            null
        } ?: return true
        if (application.isDisposed) {
            return true
        }
        return try {
            LafManager.getInstance().currentUIThemeLookAndFeel?.isDark ?: true
        } catch (_: Throwable) {
            true
        }
    }
}
