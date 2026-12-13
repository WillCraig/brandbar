import org.gradle.api.tasks.JavaExec
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.intellij.platform.gradle.models.ProductRelease
import org.jetbrains.intellij.platform.gradle.tasks.BuildPluginTask
import org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask.VerificationReportsFormats
import java.io.File
import java.math.BigInteger
import java.security.MessageDigest
import java.time.Duration
import java.util.zip.ZipFile

plugins {
    kotlin("jvm")
    id("org.jetbrains.intellij.platform")
}

kotlin {
    jvmToolchain(21)
}

val integrationTestSourceSet = sourceSets.create("integrationTest") {
    compileClasspath += sourceSets.main.get().output + configurations.named("intellijPlatformClasspath").get()
    runtimeClasspath += sourceSets.main.get().output + configurations.named("intellijPlatformClasspath").get()
}

configurations.named("integrationTestImplementation") {
    extendsFrom(configurations.named("testImplementation").get())
}
configurations.named("integrationTestRuntimeOnly") {
    extendsFrom(configurations.named("testRuntimeOnly").get())
}

// The IDE supplies kotlin-stdlib at runtime, so the plugin does not. This check
// runs outside the IDE and needs the stdlib on its own classpath.
val brandFolderCheckClasspath = configurations.register("brandFolderCheckClasspath") {
    extendsFrom(configurations.named("runtimeClasspath").get())
}

dependencies {
    implementation("com.github.weisj:jsvg:2.2.0")
    "brandFolderCheckClasspath"(kotlin("stdlib"))
    testImplementation("junit:junit:4.13.2")
    intellijPlatform {
        intellijIdeaCommunity("2024.3.7.1")
        testFramework(TestFrameworkType.Platform)
        testFramework(TestFrameworkType.Starter, configurationName = "integrationTestImplementation")
    }
    "integrationTestImplementation"("org.junit.jupiter:junit-jupiter:6.1.3")
    "integrationTestRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

val verifierChannel = providers.gradleProperty("brandbar.verifierChannel").orElse("stable")

// Versioning (hard rule, see AGENTS.md): PATCH comes from git —
// scripts/version.ts is the CI checker, and the same first-parent formula
// is computed here (via the BrandVersionSource value source) so the
// packaged plugin carries the git-derived version without a Bun
// dependency. MAJOR.MINOR and the baseline live in gradle.properties;
// PATCH is never hand-edited. The value source runs when the version is
// queried, so the configuration cache can never serve a version computed
// at a previous commit.
val computedPluginVersion: Provider<String> = providers.of(BrandVersionSource::class) {
    parameters {
        projectDir.set(rootProject.projectDir)
        baselineCommit.set(providers.gradleProperty("brandbar.version.baseline.commit"))
        startingPatch.set(providers.gradleProperty("brandbar.version.baseline.startingPatch"))
        version.set(providers.gradleProperty("version"))
    }
}

// The distribution zip name follows the same computed version.
tasks.named<BuildPluginTask>("buildPlugin") {
    archiveVersion.convention(computedPluginVersion)
}

intellijPlatform {
    pluginConfiguration {
        id.set(providers.gradleProperty("brandbar.plugin.id"))
        name.set(providers.gradleProperty("brandbar.plugin.name"))
        version = computedPluginVersion
        vendor {
            name.set(providers.gradleProperty("brandbar.plugin.vendor"))
            email.set(providers.gradleProperty("brandbar.plugin.vendorEmail"))
            url.set(providers.gradleProperty("brandbar.plugin.vendorUrl"))
        }
        ideaVersion {
            sinceBuild = "243"
            untilBuild = provider { null }
        }
    }
    pluginVerification {
        ides {
            when (verifierChannel.get()) {
                "eap" -> latest {
                    types.set(
                        listOf(
                            IntelliJPlatformType.IntellijIdeaCommunity,
                            IntelliJPlatformType.IntellijIdeaUltimate,
                        ),
                    )
                    channels.set(listOf(ProductRelease.Channel.EAP))
                    sinceBuild.set("243")
                }
                "current" -> current()
                else -> {
                    current()
                    latest {
                        types.set(
                            listOf(
                                IntelliJPlatformType.IntellijIdeaCommunity,
                                IntelliJPlatformType.IntellijIdeaUltimate,
                                IntelliJPlatformType.PyCharm,
                                IntelliJPlatformType.WebStorm,
                            ),
                        )
                        channels.set(listOf(ProductRelease.Channel.RELEASE))
                        sinceBuild.set("243")
                    }
                }
            }
        }
        verificationReportsFormats.set(
            listOf(
                VerificationReportsFormats.PLAIN,
                VerificationReportsFormats.HTML,
                VerificationReportsFormats.MARKDOWN,
            ),
        )
    }
}

tasks.named<Test>("test") {
    useJUnit()
    systemProperty("java.awt.headless", "true")
    systemProperty(
        "brandbar.screenshots.dir",
        layout.buildDirectory.dir("reports/screenshots").get().asFile.absolutePath,
    )
    systemProperty("brandbar.examples.dir", rootProject.projectDir.resolve("examples/themes").absolutePath)
    systemProperty("brandbar.gallery.dir", rootProject.projectDir.resolve("docs/gallery").absolutePath)
    // GalleryDriftTest and ExampleThemesTest read these trees; declare them as
    // inputs so a changed PNG or theme re-runs the tests instead of UP-TO-DATE.
    // fileTree (not inputs.dir) so a fork without docs/gallery still runs.
    inputs.files(fileTree(rootProject.projectDir.resolve("docs/gallery")))
    inputs.files(fileTree(rootProject.projectDir.resolve("examples/themes")))
    outputs.dir(layout.buildDirectory.dir("reports/screenshots"))
}

val renderScreenshots = tasks.register<JavaExec>("renderScreenshots") {
    group = "verification"
    description = "Renders headless Java2D PNG screenshots of Brand Bar across determinate and indeterminate states."
    classpath = files(
        sourceSets.test.get().runtimeClasspath,
        configurations.named("intellijPlatformClasspath"),
    )
    mainClass.set("dev.willc.brandbar.ScreenshotsCli")
    jvmArgs("-Djava.awt.headless=true")
    providers.gradleProperty("brandbar.theme").orNull?.let { systemProperty("brandbar.theme", it) }
    val outputDir = layout.buildDirectory.dir("reports/screenshots")
    outputs.dir(outputDir)
    argumentProviders.add(
        CommandLineArgumentProvider {
            listOf(outputDir.get().asFile.absolutePath)
        },
    )
}

val renderExampleScreenshots = tasks.register<JavaExec>("renderExampleScreenshots") {
    group = "verification"
    description = "Renders every examples/themes/* theme (0/25/50/75/100% + indeterminate) and a gallery overview sheet."
    classpath = files(
        sourceSets.test.get().runtimeClasspath,
        configurations.named("intellijPlatformClasspath"),
    )
    mainClass.set("dev.willc.brandbar.ScreenshotsCli")
    jvmArgs("-Djava.awt.headless=true")
    systemProperty("brandbar.themesRoot", rootProject.projectDir.resolve("examples/themes").absolutePath)
    val outputDir = layout.buildDirectory.dir("reports/example-screenshots")
    outputs.dir(outputDir)
    argumentProviders.add(
        CommandLineArgumentProvider {
            listOf(outputDir.get().asFile.absolutePath)
        },
    )
}

val verifyDistributionExcludesExamples = tasks.register("verifyDistributionExcludesExamples") {
    group = "verification"
    description = "Fails if any examples/ asset (by path, slug, or content hash) ends up in the plugin distribution zip."
    dependsOn(tasks.named<BuildPluginTask>("buildPlugin"))
    inputs.dir(rootProject.projectDir.resolve("examples"))
    val archiveProvider = tasks.named<BuildPluginTask>("buildPlugin").flatMap { it.archiveFile }
    val examplesDir = rootProject.projectDir.resolve("examples")
    doLast {
        val zipPath = archiveProvider.get().asFile
        val exampleFiles = examplesDir.walkTopDown()
            .filter { it.isFile }.toList()
        fun sha256(bytes: ByteArray): String =
            "%064x".format(BigInteger(1, MessageDigest.getInstance("SHA-256").digest(bytes)))
        val exampleHashes = exampleFiles.map { f -> sha256(f.readBytes()) }.toSet()
        val slugs = examplesDir.resolve("themes").listFiles()
            ?.filter { it.isDirectory }?.map { it.name } ?: emptyList()
        val offenders = mutableListOf<String>()
        fun scanZip(file: File, prefix: String) {
            ZipFile(file).use { zip ->
                zip.entries().asSequence().forEach { entry ->
                    val name = "$prefix${entry.name}"
                    if (name.contains("examples/") || slugs.any { name.contains(it) }) offenders += name
                    if (entry.name.endsWith(".jar") || entry.name.endsWith(".zip")) {
                        val tmp = File.createTempFile("brandbar-nested", ".zip")
                        try {
                            zip.getInputStream(entry).use { input -> tmp.outputStream().use { input.copyTo(it) } }
                            scanZip(tmp, "$name!/")
                        } finally {
                            tmp.delete()
                        }
                    } else if (!entry.isDirectory && entry.size in 1..2_000_000) {
                        val hash = sha256(zip.getInputStream(entry).readAllBytes())
                        if (hash in exampleHashes) offenders += "$name (content matches an examples/ file)"
                    }
                }
            }
        }
        scanZip(zipPath, "")
        check(offenders.isEmpty()) { "Example assets leaked into ${zipPath.name}: $offenders" }
        logger.lifecycle("Verified ${zipPath.name} contains no examples/ assets ({} slugs checked).", slugs.size)
    }
}

val verifyBrandFolders = tasks.register<JavaExec>("verifyBrandFolders") {
    group = "verification"
    description =
        "Loads a brand folder with BrandThemeLoader and prints the loader message, plus a WARN " +
            "for each WCAG contrast pair below its minimum (trail vs track 3:1, text vs its " +
            "background 4.5:1). The committed bundled and example folders run --strict-contrast, " +
            "so their warnings fail the build; a folder chosen with -Pbrandbar.brandDir stays " +
            "warning-only. theme.json is the strict JSON BrandJson accepts: comments and " +
            "trailing commas fail the parse."
    dependsOn(tasks.named("classes"))
    classpath = sourceSets.main.get().output + brandFolderCheckClasspath.get()
    mainClass.set("dev.willc.brandbar.VerifyBrandFolderCli")
    val chosenDir = providers.gradleProperty("brandbar.brandDir")
    val projectDir = rootProject.projectDir
    inputs.dir(projectDir.resolve("src/main/resources/brand"))
    inputs.dir(projectDir.resolve("examples/themes"))
    argumentProviders.add(
        CommandLineArgumentProvider {
            val chosen = chosenDir.orNull
            if (!chosen.isNullOrBlank()) {
                listOf(projectDir.resolve(chosen).absolutePath)
            } else {
                val bundled = projectDir.resolve("src/main/resources/brand").absolutePath
                val themes = projectDir.resolve("examples/themes")
                    .listFiles()
                    ?.filter { it.isDirectory }
                    ?.sortedBy { it.name }
                    ?.map { it.absolutePath }
                    ?: emptyList()
                // Repo-controlled folders: contrast warnings are fatal here (and so in
                // `check`, which depends on this task). A -Pbrandbar.brandDir folder
                // above takes the warning-only path instead.
                listOf("--strict-contrast", bundled) + themes
            }
        },
    )
}

tasks.named("check") {
    dependsOn(verifyDistributionExcludesExamples, verifyBrandFolders)
}

intellijPlatformTesting {
    testIdeUi.register("integrationTest") {
        task {
            testClassesDirs = integrationTestSourceSet.output.classesDirs
            classpath = files(
                integrationTestSourceSet.runtimeClasspath,
                configurations.named("intellijPlatformClasspath"),
            )
            useJUnitPlatform()
            jvmArgs("-Xmx2g")
            systemProperty(
                "brandbar.ide.screenshots.dir",
                layout.buildDirectory.dir("reports/ide-screenshots").get().asFile.absolutePath,
            )
            timeout.set(Duration.ofMinutes(25))
            archiveFile.convention(tasks.named<BuildPluginTask>("buildPlugin").flatMap { it.archiveFile })
        }
    }
}

tasks.matching { it.name == "integrationTest" }.configureEach {
    group = "verification"
    description = "Boots a real IDE under Xvfb with Brand Bar installed, asserts ProgressBarUI registration, and captures an in-IDE screenshot."
}

tasks.register("runPluginVerifier") {
    group = "verification"
    description = "Compatibility alias for verifyPlugin."
    dependsOn("verifyPlugin")
}

val verifyPluginIdentity = tasks.register<VerifyPluginIdentityTask>("verifyPluginIdentity") {
    group = "verification"
    description = "Fails when plugin.xml id, name, or vendor disagrees with brandbar.plugin.* in gradle.properties."
    pluginXml.set(layout.projectDirectory.file("src/main/resources/META-INF/plugin.xml"))
    pluginId.set(providers.gradleProperty("brandbar.plugin.id"))
    pluginName.set(providers.gradleProperty("brandbar.plugin.name"))
    vendorName.set(providers.gradleProperty("brandbar.plugin.vendor"))
    vendorEmail.set(providers.gradleProperty("brandbar.plugin.vendorEmail"))
    vendorUrl.set(providers.gradleProperty("brandbar.plugin.vendorUrl"))
}

tasks.register<WritePluginIdentityTask>("writePluginIdentity") {
    group = "build"
    description = "Writes plugin.xml id, name, and vendor from brandbar.plugin.* in gradle.properties."
    pluginXml.set(layout.projectDirectory.file("src/main/resources/META-INF/plugin.xml"))
    pluginId.set(providers.gradleProperty("brandbar.plugin.id"))
    pluginName.set(providers.gradleProperty("brandbar.plugin.name"))
    vendorName.set(providers.gradleProperty("brandbar.plugin.vendor"))
    vendorEmail.set(providers.gradleProperty("brandbar.plugin.vendorEmail"))
    vendorUrl.set(providers.gradleProperty("brandbar.plugin.vendorUrl"))
}

tasks.named("check") {
    dependsOn(verifyPluginIdentity)
}
