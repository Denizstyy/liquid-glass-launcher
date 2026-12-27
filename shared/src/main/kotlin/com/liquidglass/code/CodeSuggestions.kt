package com.liquidglass.code

/**
 * Free, well-known tools code mode offers when they are missing: for protecting your own
 * accounts, looking at your own network and learning to write software. Nothing is installed by
 * the launcher; a row opens the tool's page in the store.
 */
object CodeSuggestions {

    val android: List<CodeSuggestion> = listOf(
        play("com.beemdevelopment.aegis", "Aegis", "İki adımlı giriş kodlarını şifreli saklar", CodeGroup.SECURITY),
        play(
            "com.kunzisoft.keepass.free", "KeePassDX", "Parolaların için şifreli kasa", CodeGroup.SECURITY,
            aliases = listOf("com.kunzisoft.keepass.pro", "com.kunzisoft.keepass.libre"),
        ),
        play("com.emanuelef.remote_capture", "PCAPdroid", "Hangi uygulama nereye bağlanıyor, gösterir", CodeGroup.NETWORK),
        play("com.vrem.wifianalyzer", "WiFiAnalyzer", "Çevredeki Wi-Fi kanallarını ölçer", CodeGroup.NETWORK),
        CodeSuggestion(
            id = "com.termux",
            name = "Termux",
            about = "Telefonda Linux terminali",
            group = CodeGroup.TERMINAL,
            // Termux's own readme sends people here; its Play build is a separate, unfinished one.
            url = "https://f-droid.org/packages/com.termux/",
            source = "F-Droid",
        ),
        play("org.connectbot", "ConnectBot", "SSH ile sunucuna bağlanır", CodeGroup.TERMINAL),
        play(
            "com.foxdebug.acodefree", "Acode", "HTML, CSS ve JavaScript için kod düzenleyici", CodeGroup.CODE,
            aliases = listOf("com.foxdebug.acode"),
        ),
    )

    val linux: List<CodeSuggestion> = listOf(
        flathub("org.keepassxc.KeePassXC", "KeePassXC", "Parolaların için şifreli kasa", CodeGroup.SECURITY, "keepassxc"),
        flathub("org.zaproxy.ZAP", "ZAP", "Kendi web siteni açıklara karşı dener", CodeGroup.SECURITY, "zaproxy", "kali-zaproxy", "owasp-zap"),
        flathub("org.ghidra_sre.Ghidra", "Ghidra", "Derlenmiş programların içini inceler", CodeGroup.SECURITY, "ghidra", "kali-ghidra"),
        flathub("org.wireshark.Wireshark", "Wireshark", "Ağ trafiğini paket paket gösterir", CodeGroup.NETWORK, "wireshark"),
        flathub("org.remmina.Remmina", "Remmina", "Uzak bilgisayara SSH, RDP ve VNC ile bağlanır", CodeGroup.TERMINAL, "remmina"),
        flathub("com.vscodium.codium", "VSCodium", "VS Code'un özgür derlemesi", CodeGroup.CODE, "codium", "code", "code-oss", "com.visualstudio.code"),
        flathub("io.dbeaver.DBeaverCommunity", "DBeaver", "Veritabanlarına bakar, SQL çalıştırır", CodeGroup.CODE, "dbeaver", "dbeaver-ce"),
    )

    private fun play(id: String, name: String, about: String, group: CodeGroup, aliases: List<String> = emptyList()) =
        CodeSuggestion(id, name, about, group, "https://play.google.com/store/apps/details?id=$id", "Play Store", aliases)

    private fun flathub(id: String, name: String, about: String, group: CodeGroup, vararg aliases: String) =
        CodeSuggestion(id, name, about, group, "https://flathub.org/apps/$id", "Flathub", aliases.toList())
}
