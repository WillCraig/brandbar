package dev.willc.brandbar

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.Dimension
import java.awt.Insets
import java.awt.image.BufferedImage
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.UIDefaults
import javax.swing.UIManager
import javax.swing.plaf.UIResource
import javax.swing.plaf.basic.BasicProgressBarUI

class BrandProgressBarInstallerTest {
    private var previousUiValue: Any? = null
    private var previousClassMapping: Any? = null

    @Before
    fun captureDefaults() {
        val defaults = UIManager.getDefaults()
        previousUiValue = defaults[BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY]
        previousClassMapping = defaults[BrandProgressBarUI::class.java.name]
    }

    @After
    fun restoreDefaults() {
        val defaults = UIManager.getDefaults()
        if (previousUiValue != null) {
            defaults[BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY] = previousUiValue
        } else {
            defaults.remove(BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY)
        }
        if (previousClassMapping != null) {
            defaults[BrandProgressBarUI::class.java.name] = previousClassMapping
        } else {
            defaults.remove(BrandProgressBarUI::class.java.name)
        }
    }

    @Test
    fun installRegistersUiOnUiManagerAndReinstallsAfterThemeReset() {
        BrandProgressBarInstaller.install()
        assertEquals(
            BrandProgressBarUI::class.java.name,
            UIManager.get(BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY),
        )
        assertEquals(
            BrandProgressBarUI::class.java,
            UIManager.getDefaults()[BrandProgressBarUI::class.java.name],
        )

        val progressBar = JProgressBar(0, 100)
        assertTrue(
            "Expected newly constructed JProgressBar to use BrandProgressBarUI, got ${progressBar.ui::class.java.name}",
            progressBar.ui is BrandProgressBarUI,
        )

        // Simulate a Look-and-Feel switch resetting ProgressBarUI back to BasicProgressBarUI.
        UIManager.getDefaults()[BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY] = BasicProgressBarUI::class.java.name
        progressBar.updateUI()
        assertFalse(progressBar.ui is BrandProgressBarUI)

        // Reinstall via the same entry point LafManagerListener and ApplicationActivationListener invoke.
        BrandProgressBarInstaller.install()
        progressBar.updateUI()
        assertTrue(progressBar.ui is BrandProgressBarUI)

        BrandProgressBarInstaller.uninstall()
        val afterUninstall = JProgressBar(0, 100)
        assertFalse(afterUninstall.ui is BrandProgressBarUI)
    }

    // #47: turning the brand off must restore the platform bar exactly.
    @Test
    fun brandedThenDisabledBarPaintsIdenticallyToFreshPlatformBar() {
        BrandThemeHolder.resetForTests()
        try {
            BrandProgressBarInstaller.install()
            val branded = determinateBar()
            assertTrue(branded.ui is BrandProgressBarUI)
            assertFalse(branded.isOpaque)
            assertTrue(
                "Branded border must be a UIResource so the platform UI replaces it",
                branded.border is UIResource,
            )

            BrandProgressBarInstaller.uninstall()
            branded.updateUI()
            val fresh = determinateBar()
            assertMatchesFreshPlatformBar(branded, fresh)
        } finally {
            cleanup()
        }
    }

    // #47: the bad-folder failure path must also leave the platform bar alone.
    @Test
    fun badFolderFailureAfterBrandingRestoresPlatformBarWithoutLeak() {
        BrandThemeHolder.resetForTests()
        try {
            BrandProgressBarInstaller.install()
            val branded = determinateBar()
            assertTrue(branded.ui is BrandProgressBarUI)

            BrandThemeHolder.resetForTests()
            BrandThemeHolder.loadBundledTheme = { throw BrandThemeException("bad brand folder") }
            BrandThemeHolder.loadDirectoryTheme = { throw BrandThemeException("bad brand folder") }
            BrandThemeHolder.failureNotifier = {}

            BrandProgressBarInstaller.install()
            assertFalse(
                UIManager.get(BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY) ==
                    BrandProgressBarUI::class.java.name,
            )
            branded.updateUI()
            val fresh = determinateBar()
            assertMatchesFreshPlatformBar(branded, fresh)
        } finally {
            cleanup()
        }
    }

    // #51: a second install() (IDE re-activation) is a no-op.
    @Test
    fun secondInstallIsNoOpPreservingUiInstanceOffsetAndTimer() {
        BrandThemeHolder.resetForTests()
        BrandUiAnimation.enabledOverride = true
        var ui: BrandProgressBarUI? = null
        try {
            BrandProgressBarInstaller.install()
            val bar = JProgressBar().apply {
                isIndeterminate = true
                size = Dimension(320, 28)
                preferredSize = size
            }
            val brandUi = bar.ui as BrandProgressBarUI
            ui = brandUi
            brandUi.indeterminateState = IndeterminateState(offsetPx = 120, direction = TravelDirection.RIGHT)
            brandUi.startAnimationForTest()
            val timer = brandUi.animationTimerForTest()
            assertTrue(timer?.isRunning == true)

            BrandProgressBarInstaller.install()

            assertSame(brandUi, bar.ui)
            assertTrue(brandUi.animationTimerForTest() === timer && timer?.isRunning == true)
            timer?.stop()
            assertEquals(120, brandUi.indeterminateState.offsetPx)
        } finally {
            ui?.animationTimerForTest()?.stop()
            cleanup()
        }
    }

    // #51: the no-op second install must not rewrite UIDefaults either.
    @Test
    fun secondInstallWithUnchangedThemeAndSchemeDoesNotRewriteDefaults() {
        BrandThemeHolder.resetForTests()
        BrandColorScheme.resetForTests()
        BrandColorScheme.darkOverride = true
        try {
            val defaults = CountingDefaults()
            BrandProgressBarInstaller.install(defaults)
            assertEquals(
                BrandProgressBarUI::class.java.name,
                defaults[BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY],
            )
            assertEquals(BrandProgressBarUI::class.java, defaults[BrandProgressBarUI::class.java.name])

            defaults.brandPuts = 0
            BrandProgressBarInstaller.install(defaults)
            BrandProgressBarInstaller.install(defaults)
            assertEquals(0, defaults.brandPuts)
        } finally {
            cleanup()
        }
    }

    // #51: a refresh repaints branded bars (preserving state) and only
    // updateUI()s bars not yet on the desired UI, in both directions.
    @Test
    fun refreshRepaintsBrandedBarsAndUpdatesOnlyMismatchedBars() {
        BrandThemeHolder.resetForTests()
        BrandUiAnimation.enabledOverride = true
        var ui: BrandProgressBarUI? = null
        try {
            BrandProgressBarInstaller.uninstall()
            val platformBar = determinateBar()
            assertFalse(platformBar.ui is BrandProgressBarUI)

            BrandProgressBarInstaller.install()
            val brandedBar = JProgressBar().apply {
                isIndeterminate = true
                size = Dimension(320, 28)
                preferredSize = size
            }
            val brandUi = brandedBar.ui as BrandProgressBarUI
            ui = brandUi
            brandUi.indeterminateState = IndeterminateState(offsetPx = 120, direction = TravelDirection.RIGHT)
            brandUi.startAnimationForTest()
            val timer = brandUi.animationTimerForTest()
            assertTrue(timer?.isRunning == true)

            val panel = JPanel().apply {
                add(brandedBar)
                add(platformBar)
            }
            BrandProgressBarInstaller.refreshHierarchy(panel)
            assertSame(brandUi, brandedBar.ui)
            assertTrue(brandUi.animationTimerForTest() === timer && timer?.isRunning == true)
            assertTrue(platformBar.ui is BrandProgressBarUI)
            timer?.stop()
            assertEquals(120, brandUi.indeterminateState.offsetPx)

            // Scheme change: still a repaint for branded bars, state survives.
            BrandLafListener().applyScheme(dark = false)
            BrandProgressBarInstaller.refreshHierarchy(panel)
            assertSame(brandUi, brandedBar.ui)
            assertEquals(120, brandUi.indeterminateState.offsetPx)

            BrandProgressBarInstaller.uninstall()
            BrandProgressBarInstaller.refreshHierarchy(panel)
            assertFalse(brandedBar.ui is BrandProgressBarUI)
            assertFalse(platformBar.ui is BrandProgressBarUI)
        } finally {
            ui?.animationTimerForTest()?.stop()
            cleanup()
        }
    }

    private class CountingDefaults : UIDefaults() {
        var brandPuts = 0

        override fun put(key: Any?, value: Any?): Any? {
            if (key == BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY ||
                key == BrandProgressBarUI::class.java.name
            ) {
                brandPuts++
            }
            return super.put(key, value)
        }
    }

    private fun cleanup() {
        BrandProgressBarInstaller.uninstall()
        BrandThemeHolder.resetForTests()
        BrandColorScheme.resetForTests()
        BrandUiAnimation.enabledOverride = null
    }

    private fun determinateBar(): JProgressBar = JProgressBar(0, 100).apply {
        value = 40
        size = Dimension(200, 22)
        preferredSize = size
    }

    private fun assertMatchesFreshPlatformBar(bar: JProgressBar, fresh: JProgressBar) {
        assertFalse(bar.ui is BrandProgressBarUI)
        assertFalse(fresh.ui is BrandProgressBarUI)
        assertTrue(
            "isOpaque leaked: was branded=${bar.isOpaque} fresh=${fresh.isOpaque}",
            bar.isOpaque == fresh.isOpaque,
        )
        assertEquals(
            "border class leaked: was branded=${bar.border?.javaClass?.name} fresh=${fresh.border?.javaClass?.name}",
            fresh.border?.javaClass,
            bar.border?.javaClass,
        )
        assertEquals(borderInsetsOf(fresh), borderInsetsOf(bar))
        assertEquals(
            0,
            differingPixels(paintOverSolid(bar), paintOverSolid(fresh)),
        )
    }

    private fun borderInsetsOf(bar: JProgressBar): Insets {
        val insets = bar.border?.getBorderInsets(bar)
        return Insets(insets?.top ?: 0, insets?.left ?: 0, insets?.bottom ?: 0, insets?.right ?: 0)
    }

    private fun paintOverSolid(bar: JProgressBar): BufferedImage {
        val image = BufferedImage(bar.width, bar.height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = Color(0xFF, 0x00, 0xFF)
            graphics.fillRect(0, 0, image.width, image.height)
            bar.paint(graphics)
        } finally {
            graphics.dispose()
        }
        return image
    }

    private fun differingPixels(a: BufferedImage, b: BufferedImage): Int {
        assertEquals(a.width, b.width)
        assertEquals(a.height, b.height)
        var differing = 0
        for (y in 0 until a.height) {
            for (x in 0 until a.width) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    differing++
                }
            }
        }
        return differing
    }
}
