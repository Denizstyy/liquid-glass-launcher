package com.liquidglass.desktop.ui

import com.liquidglass.backup.BackupFormat
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** Asks where to save a backup, or which one to open; null when the user gives up. Blocks while open. */
fun chooseBackupFile(window: Frame, save: Boolean): File? {
    val dialog = FileDialog(window, if (save) "Yedeği kaydet" else "Yedek dosyası seç", if (save) FileDialog.SAVE else FileDialog.LOAD)
    val home = System.getProperty("user.home")
    dialog.directory = listOf("Belgeler", "Documents").map { File(home, it) }.firstOrNull { it.isDirectory }?.path ?: home
    if (save) dialog.file = BackupFormat.fileName()
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}
