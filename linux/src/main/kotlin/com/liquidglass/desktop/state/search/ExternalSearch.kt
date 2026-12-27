package com.liquidglass.desktop.state.search

import com.liquidglass.desktop.dbus.DBusConnection
import com.liquidglass.desktop.dbus.DBusException
import com.liquidglass.desktop.dbus.Variant
import com.liquidglass.desktop.model.DesktopApp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException

/** An application that answers searches over D-Bus (org.gnome.Shell.SearchProvider2). */
data class ExternalProvider(val desktopId: String, val busName: String, val objectPath: String, val startsOn: Boolean)

/** Finds the providers installed for GNOME Shell and asks them, as GNOME Shell itself does. */
class ExternalSearch(private val open: suspend () -> DBusConnection? = { DBusConnection.open() }) {
    private val opening = Mutex()
    private var connection: DBusConnection? = null

    private suspend fun bus(): DBusConnection? = opening.withLock {
        connection ?: open()?.also { bus ->
            connection = bus
            bus.onClosed { connection = null }
        }
    }

    suspend fun isRunning(names: List<String>): Boolean = quietly {
        val bus = bus() ?: return@quietly false
        names.any { bus.call(DBusConnection.BUS, DBusConnection.BUS_PATH, DBusConnection.BUS, "NameHasOwner", "s", it).firstOrNull() == true }
    } ?: false

    suspend fun search(provider: ExternalProvider, query: String, limit: Int): List<SearchHit.External> = quietly {
        val bus = bus() ?: return@quietly null
        val ids = bus.call(provider.busName, provider.objectPath, INTERFACE, "GetInitialResultSet", "as", terms(query), timeoutMs = TIMEOUT_MS)
            .firstOrNull().strings().take(limit)
        if (ids.isEmpty()) return@quietly null
        val metas = bus.call(provider.busName, provider.objectPath, INTERFACE, "GetResultMetas", "as", ids, timeoutMs = TIMEOUT_MS).firstOrNull() as? List<*>
        metas.orEmpty().mapNotNull { meta ->
            val fields = meta as? Map<*, *> ?: return@mapNotNull null
            fun text(key: String) = ((fields[key] as? Variant)?.value as? String)?.trim()?.ifEmpty { null }
            SearchHit.External(provider, text("id") ?: return@mapNotNull null, text("name") ?: return@mapNotNull null, text("description"), icon(fields), text("clipboardText"))
        }
    }.orEmpty()

    suspend fun activate(hit: SearchHit.External, query: String) {
        quietly { bus()?.call(hit.provider.busName, hit.provider.objectPath, INTERFACE, "ActivateResult", "sasu", hit.id, terms(query), 0L) }
    }

    /** Goes on with the search inside the application; false when it could not be asked. */
    suspend fun launch(provider: ExternalProvider, query: String): Boolean =
        quietly { bus()?.call(provider.busName, provider.objectPath, INTERFACE, "LaunchSearch", "asu", terms(query), 0L) } != null

    /** One provider that is broken, slow or gone only loses its own results. */
    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: DBusException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun terms(query: String) = query.trim().split(Regex("\\s+"))
    private fun Any?.strings(): List<String> = (this as? List<*>).orEmpty().filterIsInstance<String>()

    /** A theme icon name or a file; pictures sent as raw pixels fall back to the application's icon. */
    private fun icon(fields: Map<*, *>): String? {
        (fields["gicon"] as? Variant)?.value.let { it as? String }?.let { text ->
            if (text.startsWith("file:///")) return fileOf(text)?.path
            return if (text.startsWith(". ")) text.split(' ').drop(2).firstOrNull() else text.ifEmpty { null }
        }
        val (type, value) = ((fields["icon"] as? Variant)?.value as? List<*>)?.takeIf { it.size == 2 } ?: return null
        val inner = (value as? Variant)?.value
        return when (type) {
            "themed" -> inner.strings().firstOrNull()
            "file" -> fileOf(inner as? String)?.path
            else -> null
        }
    }

    companion object {
        private const val INTERFACE = "org.gnome.Shell.SearchProvider2"
        /** The first question may have to start the application. */
        private const val TIMEOUT_MS = 4_000L

        /** The launcher does these itself. */
        private val OWN = setOf(
            "org.gnome.Nautilus.desktop", "org.gnome.Settings.desktop", "gnome-control-center.desktop", "org.gnome.Calculator.desktop", "org.gnome.Characters.desktop",
        )
        /** Password stores stay out of the search altogether. */
        private val PASSWORDS = Regex("seahorse|keepass|secret|password|passwd|bitwarden|keyring|kwallet", RegexOption.IGNORE_CASE)
        /** What is typed would leave the computer, so these start off. */
        private val ONLINE = Regex("software|snap-store|app-center|epiphany|\\.maps|weather|discover", RegexOption.IGNORE_CASE)

        fun parse(text: String): ExternalProvider? {
            val values = text.lineSequence().map { it.trim() }.filter { '=' in it && !it.startsWith("#") }
                .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            if (values["Version"] != "2") return null
            val id = values["DesktopId"]?.let { if (it.endsWith(".desktop")) it else "$it.desktop" } ?: return null
            val bus = values["BusName"]?.takeIf { it.length in 3..255 && '.' in it } ?: return null
            val path = values["ObjectPath"]?.takeIf { it.startsWith("/") } ?: return null
            if (id in OWN || PASSWORDS.containsMatchIn(id) || PASSWORDS.containsMatchIn(bus)) return null
            return ExternalProvider(id, bus, path, startsOn = values["DefaultDisabled"] != "true" && !ONLINE.containsMatchIn(id))
        }

        /** The providers whose application is among [apps]. */
        fun installed(apps: List<DesktopApp>, dataDirs: List<File> = dataDirs()): List<SearchProvider> {
            val byId = apps.associateBy { it.id }
            return dataDirs.flatMap { File(it, "gnome-shell/search-providers").listFiles { f -> f.name.endsWith(".ini") }.orEmpty().sorted().toList() }
                .distinctBy { it.name }
                .mapNotNull { file -> try { parse(file.readText()) } catch (e: IOException) { null } }
                .distinctBy { it.desktopId }
                .mapNotNull { provider ->
                    val app = byId[provider.desktopId] ?: return@mapNotNull null
                    val detail = if (provider.startsOn) "Bu uygulamanın kendi sonuçları" else "Bu uygulama aramak için internet kullanabilir"
                    SearchProvider(provider.desktopId, app.name, detail, provider.startsOn, private = true, app = app, external = provider)
                }
        }

        private fun dataDirs(env: Map<String, String> = System.getenv(), home: String = System.getProperty("user.home")): List<File> {
            val own = env["XDG_DATA_HOME"]?.takeIf { it.startsWith("/") } ?: "$home/.local/share"
            val system = env["XDG_DATA_DIRS"]?.split(':')?.filter { it.startsWith("/") }?.ifEmpty { null } ?: listOf("/usr/local/share", "/usr/share")
            return (listOf(own) + system + listOf("/var/lib/flatpak/exports/share", "/var/lib/snapd/desktop")).distinct().map(::File)
        }
    }
}
