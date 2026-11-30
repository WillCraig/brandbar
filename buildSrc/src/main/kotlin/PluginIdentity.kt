import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

data class PluginXmlIdentity(
    val id: String?,
    val name: String?,
    val vendor: String?,
    val vendorEmail: String?,
    val vendorUrl: String?,
)

fun readPluginXmlIdentity(text: String): PluginXmlIdentity {
    fun element(tag: String): String? =
        Regex("<$tag>([^<]*)</$tag>").find(text)?.groupValues?.get(1)?.let(::xmlDecode)

    val vendor = Regex("<vendor\\b([^>]*)>([^<]*)</vendor>").find(text)
    val attributes = vendor?.groupValues?.get(1).orEmpty()
    fun attribute(key: String): String? =
        Regex("""\b$key="([^"]*)"""").find(attributes)?.groupValues?.get(1)?.let(::xmlDecode)
    return PluginXmlIdentity(
        id = element("id"),
        name = element("name"),
        vendor = vendor?.groupValues?.get(2)?.let(::xmlDecode),
        vendorEmail = attribute("email"),
        vendorUrl = attribute("url"),
    )
}

fun xmlDecode(value: String): String = value
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&amp;", "&")

fun xmlEncode(value: String): String = value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

abstract class PluginIdentityTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val pluginXml: RegularFileProperty

    @get:Input
    abstract val pluginId: Property<String>

    @get:Input
    abstract val pluginName: Property<String>

    @get:Input
    abstract val vendorName: Property<String>

    @get:Input
    abstract val vendorEmail: Property<String>

    @get:Input
    abstract val vendorUrl: Property<String>
}

abstract class VerifyPluginIdentityTask : PluginIdentityTask() {
    @TaskAction
    fun verify() {
        val actual = readPluginXmlIdentity(pluginXml.get().asFile.readText())
        val problems = mutableListOf<String>()
        fun expect(label: String, found: String?, expected: String) {
            if (found != expected) {
                problems += "$label is '${found ?: "<missing>"}' in plugin.xml and '$expected' in gradle.properties"
            }
        }
        expect("id", actual.id, pluginId.get())
        expect("name", actual.name, pluginName.get())
        expect("vendor", actual.vendor, vendorName.get())
        expect("vendor email", actual.vendorEmail, vendorEmail.get())
        expect("vendor url", actual.vendorUrl, vendorUrl.get())
        if (problems.isNotEmpty()) {
            throw GradleException(problems.joinToString("\n"))
        }
    }
}

abstract class WritePluginIdentityTask : PluginIdentityTask() {
    @TaskAction
    fun write() {
        val file = pluginXml.get().asFile
        var text = file.readText()
        text = replaceElement(text, "id", pluginId.get())
        text = replaceElement(text, "name", pluginName.get())
        text = replaceVendor(text, vendorName.get(), vendorEmail.get(), vendorUrl.get())
        file.writeText(text)
    }

    private fun replaceElement(text: String, tag: String, value: String): String {
        val match = Regex("<$tag>[^<]*</$tag>").find(text)
            ?: throw GradleException("plugin.xml has no <$tag> element")
        return text.replaceRange(match.range, "<$tag>${xmlEncode(value)}</$tag>")
    }

    private fun replaceVendor(text: String, vendor: String, email: String, url: String): String {
        val match = Regex("<vendor\\b[^>]*>[^<]*</vendor>").find(text)
            ?: throw GradleException("plugin.xml has no <vendor> element")
        val element = """<vendor email="${xmlEncode(email)}" url="${xmlEncode(url)}">${xmlEncode(vendor)}</vendor>"""
        return text.replaceRange(match.range, element)
    }
}
