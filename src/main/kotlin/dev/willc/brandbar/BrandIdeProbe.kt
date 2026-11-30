package dev.willc.brandbar

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.ProjectManager
import com.intellij.ui.ExperimentalUI
import java.awt.Component
import java.awt.Container
import java.awt.Dialog
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Robot
import java.awt.Window
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO
import javax.swing.JLabel
import javax.swing.JProgressBar
import javax.swing.UIManager

object BrandIdeProbe {
    const val MODAL_TITLE = "Brand Bar modal probe"
    const val BACKGROUND_TITLE = "Brand Bar background probe"

    private const val HOLD_MS = 25_000L
    private const val MAX_SURFACES = 24

    private val releaseTasks = AtomicBoolean(false)

    @Volatile
    private var taskError: String? = null

    @JvmStatic
    fun verifyInstalled(): String {
        val registeredUi = UIManager.get(BrandProgressBarInstaller.PROGRESS_BAR_UI_KEY)?.toString()
            ?: return "ERROR:UIManager ProgressBarUI key is null"
        if (registeredUi != BrandProgressBarUI::class.java.name) {
            return "ERROR:Expected ${BrandProgressBarUI::class.java.name}, got $registeredUi"
        }
        val sample = JProgressBar(0, 100)
        if (sample.ui !is BrandProgressBarUI) {
            return "ERROR:New JProgressBar received ${sample.ui?.javaClass?.name} instead of BrandProgressBarUI"
        }
        return "OK|registered=${sample.ui.javaClass.name}|newUi=${ExperimentalUI.isNewUI()}"
    }

    @JvmStatic
    fun startModalTask(): String = startTask(modal = true)

    @JvmStatic
    fun startBackgroundTask(): String = startTask(modal = false)

    @JvmStatic
    fun releaseTasks(): String {
        releaseTasks.set(true)
        return "RELEASED"
    }

    @JvmStatic
    fun captureRealIndicators(outputPngPath: String): String {
        taskError?.let { return "ERROR:Task failed: $it" }
        val surfaces = mutableListOf<String>()
        var modalSeen = false
        var backgroundSeen = false
        var brandBars = 0
        var badBars = 0
        val misses = mutableListOf<String>()
        for (window in Window.getWindows()) {
            if (!window.isShowing) continue
            val title = windowTitle(window)
            val texts = mutableListOf<String>()
            collectTexts(window, texts)
            if (mentions(title, texts, MODAL_TITLE)) {
                modalSeen = true
                val before = surfaces.size
                recordSurfaces(window, title, surfaces) { brand, bad ->
                    brandBars += brand
                    badBars += bad
                }
                if (surfaces.size == before) {
                    misses += "modal-chain=${parentChain(findTextComponent(window, MODAL_TITLE))}"
                }
            }
            if (mentions(title, texts, BACKGROUND_TITLE)) {
                backgroundSeen = true
                val roots = if (title.contains(BACKGROUND_TITLE)) {
                    listOf(window)
                } else {
                    findTextComponent(window, BACKGROUND_TITLE)?.let { listOf(ancestor(it, 8)) }.orEmpty()
                }
                val before = surfaces.size
                for (root in roots) {
                    recordSurfaces(root, title, surfaces) { brand, bad ->
                        brandBars += brand
                        badBars += bad
                    }
                }
                if (surfaces.size == before) {
                    misses += "background-chain=${parentChain(findTextComponent(window, BACKGROUND_TITLE))}"
                }
            }
        }
        val pngSize = writeScreen(outputPngPath)
        val summary = "newUi=${ExperimentalUI.isNewUI()}|modal=$modalSeen|background=$backgroundSeen|" +
            "brandBars=$brandBars|badBars=$badBars|png=$pngSize|surfaces=${surfaces.joinToString(",")}"
        val withMisses = if (misses.isEmpty()) summary else "$summary|misses=${misses.joinToString(";")}"
        if (badBars > 0) {
            return "ERROR:JProgressBar UI was not BrandProgressBarUI|$withMisses"
        }
        if ((modalSeen || backgroundSeen) && brandBars == 0 && surfaces.none { it.endsWith("not-jprogressbar") }) {
            return "ERROR:Task text is showing but no progress surface was found|$withMisses"
        }
        return "OK|$withMisses"
    }

    private fun startTask(modal: Boolean): String {
        val project = ProjectManager.getInstance().openProjects.firstOrNull()
            ?: return "ERROR:No open project"
        releaseTasks.set(false)
        taskError = null
        val title = if (modal) MODAL_TITLE else BACKGROUND_TITLE
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                val task = if (modal) {
                    object : Task.Modal(project, title, true) {
                        override fun run(indicator: ProgressIndicator) {
                            hold(indicator, fraction = 0.42, text = title)
                        }
                    }
                } else {
                    object : Task.Backgroundable(project, title, true) {
                        override fun run(indicator: ProgressIndicator) {
                            hold(indicator, fraction = 0.66, text = title)
                        }
                    }
                }
                ProgressManager.getInstance().run(task)
            } catch (err: Throwable) {
                taskError = "${if (modal) "modal" else "background"}:${err.javaClass.name}:${err.message}"
            }
        }
        return "STARTED|title=$title|newUi=${ExperimentalUI.isNewUI()}"
    }

    private fun hold(indicator: ProgressIndicator, fraction: Double, text: String) {
        indicator.isIndeterminate = false
        indicator.fraction = fraction
        indicator.text = text
        val deadline = System.currentTimeMillis() + HOLD_MS
        while (!releaseTasks.get() && System.currentTimeMillis() < deadline) {
            if (indicator.isCanceled) return
            Thread.sleep(200)
        }
    }

    private fun mentions(title: String, texts: List<String>, needle: String): Boolean =
        title.contains(needle) || texts.any { it.contains(needle) }

    private fun recordSurfaces(
        root: Component,
        windowTitle: String,
        surfaces: MutableList<String>,
        onBars: (brand: Int, bad: Int) -> Unit,
    ) {
        var brand = 0
        var bad = 0
        collectSurfaces(root, windowTitle) { component, description ->
            if (surfaces.size < MAX_SURFACES && description !in surfaces) {
                surfaces += description
            }
            if (component is JProgressBar) {
                if (component.ui is BrandProgressBarUI) brand += 1 else bad += 1
            }
        }
        onBars(brand, bad)
    }

    private fun findTextComponent(root: Component, needle: String): Component? {
        val text = when (root) {
            is JLabel -> root.text
            is JProgressBar -> if (root.isStringPainted) root.string else null
            else -> null
        }
        if (text?.contains(needle) == true) return root
        if (root is Container) {
            for (child in root.components) {
                findTextComponent(child, needle)?.let { return it }
            }
        }
        return null
    }

    private fun ancestor(component: Component, levels: Int): Component {
        var current = component
        repeat(levels) {
            current = current.parent ?: return current
        }
        return current
    }

    private fun parentChain(component: Component?): String {
        if (component == null) return "none"
        val names = mutableListOf<String>()
        var current: Component? = component
        repeat(10) {
            val node = current ?: return@repeat
            names += node.javaClass.name
            current = node.parent
        }
        return names.joinToString(">")
    }

    private fun collectSurfaces(
        component: Component,
        windowTitle: String,
        onSurface: (Component, String) -> Unit,
    ) {
        if (!component.isShowing) return
        when (component) {
            is JProgressBar -> onSurface(
                component,
                "$windowTitle|JProgressBar|${component.ui?.javaClass?.name}",
            )
            else -> {
                val type = component.javaClass.name
                if (type.contains("Progress")) {
                    onSurface(component, "$windowTitle|$type|not-jprogressbar")
                }
            }
        }
        if (component is Container) {
            for (child in component.components) {
                collectSurfaces(child, windowTitle, onSurface)
            }
        }
    }

    private fun collectTexts(component: Component, into: MutableList<String>) {
        when (component) {
            is JLabel -> component.text?.let { into += it }
            is JProgressBar -> if (component.isStringPainted) component.string?.let { into += it }
        }
        if (component is Container) {
            for (child in component.components) {
                collectTexts(child, into)
            }
        }
    }

    private fun windowTitle(window: Window): String = when (window) {
        is Frame -> window.title ?: window.javaClass.name
        is Dialog -> window.title ?: window.javaClass.name
        else -> window.javaClass.name
    }

    private fun writeScreen(outputPngPath: String): String {
        val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice
            .defaultConfiguration
            .bounds
        val capture = Robot().createScreenCapture(bounds)
        val outPath = Path.of(outputPngPath)
        outPath.parent?.let { Files.createDirectories(it) }
        ImageIO.write(capture, "PNG", outPath.toFile())
        return "${capture.width}x${capture.height}"
    }
}
