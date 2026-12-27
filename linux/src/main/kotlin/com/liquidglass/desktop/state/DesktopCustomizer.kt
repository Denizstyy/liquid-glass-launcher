package com.liquidglass.desktop.state

import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.MotionLevel
import com.liquidglass.desktop.model.ThemeMode
import com.liquidglass.desktop.model.normalizeHexColor
import com.liquidglass.tini.AiCustomizer
import com.liquidglass.tini.AiInput
import com.liquidglass.tini.AiToolOutcome
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lets the assistant restyle the launcher's desktop: theme, glass, icons, grid, motion and a colour
 * or gradient wallpaper. [paintWallpaper] writes a gradient image (0xRRGGBB top and bottom) and
 * returns its path, or null when it could not be written.
 */
class DesktopCustomizer(
    private val read: () -> LauncherSettings,
    private val update: ((LauncherSettings) -> LauncherSettings) -> Unit,
    private val paintWallpaper: (top: Int, bottom: Int) -> String?,
) : AiCustomizer {

    override val options: Map<String, Map<String, Any>> get() = OPTIONS

    override fun current(): String = describe(read())

    override fun apply(changes: Map<String, Any?>): AiToolOutcome {
        val before = read()
        val result = applyChanges(before, changes)
        var settings = result.settings
        val changed = result.changed.toMutableList()
        val rejected = result.rejected.toMutableList()
        result.wallpaper?.let { (top, bottom) ->
            val path = try {
                paintWallpaper(top, bottom)
            } catch (e: RuntimeException) {
                null
            }
            if (path != null) {
                settings = settings.copy(wallpaperPath = path)
                if ("duvar kâğıdı" !in changed) changed += "duvar kâğıdı"
            } else {
                rejected += "duvar kâğıdı (dosya yazılamadı)"
            }
        }
        if (changed.isEmpty()) {
            val why = if (rejected.isEmpty()) "Değerler zaten böyleydi, bir şey değişmedi." else "Geçersiz değerler: ${rejected.joinToString()}."
            return AiToolOutcome(ok = rejected.isEmpty(), text = why + " Şu anki ayarlar: " + current())
        }
        // Only the look: anything else may have changed since [before] was read.
        update { it.withLookOf(settings).copy(wallpaperPath = settings.wallpaperPath) }
        val text = buildString {
            append("Kaydedildi ve hemen uygulandı: ").append(changed.joinToString())
            if (rejected.isNotEmpty()) append(". Uygulanmayan: ").append(rejected.joinToString())
        }
        return AiToolOutcome(ok = true, text = text, summary = "Masaüstü: " + changed.joinToString()) {
            update { it.withLookOf(before).copy(wallpaperPath = before.wallpaperPath) }
            null
        }
    }

    data class Result(
        val settings: LauncherSettings,
        val changed: List<String>,
        val rejected: List<String>,
        val wallpaper: Pair<Int, Int>? = null,
    )

    /** Named icon sizes; the pixel values sit inside the settings' allowed range. */
    enum class IconSize(val px: Int) { SMALL(56), MEDIUM(72), LARGE(96) }

    companion object {
        private val OPTIONS: Map<String, Map<String, Any>> = linkedMapOf(
            "reset" to mapOf("type" to "boolean", "description" to "true: önce masaüstünün tüm görünüm ayarlarını varsayılana döndür (uygulamalar yerinde kalır)"),
            "theme" to AiInput.enumSchema("Tema: dark (koyu) ya da light (açık)", listOf("dark", "light")),
            "glass" to mapOf("type" to "number", "description" to "Camın buzluluğu, 0 (berrak) ile 1 (buzlu) arası (varsayılan 0.55)"),
            "blur" to mapOf("type" to "integer", "description" to "Duvar kâğıdı bulanıklığı, 0 ile 120 arası (varsayılan 48)"),
            "icon_size" to AiInput.enumSchema("Uygulama simgelerinin boyutu", IconSize.entries.map { it.name.lowercase(Locale.ROOT) }),
            "columns" to mapOf("type" to "integer", "description" to "Sayfadaki sütun sayısı, 4 ile 10 arası"),
            "rows" to mapOf("type" to "integer", "description" to "Sayfadaki satır sayısı, 2 ile 7 arası"),
            "motion" to AiInput.enumSchema("Animasyon miktarı: reduced (az), standard (normal), rich (bol)", MotionLevel.entries.map { it.name.lowercase(Locale.ROOT) }),
            "show_widgets" to mapOf("type" to "boolean", "description" to "Saat ve takvim gibi araç kartları"),
            "show_suggestions" to mapOf("type" to "boolean", "description" to "Önerilen uygulamalar satırı"),
            "wallpaper_color" to mapOf("type" to "string", "description" to "Duvar kâğıdının üstteki (ilk söylenen) rengi, #RRGGBB"),
            "wallpaper_color2" to mapOf(
                "type" to "string",
                "description" to "Duvar kâğıdının alttaki (ikinci söylenen) rengi, #RRGGBB. İki renk ya da geçiş istenirse gönder; tek renk için gönderme",
            ),
        )

        private fun on(v: Boolean) = if (v) "true" else "false"

        fun iconSizeOf(px: Int): IconSize = IconSize.entries.minBy { abs(it.px - px) }

        fun describe(s: LauncherSettings): String = listOf(
            "theme=${s.theme.name.lowercase(Locale.ROOT)}",
            "glass=${String.format(Locale.ROOT, "%.2f", s.glassIntensity)}",
            "blur=${s.blurRadius}",
            "icon_size=${iconSizeOf(s.iconSize).name.lowercase(Locale.ROOT)}",
            "columns=${s.columns}",
            "rows=${s.rows}",
            "motion=${s.motion.name.lowercase(Locale.ROOT)}",
            "show_widgets=${on(s.showWidgets)}",
            "show_suggestions=${on(s.showSuggestions)}",
            "wallpaper=" + (s.wallpaperPath?.let { "özel görsel" } ?: "sistemin duvar kâğıdı"),
        ).joinToString(", ")

        /** Pure: what [changes] would make of [start]. Unknown keys are ignored. */
        fun applyChanges(start: LauncherSettings, changes: Map<String, Any?>): Result {
            var s = if (AiInput.bool(changes, "reset") == true) {
                // A wallpaper Tini painted goes too; an image the user picked stays.
                start.withLookOf(LauncherSettings()).copy(wallpaperPath = start.wallpaperPath?.takeUnless(WallpaperPainter::isPainted))
            } else {
                start
            }
            val rejected = ArrayList<String>()
            fun has(k: String) = changes.containsKey(k)
            fun <E : Enum<E>> pick(key: String, label: String, entries: List<E>, set: (E) -> Unit) {
                if (has(key)) AiInput.enum(changes, key, entries)?.let(set) ?: rejected.add(label)
            }
            fun int(key: String, label: String, set: (Int) -> Unit) {
                if (has(key)) AiInput.number(changes, key)?.let { set(it.roundToInt()) } ?: rejected.add(label)
            }
            fun flag(key: String, label: String, set: (Boolean) -> Unit) {
                if (has(key)) AiInput.bool(changes, key)?.let(set) ?: rejected.add(label)
            }

            pick("theme", "tema", ThemeMode.entries) { s = s.copy(theme = it) }
            if (has("glass")) AiInput.number(changes, "glass")?.let { s = s.copy(glassIntensity = it.toFloat()) } ?: rejected.add("cam")
            int("blur", "bulanıklık") { s = s.copy(blurRadius = it) }
            pick("icon_size", "simge boyutu", IconSize.entries) { s = s.copy(iconSize = it.px) }
            int("columns", "sütun") { s = s.copy(columns = it) }
            int("rows", "satır") { s = s.copy(rows = it) }
            pick("motion", "animasyon", MotionLevel.entries) { s = s.copy(motion = it) }
            flag("show_widgets", "araç kartları") { s = s.copy(showWidgets = it) }
            flag("show_suggestions", "öneriler") { s = s.copy(showSuggestions = it) }

            var wallpaper: Pair<Int, Int>? = null
            if (has("wallpaper_color") || has("wallpaper_color2")) {
                val top = normalizeHexColor(AiInput.string(changes, "wallpaper_color"))
                val bottom = normalizeHexColor(AiInput.string(changes, "wallpaper_color2"))
                val first = top ?: bottom
                if (first == null) rejected.add("duvar kâğıdı rengi") else wallpaper = rgb(first) to rgb(bottom ?: first)
            }

            val end = s.sanitized()
            return Result(end, changedLabels(start, end), rejected, wallpaper)
        }

        /** The desktop's look taken from [d]; apps, wallpaper and the rest are kept. */
        private fun LauncherSettings.withLookOf(d: LauncherSettings) = copy(
            theme = d.theme, glassIntensity = d.glassIntensity, blurRadius = d.blurRadius, iconSize = d.iconSize,
            columns = d.columns, rows = d.rows, motion = d.motion, showWidgets = d.showWidgets, showSuggestions = d.showSuggestions,
        )

        private fun rgb(hex: String): Int = hex.removePrefix("#").toInt(16)

        private fun changedLabels(a: LauncherSettings, b: LauncherSettings): List<String> = buildList {
            if (a.theme != b.theme) add("tema")
            if (a.glassIntensity != b.glassIntensity) add("cam")
            if (a.blurRadius != b.blurRadius) add("bulanıklık")
            if (a.iconSize != b.iconSize) add("simge boyutu")
            if (a.columns != b.columns) add("sütun")
            if (a.rows != b.rows) add("satır")
            if (a.motion != b.motion) add("animasyon")
            if (a.showWidgets != b.showWidgets) add("araç kartları")
            if (a.showSuggestions != b.showSuggestions) add("öneriler")
            if (a.wallpaperPath != b.wallpaperPath) add("duvar kâğıdı")
        }
    }
}
