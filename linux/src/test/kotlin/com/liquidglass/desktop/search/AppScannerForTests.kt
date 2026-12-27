package com.liquidglass.desktop.search

import com.liquidglass.desktop.desktop.AppLauncher
import com.liquidglass.desktop.desktop.AppScanner
import java.io.File

/** Applications made of .desktop files in a folder of the test. */
internal object AppScannerForTests {
    fun of(home: File, vararg apps: Pair<String, String>): Pair<AppScanner, AppLauncher> {
        val dir = File(home, "applications").apply { mkdirs() }
        for ((id, text) in apps) File(dir, "$id.desktop").writeText("[Desktop Entry]\nType=Application\n$text\n")
        val scanner = AppScanner(env = mapOf("XDG_DATA_HOME" to home.path, "XDG_DATA_DIRS" to home.path), home = home.path)
        return scanner to AppLauncher(scanner)
    }
}
