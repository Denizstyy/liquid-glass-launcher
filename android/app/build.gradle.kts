import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Published APKs are all signed with one key, or Android refuses them as updates. The key stays
// outside the repository: -PsigningProperties=/path/to/signing.properties names a file with
// storeFile (next to that file), storePassword, keyAlias and keyPassword.
val releaseSigning: File? = providers.gradleProperty("signingProperties").orNull?.let { path ->
    File(path).also { if (!it.isFile) throw GradleException("signingProperties: $path does not exist") }
}

android {
    namespace = "com.liquidglass.launcher"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.liquidglass.launcher"
        minSdk = 26
        targetSdk = 37
        versionCode = 44
        versionName = "1.41.0"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                val signing = Properties().apply { releaseSigning.inputStream().use { load(it) } }
                storeFile = releaseSigning.resolveSibling(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Without the release key the APK gets this machine's debug key: it installs, but it
            // cannot update the published app.
            signingConfig = signingConfigs.getByName(if (releaseSigning != null) "release" else "debug")
        }
    }

    // Tini's model server is built from the llama.cpp submodule (see buildLlamaServer below).
    ndkVersion = "29.0.14206865"
    sourceSets["main"].jniLibs.directories += layout.buildDirectory.dir("llama/jniLibs").get().asFile.path

    // Tini itself is the same on Android and Linux; both apps compile it from here.
    sourceSets["main"].kotlin.directories += rootProject.file("../shared/src/main/kotlin").path
    sourceSets["test"].kotlin.directories += rootProject.file("../shared/src/test/kotlin").path

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            it.forkEvery = 1
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // The model server runs as a program: its files must exist on disk, not only inside the APK.
        jniLibs.useLegacyPackaging = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.addAll(
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlinx.coroutines.FlowPreview",
        )
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// --- Tini: llama.cpp's server for arm64 phones -------------------------------------------------
// Built with the NDK's CMake into build/llama; ninja only rebuilds what changed. The executable is
// renamed lib*.so so that Android installs it next to the libraries, where it may be run.
val llamaSource = rootProject.file("llama.cpp")
val llamaBuildDir = layout.buildDirectory.dir("llama/arm64-v8a")
val llamaJniDir = layout.buildDirectory.dir("llama/jniLibs/arm64-v8a")

val sdkDir = androidComponents.sdkComponents.sdkDirectory
val ndkDir = androidComponents.sdkComponents.ndkDirectory

val buildLlamaServer by tasks.registering {
    description = "Builds llama-server and its libraries for arm64-v8a"
    doLast {
        val sdk = sdkDir.get().asFile
        val ndk = ndkDir.get().asFile
        val cmakeBin = sdk.resolve("cmake").listFiles()?.filter { it.resolve("bin/cmake").isFile }?.maxByOrNull { it.name }?.resolve("bin")
            ?: throw GradleException("CMake is missing from the Android SDK: sdkmanager \"cmake;3.31.6\"")
        if (!llamaSource.resolve("CMakeLists.txt").isFile) {
            throw GradleException("llama.cpp is missing: git submodule update --init android/llama.cpp")
        }
        val out = llamaBuildDir.get().asFile
        fun run(vararg args: String) {
            val p = ProcessBuilder(*args).inheritIO().start()
            if (p.waitFor() != 0) throw GradleException("Failed: ${args.joinToString(" ")}")
        }
        if (!out.resolve("build.ninja").isFile) {
            run(
                cmakeBin.resolve("cmake").path, "-S", llamaSource.path, "-B", out.path, "-G", "Ninja",
                "-DCMAKE_MAKE_PROGRAM=" + cmakeBin.resolve("ninja").path,
                "-DCMAKE_TOOLCHAIN_FILE=" + ndk.resolve("build/cmake/android.toolchain.cmake").path,
                "-DANDROID_ABI=arm64-v8a", "-DANDROID_PLATFORM=android-26", "-DCMAKE_BUILD_TYPE=Release",
                "-DBUILD_SHARED_LIBS=ON", "-DGGML_NATIVE=OFF", "-DGGML_BACKEND_DL=ON", "-DGGML_CPU_ALL_VARIANTS=ON",
                "-DGGML_OPENMP=OFF", "-DGGML_LLAMAFILE=OFF", "-DGGML_CCACHE=OFF", "-DLLAMA_OPENSSL=OFF",
                "-DLLAMA_BUILD_TESTS=OFF", "-DLLAMA_BUILD_EXAMPLES=OFF", "-DLLAMA_BUILD_TOOLS=ON", "-DLLAMA_BUILD_SERVER=ON",
                "-DLLAMA_BUILD_UI=OFF", "-DLLAMA_USE_PREBUILT_UI=OFF", "-DLLAMA_BUILD_APP=OFF", "-DLLAMA_SUBPROCESS=OFF",
            )
        }
        run(cmakeBin.resolve("ninja").path, "-C", out.path, "llama-server")
        val jni = llamaJniDir.get().asFile
        jni.deleteRecursively()
        jni.mkdirs()
        val bin = out.resolve("bin")
        bin.listFiles { f -> f.name.endsWith(".so") }!!.forEach { it.copyTo(jni.resolve(it.name)) }
        bin.resolve("llama-server").copyTo(jni.resolve("libllama-server.so"))
    }
}
tasks.named("preBuild") { dependsOn(buildLlamaServer) }
