plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 ships built-in Kotlin support; pinning KGP keeps the Compose compiler in lockstep.
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}
