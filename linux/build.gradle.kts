import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.compose") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
    id("org.jetbrains.compose") version "1.13.0"
}

val composeVersion = "1.13.0"
group = "com.liquidglass"
version = "1.10.0"

kotlin {
    jvmToolchain(21)
    // Tini itself is the same on Android and Linux; both apps compile it from here.
    sourceSets["main"].kotlin.srcDir("../shared/src/main/kotlin")
    sourceSets["test"].kotlin.srcDir("../shared/src/test/kotlin")
}

dependencies {
    implementation("org.jetbrains.compose.desktop:desktop-jvm-linux-x64:$composeVersion")
    implementation("org.jetbrains.compose.foundation:foundation:$composeVersion")
    implementation("org.jetbrains.compose.material3:material3:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("net.java.dev.jna:jna:5.19.1")
    implementation("net.java.dev.jna:jna-platform:5.19.1")

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.compose.ui:ui-test-junit4:$composeVersion")
}

tasks.test {
    useJUnit()
    systemProperty("java.awt.headless", "true")
    systemProperty("liquidglass.screenshotDir", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)
}

/** Tini's engine as packaging/build-llama-server.sh leaves it: -PtiniEngine=DIR or TINI_ENGINE. */
val tiniEngine = providers.gradleProperty("tiniEngine").orElse(providers.environmentVariable("TINI_ENGINE"))
/** The Java that goes into the packages, see packaging/fetch-jdk.sh: -PpackagingJdk=DIR or PACKAGING_JDK. */
val packagingJdk = providers.gradleProperty("packagingJdk").orElse(providers.environmentVariable("PACKAGING_JDK"))

val engineResources = tasks.register<Sync>("engineResources") {
    into(layout.buildDirectory.dir("appResources"))
    if (tiniEngine.isPresent) from(tiniEngine) { into("linux-x64/tini") }
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(engineResources) }

compose.desktop {
    application {
        mainClass = "com.liquidglass.desktop.MainKt"
        packagingJdk.orNull?.let { javaHome = it }
        jvmArgs += listOf("-Xmx512m", "-Dsun.java2d.uiScale.enabled=true", "-Dskiko.renderApi=OPENGL")
        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "liquid-glass-launcher"
            packageVersion = project.version.toString()
            description = "Liquid Glass görünümlü uygulama başlatıcı"
            vendor = "Liquid Glass Launcher"
            licenseFile.set(rootProject.file("../LICENSE"))
            modules("java.instrument", "jdk.unsupported", "java.management", "jdk.localedata", "jdk.charsets", "java.net.http")
            appResourcesRootDir.set(layout.buildDirectory.dir("appResources"))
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

// jpackage copies resources without their permissions; the engine is a program.
tasks.matching { it.name == "createDistributableImpl" }.configureEach {
    val app = layout.buildDirectory.dir("compose/binaries/main/app/liquid-glass-launcher")
    val scripts = layout.projectDirectory.dir("packaging")
    inputs.files(listOf("prepare-app.sh", "launch.sh", "make-class-archive.sh", "classes.lst").map(scripts::file))
    doLast {
        app.get().file("lib/app/resources/tini/llama-server").asFile.let { if (it.isFile) it.setExecutable(true, false) }
        // What makes the start quick is the same in the .deb and the .tar.gz.
        val prepare = ProcessBuilder("sh", scripts.file("prepare-app.sh").asFile.path, app.get().asFile.path).inheritIO().start()
        check(prepare.waitFor() == 0) { "packaging/prepare-app.sh failed" }
    }
}

/** The packages must start on every distribution the site lists, and carry the engine. */
val checkPortable = tasks.register<Exec>("checkPortable") {
    group = "verification"
    dependsOn("createDistributable")
    commandLine("sh", "packaging/check-portable.sh", layout.buildDirectory.dir("compose/binaries/main/app/liquid-glass-launcher").get().asFile.absolutePath)
}

/** Final .deb with portable dependencies and plain-file desktop integration. */
val finalDeb = tasks.register<Exec>("finalDeb") {
    group = "distribution"
    dependsOn("packageDeb", checkPortable)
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
    dependsOn("createDistributable", checkPortable)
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
