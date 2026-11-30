package dev.willc.brandbar

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundSearchableConfigurable
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel

/**
 * Runtime brand switch. The settings page and [BrandBarSettings] write through
 * [apply] and [restore]. Install and theme loading read [enabled] and [brandDirectory].
 */
internal object BrandBarPreferences {
    @Volatile
    var enabled: Boolean = true
        internal set

    @Volatile
    var brandDirectory: String = ""
        internal set

    /** Production repaints open bars. Tests replace this to count the call. */
    internal var refreshWindows: () -> Unit = { BrandProgressBarInstaller.refreshOpenWindows() }

    fun restore(enabled: Boolean, brandDirectory: String) {
        this.enabled = enabled
        this.brandDirectory = brandDirectory.trim()
    }

    fun apply(enabled: Boolean, brandDirectory: String) {
        restore(enabled, brandDirectory)
        if (!this.enabled) {
            BrandProgressBarInstaller.uninstall()
            return
        }
        BrandThemeHolder.reload()
        BrandProgressBarInstaller.install()
        refreshWindows()
    }

    internal fun resetForTests() {
        enabled = true
        brandDirectory = ""
        refreshWindows = { BrandProgressBarInstaller.refreshOpenWindows() }
    }
}

@State(name = "BrandBarSettings", storages = [Storage("brandbar.xml")])
class BrandBarSettings : PersistentStateComponent<BrandBarSettings.State> {
    class State {
        var enabled: Boolean = true
        var brandDirectory: String = ""
    }

    private val stored = State()

    override fun getState(): State = stored

    override fun loadState(state: State) {
        stored.enabled = state.enabled
        stored.brandDirectory = state.brandDirectory
        BrandBarPreferences.restore(state.enabled, state.brandDirectory)
        if (!state.enabled) {
            BrandProgressBarInstaller.install()
            return
        }
        if (BrandThemeHolder.reloadIfCached()) {
            BrandProgressBarInstaller.install()
        }
    }

    var enabled: Boolean
        get() = stored.enabled
        set(value) {
            stored.enabled = value
        }

    var brandDirectory: String
        get() = stored.brandDirectory
        set(value) {
            stored.brandDirectory = value
        }

    companion object {
        fun getInstance(): BrandBarSettings =
            ApplicationManager.getApplication().getService(BrandBarSettings::class.java)
    }
}

class BrandBarConfigurable : BoundSearchableConfigurable(
    "Brand Bar",
    "dev.willc.brandbar.settings",
    "dev.willc.brandbar.settings",
) {
    override fun createPanel(): DialogPanel {
        val settings = BrandBarSettings.getInstance()
        lateinit var enabledBox: Cell<JBCheckBox>
        lateinit var directoryField: Cell<TextFieldWithBrowseButton>
        return panel {
            row {
                enabledBox = checkBox("Enabled")
                    .comment("Off restores the platform progress bar.")
                    .bindSelected(settings::enabled)
            }
            row("Brand directory:") {
                directoryField = textFieldWithBrowseButton(
                    FileChooserDescriptorFactory.createSingleFolderDescriptor()
                        .withTitle("Select Brand Directory"),
                )
                    .bindText(settings::brandDirectory)
                    .comment(
                        "Empty uses the theme shipped in the plugin. A folder is loaded from disk and is not copied into the plugin.",
                    )
            }
            onApply {
                val enabledNow = enabledBox.component.isSelected
                val directoryNow = directoryField.component.text
                settings.enabled = enabledNow
                settings.brandDirectory = directoryNow
                BrandBarPreferences.apply(enabledNow, directoryNow)
            }
        }
    }
}
