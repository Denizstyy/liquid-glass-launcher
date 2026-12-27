package com.liquidglass.desktop.system

import java.awt.HeadlessException
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** The clipboard of the desktop. The launcher keeps running, so what it copied stays available. */
object Clipboard {
    fun copy(text: String): Boolean = try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        true
    } catch (e: HeadlessException) {
        false
    } catch (e: IllegalStateException) {
        // Another program is holding it right now.
        false
    }
}
