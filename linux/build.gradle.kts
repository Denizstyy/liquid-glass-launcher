import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry

plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.compose") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
    id("org.jetbrains.compose") version "1.13.0"
}

val composeVersion = "1.13.0"
val anthropicVersion = "3.25.0"

val anthropicCore: Configuration by configurations.creating
val r8Tool: Configuration by configurations.creating
val shrunkSdk = layout.buildDirectory.file("sdk/anthropic-java-core-min.jar")

listOf("runtimeClasspath", "testRuntimeClasspath").forEach { name ->
    configurations.named(name) { exclude(group = "com.anthropic", module = "anthropic-java-core") }
}

group = "com.liquidglass"
version = "1.5.1"

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation("org.jetbrains.compose.desktop:desktop-jvm-linux-x64:$composeVersion")
    implementation("org.jetbrains.compose.foundation:foundation:$composeVersion")
    implementation("org.jetbrains.compose.material3:material3:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("net.java.dev.jna:jna:5.19.1")
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    implementation("com.anthropic:anthropic-java:$anthropicVersion")
    // At runtime the SDK core is replaced by a copy shrunk to what the assistant uses (see shrinkAnthropicSdk);
    // these are the core's own runtime dependencies, which the exclusion below would otherwise drop.
    runtimeOnly("com.fasterxml.jackson.core:jackson-databind:2.18.13")
    runtimeOnly("com.fasterxml.jackson.datatype:jackson-datatype-jdk8:2.18.13")
    runtimeOnly("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:2.18.13")
    runtimeOnly("com.fasterxml.jackson.module:jackson-module-kotlin:2.18.13")
    runtimeOnly("org.jetbrains.kotlin:kotlin-reflect:1.9.0")
    runtimeOnly("io.opentelemetry:opentelemetry-api:1.62.0")
    runtimeOnly(files(shrunkSdk).builtBy("shrinkAnthropicSdk"))
    anthropicCore("com.anthropic:anthropic-java-core:$anthropicVersion") { isTransitive = false }
    r8Tool("com.android.tools:r8:9.6.3")

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.compose.ui:ui-test-junit4:$composeVersion")
}

/**
 * The SDK core jar holds every API model (about 56 MB); the assistant needs a small part of it.
 * R8 keeps only what the classes in com.liquidglass.desktop.ai reach, plus what the SDK's own
 * rules keep for Jackson. Nothing is renamed or optimized, so reflection still sees the original
 * names. AiTest runs against this shrunk jar.
 */
val shrinkAnthropicSdk = tasks.register<JavaExec>("shrinkAnthropicSdk") {
    dependsOn("compileKotlin")
    val rules = layout.buildDirectory.file("sdk/rules.pro")
    val aiClasses = layout.buildDirectory.dir("classes/kotlin/main")
    inputs.files(anthropicCore)
    inputs.dir(aiClasses)
    outputs.file(shrunkSdk)
    classpath = r8Tool
    mainClass.set("com.android.tools.r8.R8")
    val javaHome = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) }.map { it.metadata.installationPath.asFile }
    val libraries = configurations.named("runtimeClasspath")
    val work = layout.buildDirectory.dir("sdk/work")
    doFirst {
        val core = anthropicCore.singleFile
        val jar = ZipFile(core)
        val entry: ZipEntry? = jar.getEntry("META-INF/proguard/anthropic-java-core.pro")
        val sdkRules: String = if (entry == null) "" else String(jar.getInputStream(entry).readAllBytes())
        jar.close()
        val dir = work.get().asFile.apply { deleteRecursively(); mkdirs() }
        // Only the assistant's own classes act as roots; the rest of the app is not needed here.
        val roots = dir.resolve("roots.jar")
        ZipOutputStream(roots.outputStream()).use { out ->
            val base = aiClasses.get().asFile
            base.resolve("com/liquidglass/desktop/ai").walkTopDown().filter { it.isFile && it.name.endsWith(".class") }.forEach { f ->
                out.putNextEntry(ZipEntry(f.relativeTo(base).invariantSeparatorsPath))
                out.write(f.readBytes())
                out.closeEntry()
            }
        }
        rules.get().asFile.writeText(
            buildString {
                appendLine("-keep class com.liquidglass.desktop.ai.** { *; }")
                // The OkHttp client module builds on core classes too; it stays a separate jar.
                appendLine("-keep class com.anthropic.client.okhttp.** { *; }")
                appendLine("-dontobfuscate")
                appendLine("-dontoptimize")
                appendLine("-dontwarn **")
                appendLine("-ignorewarnings")
                appendLine("-keepattributes *")
                appendLine(sdkRules)
            },
        )
        val all = libraries.get().files.filter { it.name.endsWith(".jar") && !it.name.startsWith("anthropic-java-core-min") }
        val (clientJars, libs) = all.partition { it.name.startsWith("anthropic-java-client-okhttp") }
        args(
            buildList {
                add("--classfile"); add("--release")
                add("--output"); add(dir.resolve("out.jar").absolutePath)
                add("--lib"); add(javaHome.get().absolutePath)
                libs.forEach { add("--lib"); add(it.absolutePath) }
                add("--pg-conf"); add(rules.get().asFile.absolutePath)
                add(core.absolutePath)
                add(roots.absolutePath)
                clientJars.forEach { add(it.absolutePath) }
            },
        )
    }
    doLast {
        // Drop the root classes again: the app jar and the client jar already have them.
        val src = ZipFile(work.get().asFile.resolve("out.jar"))
        ZipOutputStream(shrunkSdk.get().asFile.outputStream()).use { out ->
            src.entries().asSequence().filter { !it.name.startsWith("com/liquidglass/") && !it.name.startsWith("com/anthropic/client/okhttp/") && !it.name.startsWith("META-INF/versions/") && !it.isDirectory }.forEach { e ->
                out.putNextEntry(ZipEntry(e.name))
                out.write(src.getInputStream(e).readAllBytes())
                out.closeEntry()
            }
            // R8 does not carry the Kotlin module file over; kotlin-reflect reads it.
            val original = ZipFile(anthropicCore.singleFile)
            original.entries().asSequence().filter { it.name.endsWith(".kotlin_module") }.forEach { e ->
                out.putNextEntry(ZipEntry(e.name))
                out.write(original.getInputStream(e).readAllBytes())
                out.closeEntry()
            }
            original.close()
        }
        src.close()
    }
}

tasks.test {
    useJUnit()
    systemProperty("java.awt.headless", "true")
    systemProperty("liquidglass.screenshotDir", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
}

compose.desktop {
    application {
        mainClass = "com.liquidglass.desktop.MainKt"
        jvmArgs += listOf("-Xmx512m", "-Dsun.java2d.uiScale.enabled=true", "-Dskiko.renderApi=OPENGL")
        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "liquid-glass-launcher"
            packageVersion = project.version.toString()
            description = "Liquid Glass görünümlü uygulama başlatıcı"
            vendor = "Liquid Glass Launcher"
            licenseFile.set(rootProject.file("../LICENSE"))
            modules("java.instrument", "jdk.unsupported", "java.management", "jdk.localedata", "jdk.charsets")
            linux {
                iconFile.set(project.file("packaging/liquid-glass-launcher.png"))
                shortcut = true
                menuGroup = "Utility"
                appCategory = "Utility"
                debMaintainer = "liquid-glass-launcher@users.noreply.github.com"
                debPackageVersion = project.version.toString()
            }
        }
        buildTypes.release.proguard {
            isEnabled.set(false)
        }
    }
}

val distDir = layout.buildDirectory.dir("dist")

/** Final .deb with portable dependencies and plain-file desktop integration. */
val finalDeb = tasks.register<Exec>("finalDeb") {
    group = "distribution"
    dependsOn("packageDeb")
    val input = layout.buildDirectory.file("compose/binaries/main/deb/liquid-glass-launcher_${project.version}_amd64.deb")
    val output = distDir.map { it.file("liquid-glass-launcher_${project.version}_amd64.deb") }
    inputs.file(input)
    inputs.dir("packaging")
    outputs.file(output)
    doFirst { distDir.get().asFile.mkdirs() }
    commandLine("sh", "packaging/repack-deb.sh", input.get().asFile.absolutePath, output.get().asFile.absolutePath)
}

/** Distribution-independent archive: bundled runtime plus per-user install script. */
val portableTar = tasks.register<Tar>("portableTar") {
    group = "distribution"
    dependsOn("createDistributable")
    archiveFileName.set("liquid-glass-launcher-${project.version}-linux-x64.tar.gz")
    destinationDirectory.set(distDir)
    compression = Compression.GZIP
    into("liquid-glass-launcher-${project.version}") {
        from(layout.buildDirectory.dir("compose/binaries/main/app")) {
            // Keep launcher, JVM and helper binaries executable.
            eachFile { if (file.canExecute()) permissions { unix("rwxr-xr-x") } }
        }
        from("packaging") {
            include("install.sh", "uninstall.sh", "liquid-glass-session", "liquid-glass.xsession.desktop", "liquid-glass-wayland-session", "liquid-glass-wayland.session.desktop", "liquid-glass-launcher.desktop", "liquid-glass-launcher.png")
            filePermissions { unix("rwxr-xr-x") }
        }
        from(rootProject.file("../LICENSE"))
    }
}

tasks.register("dist") {
    group = "distribution"
    dependsOn(finalDeb, portableTar)
}
