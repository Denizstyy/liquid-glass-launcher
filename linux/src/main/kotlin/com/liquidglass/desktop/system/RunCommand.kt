package com.liquidglass.desktop.system

import java.io.File

/** What Alt+F2 does with a line: a program, a shell command, a file, a folder or a web address. */
class RunCommand(
    private val shell: Shell = Shell.System,
    private val inTerminal: (List<String>) -> List<String>? = { null },
    private val openFile: (File) -> Boolean = FileOpener::open,
    private val openUrl: (String) -> Boolean = { FileOpener.openUrl(it) },
    private val home: String = System.getProperty("user.home"),
) {
    /** Null when it was started, otherwise what went wrong. */
    fun run(line: String, terminal: Boolean = false): String? {
        val text = line.trim()
        if (text.isEmpty()) return "Bir komut yaz"
        if (!terminal) {
            if (URL.matches(text)) return if (openUrl(text)) null else "Adres açılamadı"
            val file = File(expandHome(text))
            if (file.isAbsolute && file.exists() && (file.isDirectory || !file.canExecute())) return if (openFile(file)) null else "Açılamadı: $text"
        }
        // A plain "program arguments" can be checked first; anything cleverer is up to the shell.
        val program = text.substringBefore(' ')
        if (PLAIN.matches(program) && !isKnown(program)) return "Komut bulunamadı: $program"
        val command = if (terminal) {
            inTerminal(listOf("sh", "-c", "$PATH_LINE$text\nexec \"\${SHELL:-sh}\"")) ?: return "Uçbirim uygulaması bulunamadı"
        } else {
            listOf("sh", "-c", PATH_LINE + text)
        }
        val detached = if (shell.has("setsid")) listOf("setsid", "-f") + command else command
        return if (shell.detach(detached)) null else "Komut çalıştırılamadı"
    }

    private fun isKnown(program: String): Boolean = when {
        '/' in program -> File(expandHome(program)).let { it.isFile && it.canExecute() }
        else -> program in BUILT_IN || shell.has(program) || USER_DIRS.any { File("$home/$it/$program").canExecute() }
    }

    private fun expandHome(path: String) = if (path == "~" || path.startsWith("~/")) home + path.drop(1) else path

    companion object {
        /** Graphical sessions often start without the user's own program folders. */
        private val USER_DIRS = listOf(".local/bin", "bin")
        private const val PATH_LINE = "PATH=\"\$PATH:\$HOME/.local/bin:\$HOME/bin\"; export PATH\ncd \"\$HOME\"\n"
        private val PLAIN = Regex("[~\\w./+-]+")
        private val URL = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
        private val BUILT_IN = setOf("cd", "echo", "exec", "export", "test", "true", "false", "kill", "umask", "ulimit", "eval", "if", "for", "while", ".")

        const val MAX_HISTORY = 100

        /** [line] as the newest entry, once. */
        fun remember(history: List<String>, line: String): List<String> = (history - line + line).takeLast(MAX_HISTORY)
    }
}
