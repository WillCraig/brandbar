package dev.willc.brandbar

import com.intellij.ide.plugins.DynamicPluginListener
import com.intellij.ide.plugins.IdeaPluginDescriptor
import com.intellij.ide.ui.LafManager
import com.intellij.ide.ui.LafManagerListener
import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.application.ApplicationActivationListener
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.wm.IdeFrame
import java.awt.Component
import java.awt.Container
import java.awt.EventQueue
import java.awt.Window
import java.nio.file.Path
import java.util.Collections
import javax.swing.JProgressBar
import javax.swing.UIDefaults
import javax.swing.UIManager
import javax.swing.plaf.basic.BasicProgressBarUI

object BrandThemeHolder {
    const val NOTIFICATION_GROUP = "Brand Bar"

    @Volatile
    private var cached: BrandTheme? = null

    @Volatile
    private var lastFailureMessage: String? = null

    private val notifiedMessages = Collections.synchronizedSet(mutableSetOf<String>())

    /** Production loads the classpath theme. Tests substitute a throwing loader. */
    internal var loadBundledTheme: () -> BrandTheme = { BrandThemeLoader.loadBundled() }

    /** Production reads a folder through [BrandThemeLoader.loadFromDirectory]. Tests substitute a loader. */
    internal var loadDirectoryTheme: (Path) -> BrandTheme = { BrandThemeLoader.loadFromDirectory(it) }

    /** Production shows one IDE notification. Tests record the message. */
    internal var failureNotifier: (String) -> Unit = { message -> notifyIde(message) }

    val theme: BrandTheme
        get() = synchronized(this) {
            ensureLoaded()
            cached ?: throw BrandThemeException(lastFailureMessage ?: "Brand theme failed to load")
        }

    /**
     * Loads the active theme when nothing is cached.
     * An empty brand directory uses the classpath theme. A directory that fails
     * notifies once and falls back to that classpath theme.
     */
    fun ensureLoaded(): Boolean = synchronized(this) {
        if (cached != null) {
            return true
        }
        loadActiveTheme()
    }

    fun reload(): Boolean = synchronized(this) {
        val previous = cached
        cached = null
        if (loadActiveTheme()) {
            return true
        }
        cached = previous
        false
    }

    /**
     * Re-reads the active folder when a theme is already cached.
     * Settings loaded after the first paint use this so a saved directory replaces the bundled theme.
     */
    internal fun reloadIfCached(): Boolean = synchronized(this) {
        if (cached == null) {
            return false
        }
        reload()
    }

    private fun loadActiveTheme(): Boolean {
        val directory = BrandBarPreferences.brandDirectory.trim()
        if (directory.isNotEmpty()) {
            try {
                cached = loadDirectoryTheme(Path.of(directory))
                lastFailureMessage = null
                return true
            } catch (failure: Exception) {
                reportFailure(wrapBrandThemeLoadFailure(directory, failure))
            }
        }
        return try {
            cached = loadBundledTheme()
            lastFailureMessage = null
            true
        } catch (failure: BrandThemeException) {
            reportFailure(failure)
            false
        } catch (failure: Exception) {
            reportFailure(
                BrandThemeException(
                    "Failed to load bundled brand theme: " +
                        "${failure.javaClass.simpleName}: ${failure.message ?: failure.javaClass.simpleName}",
                    failure,
                ),
            )
            false
        }
    }

    private fun reportFailure(failure: BrandThemeException) {
        val message = failure.message ?: "Brand theme failed to load"
        lastFailureMessage = message
        if (notifiedMessages.add(message)) {
            failureNotifier(message)
        }
    }

    internal fun resetForTests() = synchronized(this) {
        cached = null
        lastFailureMessage = null
        notifiedMessages.clear()
        loadBundledTheme = { BrandThemeLoader.loadBundled() }
        loadDirectoryTheme = { BrandThemeLoader.loadFromDirectory(it) }
        failureNotifier = { message -> notifyIde(message) }
        BrandBarPreferences.resetForTests()
    }

    private fun notifyIde(message: String) {
        val application = try {
            ApplicationManager.getApplication()
        } catch (_: Throwable) {
            null
        } ?: return
        if (application.isDisposed) {
            return
        }
        val show = Runnable {
            try {
                Notifications.Bus.notify(
                    Notification(NOTIFICATION_GROUP, message, NotificationType.WARNING),
                )
            } catch (_: Throwable) {
                // The notification bus is only present in a running IDE.
            }
        }
        if (application.isDispatchThread) {
            show.run()
        } else {
            application.invokeLater(show)
        }
    }
}

object BrandProgressBarInstaller {
    const val PLUGIN_ID = "dev.willc.brandbar"
    const val PROGRESS_BAR_UI_KEY = "ProgressBarUI"
    private val UI_CLASS_NAME = BrandProgressBarUI::class.java.name

    @Volatile
    private var fallbackUiValue: Any? = null

    fun install(defaults: UIDefaults = UIManager.getDefaults()) {
        if (!BrandBarPreferences.enabled) {
            if (defaults[PROGRESS_BAR_UI_KEY] == UI_CLASS_NAME) {
                uninstall(defaults)
            }
            return
        }
        if (!BrandThemeHolder.ensureLoaded()) {
            if (defaults[PROGRESS_BAR_UI_KEY] == UI_CLASS_NAME) {
                uninstall(defaults)
            }
            return
        }
        val current = defaults[PROGRESS_BAR_UI_KEY]
        if (current != null && current != UI_CLASS_NAME) {
            fallbackUiValue = current
        }
        defaults[PROGRESS_BAR_UI_KEY] = UI_CLASS_NAME
        defaults[UI_CLASS_NAME] = BrandProgressBarUI::class.java
        if (defaults === UIManager.getDefaults() && EventQueue.isDispatchThread()) {
            refreshOpenWindows()
        }
    }

    fun uninstall(defaults: UIDefaults = UIManager.getDefaults()) {
        val restore = fallbackUiValue ?: BasicProgressBarUI::class.java.name
        defaults[PROGRESS_BAR_UI_KEY] = restore
        defaults.remove(UI_CLASS_NAME)
        if (defaults === UIManager.getDefaults() && EventQueue.isDispatchThread()) {
            refreshOpenWindows()
        }
    }

    fun refreshOpenWindows() {
        for (window in Window.getWindows()) {
            refreshHierarchy(window)
        }
    }

    private fun refreshHierarchy(component: Component) {
        if (component is JProgressBar) {
            component.updateUI()
        }
        if (component is Container) {
            for (child in component.components) {
                refreshHierarchy(child)
            }
        }
    }
}

class BrandLafListener : LafManagerListener {
    override fun lookAndFeelChanged(source: LafManager) {
        val theme = source.currentUIThemeLookAndFeel
        applyScheme(theme?.isDark ?: BrandColorScheme.detectDark())
    }

    internal fun applyScheme(dark: Boolean) {
        BrandColorScheme.capture(dark)
        BrandProgressBarInstaller.install()
    }
}

class BrandActivationListener : ApplicationActivationListener {
    override fun applicationActivated(ideFrame: IdeFrame) {
        BrandProgressBarInstaller.install()
    }
}

class BrandStartupActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        val app = ApplicationManager.getApplication()
        if (app != null) {
            app.invokeLater {
                BrandProgressBarInstaller.install()
            }
        } else {
            BrandProgressBarInstaller.install()
        }
    }
}

class BrandDynamicPluginListener : DynamicPluginListener {
    override fun pluginLoaded(pluginDescriptor: IdeaPluginDescriptor) {
        if (pluginDescriptor.pluginId.idString == BrandProgressBarInstaller.PLUGIN_ID) {
            BrandProgressBarInstaller.install()
        }
    }

    override fun beforePluginUnload(pluginDescriptor: IdeaPluginDescriptor, isUpdate: Boolean) {
        if (pluginDescriptor.pluginId.idString == BrandProgressBarInstaller.PLUGIN_ID) {
            BrandProgressBarInstaller.uninstall()
        }
    }
}
