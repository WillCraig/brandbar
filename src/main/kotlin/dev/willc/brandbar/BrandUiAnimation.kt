package dev.willc.brandbar

import com.intellij.ide.ui.UISettings
import java.awt.GraphicsEnvironment

/**
 * Whether indeterminate bars should run their frame timer.
 *
 * Tests set [enabledOverride]. Otherwise this follows the 2024.3 preference
 * `UISettings.animatedScrolling` ("Animated smooth scrolling"). Headless runs
 * stay still, matching `Animator`.
 */
internal object BrandUiAnimation {
    var enabledOverride: Boolean? = null

    fun isEnabled(): Boolean = enabledOverride ?: platformEnabled()

    private fun platformEnabled(): Boolean {
        if (GraphicsEnvironment.isHeadless()) {
            return false
        }
        return try {
            UISettings.shadowInstance.animatedScrolling
        } catch (_: Throwable) {
            true
        }
    }
}
