package com.liquidglass.code

import androidx.compose.runtime.Immutable
import com.liquidglass.tini.Words

/** The shelves of code mode, in the order they are shown. */
enum class CodeGroup(val title: String) {
    SECURITY("Güvenlik"),
    NETWORK("Ağ"),
    TERMINAL("Terminal ve sistem"),
    CODE("Kod"),
}

/** What the classifier needs to know about an app on either platform. */
@Immutable
data class CodeApp(
    /** Package name on Android, desktop file id on Linux. */
    val id: String,
    val name: String,
    /** freedesktop categories; Android has none that help here. */
    val categories: List<String> = emptyList(),
    val isGame: Boolean = false,
)

/** A well-known tool to offer when it is not installed. [aliases] are other ids it may be installed under. */
@Immutable
data class CodeSuggestion(
    val id: String,
    val name: String,
    val about: String,
    val group: CodeGroup,
    val url: String,
    /** Where [url] leads, shown on the row. */
    val source: String,
    val aliases: List<String> = emptyList(),
)

@Immutable
data class CodeSection<T>(val group: CodeGroup, val apps: List<T>)

/** Everything code mode shows: the installed tools by shelf, and tools worth adding. */
@Immutable
data class CodeToolbox<T>(
    val sections: List<CodeSection<T>> = emptyList(),
    val suggestions: List<CodeSuggestion> = emptyList(),
) {
    val count: Int get() = sections.sumOf { it.apps.size }

    /** The line under the title. */
    val summary: String
        get() = if (count == 0) "Kurulu araç bulunamadı, aşağıdakilerle başlayabilirsin" else "$count kurulu araç"
}

/**
 * Decides which installed apps belong to code mode. Exact ids win, then the freedesktop
 * categories, then whole words of the name; a word is never matched inside another one, so
 * "QR Code" or "Cartoon Network" stay out.
 */
object CodeTools {

    fun <T> build(apps: List<T>, suggestions: List<CodeSuggestion>, describe: (T) -> CodeApp): CodeToolbox<T> {
        val described = apps.map { it to describe(it) }
        val byGroup = described
            .mapNotNull { (app, info) -> groupOf(info)?.let { Triple(it, info.name, app) } }
            .groupBy({ it.first }, { it.second to it.third })
        val installed = described.mapTo(HashSet()) { normalizeId(it.second.id) }
        return CodeToolbox(
            sections = CodeGroup.entries.mapNotNull { group ->
                byGroup[group]?.let { found -> CodeSection(group, found.sortedBy { Words.fold(it.first) }.map { it.second }) }
            },
            suggestions = suggestions.filter { s -> (s.aliases + s.id).none { normalizeId(it) in installed } },
        )
    }

    fun groupOf(app: CodeApp): CodeGroup? {
        val id = normalizeId(app.id)
        KNOWN[id]?.let { return it }
        PREFIXES.firstOrNull { id.startsWith(it.first) }?.let { return it.second }
        val categories = app.categories.mapTo(HashSet()) { it.lowercase() }
        if (app.isGame || "game" in categories) return null
        return byCategory(categories) ?: byName(app.name)
    }

    internal fun normalizeId(id: String): String = id.lowercase().removeSuffix(".desktop")

    private fun byCategory(categories: Set<String>): CodeGroup? = when {
        "security" in categories -> CodeGroup.SECURITY
        "terminalemulator" in categories || "remoteaccess" in categories -> CodeGroup.TERMINAL
        "network" in categories && "monitor" in categories -> CodeGroup.NETWORK
        "monitor" in categories && "system" in categories -> CodeGroup.TERMINAL
        "filetransfer" in categories && "p2p" !in categories -> CodeGroup.NETWORK
        // LibreOffice Base calls itself a database too.
        "office" !in categories && categories.any { it in DEVELOPMENT } -> CodeGroup.CODE
        else -> null
    }

    private fun byName(name: String): CodeGroup? {
        val words = Words.fold(name).split(' ').filterTo(LinkedHashSet()) { it.isNotEmpty() }
        if (words.isEmpty()) return null
        fun any(set: Set<String>) = words.any { it in set }
        return when {
            any(SECURITY_WORDS) -> CodeGroup.SECURITY
            any(NETWORK_WORDS) || ("wifi" in words && any(ANALYZER_WORDS)) -> CodeGroup.NETWORK
            any(TERMINAL_WORDS) -> CodeGroup.TERMINAL
            any(CODE_WORDS) || (any(PLAIN_CODE_WORDS) && any(EDITOR_WORDS)) -> CodeGroup.CODE
            else -> null
        }
    }

    private val DEVELOPMENT = setOf(
        "development", "ide", "debugger", "revisioncontrol", "guidesigner", "building", "webdevelopment", "database", "profiling",
    )

    private val SECURITY_WORDS = setOf(
        "authenticator", "2fa", "otp", "totp", "antivirus", "firewall", "keepass", "keepassxc", "keepassdx", "bitwarden", "1password",
        "pgp", "gpg", "pentest", "nethunter", "metasploit", "malware", "siber", "cyber", "cybersecurity", "virustotal", "yubikey", "yubico",
    )
    private val NETWORK_WORDS = setOf(
        "vpn", "wireguard", "openvpn", "wireshark", "nmap", "zenmap", "tcpdump", "pcap", "ftp", "sftp", "dns", "ping", "traceroute", "speedtest", "proxy",
    )
    private val ANALYZER_WORDS = setOf("analyzer", "analyser", "analiz", "analizi", "analizor", "analizoru", "scanner", "tarayici", "tarayicisi")
    private val TERMINAL_WORDS = setOf("terminal", "ssh", "termux", "konsole", "linux", "adb", "putty", "telnet", "xterm", "tmux", "docker", "podman")
    private val CODE_WORDS = setOf(
        "github", "gitlab", "git", "ide", "python", "javascript", "typescript", "kotlin", "html", "css", "sql", "regex", "arduino",
        "programming", "programlama", "programmer", "coding", "kodlama", "compiler", "derleyici", "debugger", "leetcode", "hackerrank",
    )
    private val PLAIN_CODE_WORDS = setOf("code", "kod")
    private val EDITOR_WORDS = setOf("editor", "editoru", "duzenleyici", "duzenleyicisi", "studio", "vs", "visual", "runner")

    /** Kali's own menu entries ("kali-burpsuite.desktop") carry numbered categories instead of the standard ones. */
    private val PREFIXES = listOf(
        "kali-" to CodeGroup.SECURITY,
        "com.termux." to CodeGroup.TERMINAL,
        "jetbrains-" to CodeGroup.CODE,
        "com.jetbrains." to CodeGroup.CODE,
    )

    private val KNOWN: Map<String, CodeGroup> = buildMap {
        fun put(group: CodeGroup, vararg ids: String) = ids.forEach { put(it, group) }
        // Android
        put(
            CodeGroup.SECURITY,
            "com.beemdevelopment.aegis", "com.google.android.apps.authenticator2", "com.azure.authenticator", "com.authy.authy",
            "com.kunzisoft.keepass.free", "com.kunzisoft.keepass.pro", "com.kunzisoft.keepass.libre", "com.x8bit.bitwarden",
            "com.bitwarden.authenticator", "com.agilebits.onepassword", "com.onepassword.android", "com.lastpass.lpandroidapp",
            "proton.android.pass", "org.sufficientlysecure.keychain", "com.yubico.yubioath", "org.fedorahosted.freeotp",
            "org.torproject.torbrowser", "org.torproject.android", "eu.faircode.netguard", "com.celzero.bravedns",
            "us.spotco.malwarescanner", "app.attestation.auditor",
        )
        put(
            CodeGroup.NETWORK,
            "com.emanuelef.remote_capture", "com.vrem.wifianalyzer", "com.overlook.android.fing", "com.wireguard.android",
            "net.openvpn.openvpn", "de.blinkt.openvpn", "com.tailscale.ipn", "com.zerotier.one", "com.cloudflare.onedotonedotonedotone",
            "ch.protonvpn.android", "org.zwanoo.android.speedtest", "net.he.networktools",
        )
        put(
            CodeGroup.TERMINAL,
            "com.termux", "org.connectbot", "com.server.auditor.ssh.client", "com.sonelli.juicessh", "com.android.virtualization.terminal",
            "com.google.android.virtualization.terminal", "com.realvnc.viewer.android", "moe.shizuku.privileged.api",
        )
        put(
            CodeGroup.CODE,
            "com.foxdebug.acode", "com.foxdebug.acodefree", "com.github.android", "ru.iiec.pydroid3", "com.itsaky.androidide",
            "com.aide.ui", "com.sololearn", "com.getmimo", "com.manichord.mgit",
        )
        // Linux
        put(
            CodeGroup.SECURITY,
            "org.keepassxc.keepassxc", "com.bitwarden.desktop", "bitwarden", "1password", "org.gnome.seahorse.application",
            "org.kde.kleopatra", "org.kde.kwalletmanager", "org.kde.kwalletmanager5", "veracrypt", "gufw", "torbrowser", "org.zaproxy.zap",
            "burpsuite", "autopsy", "metasploit-framework", "ghidra", "org.ghidra_sre.ghidra",
        )
        put(CodeGroup.NETWORK, "org.wireshark.wireshark", "wireshark", "zenmap", "etherape", "filezilla", "org.filezillaproject.filezilla")
        put(
            CodeGroup.TERMINAL,
            "virt-manager", "virtualbox", "docker-desktop", "io.podman_desktop.podmandesktop", "org.gnome.boxes", "org.remmina.remmina",
            "htop", "btop", "org.gnome.systemmonitor", "gnome-system-monitor", "org.kde.plasma-systemmonitor",
        )
        put(
            CodeGroup.CODE,
            "code", "code-oss", "codium", "com.vscodium.codium", "com.visualstudio.code", "dev.zed.zed", "org.kde.kate", "org.kde.kwrite",
            "vim", "gvim", "nvim", "emacs", "sublime_text", "org.gnome.builder", "github-desktop", "io.dbeaver.dbeavercommunity",
        )
    }
}
