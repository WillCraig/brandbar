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

    /** Production shows one IDE notification. Tests record the message. */
    internal var failureNotifier: (String) -> Unit = { message -> notifyIde(message) }

    val theme: BrandTheme
        get() = synchronized(this) {
            ensureLoaded()
            cached ?: throw BrandThemeException(lastFailureMessage ?: "Brand theme failed to load")
        }

    /**
     * Loads the bundled theme when nothing is cached.
     * A failure notifies once and leaves any previously cached theme in place.
     */
    fun ensureLoaded(): Boolean = synchronized(this) {
        if (cached != null) {
            return true
        }
        return try {
            cached = loadBundledTheme()
            lastFailureMessage = null
            true
        } catch (failure: BrandThemeException) {
            reportFailure(failure)
            false
        }
    }

    fun reload(): Boolean = synchronized(this) {
        try {
            cached = loadBundledTheme()
            lastFailureMessage = null
            true
        } catch (failure: BrandThemeException) {
            reportFailure(failure)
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
        failureNotifier = { message -> notifyIde(message) }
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
