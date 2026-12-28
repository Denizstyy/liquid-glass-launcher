package com.liquidglass.launcher.customize

import com.liquidglass.launcher.model.PlainGlass
import com.liquidglass.launcher.model.PageTransition
import com.liquidglass.launcher.model.IconShape
import com.liquidglass.launcher.model.IconLook
import com.liquidglass.launcher.model.DockStyle
import com.liquidglass.launcher.model.AccentColor
import com.liquidglass.launcher.model.BackdropSource
import com.liquidglass.launcher.model.GlassThemeMode
import com.liquidglass.launcher.model.GridPreset
import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.MotionLevel
import com.liquidglass.launcher.model.normalizeHexColor
import com.liquidglass.tini.AiCustomizer
import com.liquidglass.tini.AiInput
import com.liquidglass.tini.AiToolOutcome
import java.util.Locale
import kotlin.math.abs

/**
 * Lets Tini restyle the phone: the launcher's home screen look and the system wallpaper. [read] and
 * [update] are the launcher's settings state; [update] must be safe from a background thread.
 * [setWallpaper] paints a vertical gradient from the first colour to the second (0xRRGGBB) as the
 * home and lock wallpaper; it returns false when Android refused.
 */
class PhoneCustomizer(
    private val read: () -> LauncherSettings,
    private val update: ((LauncherSettings) -> LauncherSettings) -> Unit,
    private val setWallpaper: (top: Int, bottom: Int) -> Boolean,
) : AiCustomizer {

    override val options: Map<String, Map<String, Any>> get() = OPTIONS

    override fun current(): String = describe(read())

    override fun apply(changes: Map<String, Any?>): AiToolOutcome {
        val before = read()
        val result = applyChanges(before, changes)
        val changed = result.changed.toMutableList()
        val rejected = result.rejected.toMutableList()
        var settings = result.settings
        result.wallpaper?.let { (top, bottom) ->
            val ok = try {
                setWallpaper(top, bottom)
            } catch (e: RuntimeException) {
                false
            }
            if (ok) {
                changed += "duvar kâğıdı"
                // The glass should refract the new wallpaper, not the built-in aurora.
                if (settings.backdropSource != BackdropSource.SYSTEM_WALLPAPER) {
                    settings = settings.copy(backdropSource = BackdropSource.SYSTEM_WALLPAPER)
                    if ("arka plan" !in changed) changed += "arka plan"
                }
            } else {
                rejected += "duvar kâğıdı (Android izin vermedi)"
            }
        }
        if (changed.isEmpty()) {
            val why = if (rejected.isEmpty()) "Değerler zaten böyleydi, bir şey değişmedi." else "Geçersiz değerler: ${rejected.joinToString()}."
            return AiToolOutcome(ok = rejected.isEmpty(), text = why + " Şu anki ayarlar: " + describe(read()))
        }
        // Only the look: painting the wallpaper may have changed another setting meanwhile (code mode ends).
        val look = settings
        update { it.withHomeLookOf(look).copy(gridPreset = look.gridPreset) }
        val text = buildString {
            append("Kaydedildi: ").append(changed.joinToString())
            if (rejected.isNotEmpty()) append(". Uygulanmayan: ").append(rejected.joinToString())
        }
        return AiToolOutcome(ok = true, text = text, summary = "Telefon: " + changed.joinToString()) {
            update { it.withHomeLookOf(before).copy(gridPreset = before.gridPreset) }
            // Android does not let apps read the wallpaper that was there.
            if ("duvar kâğıdı" in changed) "Yalnız eski duvar kâğıdını geri getiremiyorum, Android onu okumama izin vermiyor; galeriden yeniden seçebilirsin." else null
        }
    }

    /** [changed] and [rejected] are Turkish labels; [wallpaper] is the gradient to paint, if asked. */
    data class Result(
        val settings: LauncherSettings,
        val changed: List<String>,
        val rejected: List<String>,
        val wallpaper: Pair<Int, Int>? = null,
    )

    /** Icon sizes the model can name; the values sit inside the settings' allowed range. */
    enum class IconSize(val scale: Float) { SMALL(0.85f), MEDIUM(1f), LARGE(1.12f) }

    companion object {
        private val THEMES = mapOf("auto" to GlassThemeMode.AUTO_WALLPAPER, "dark" to GlassThemeMode.DARK_GLASS, "light" to GlassThemeMode.LIGHT_GLASS)
        private val BACKGROUNDS = mapOf("wallpaper" to BackdropSource.SYSTEM_WALLPAPER, "aurora" to BackdropSource.LIQUID_AURORA)
        private val GRIDS = mapOf("4x5" to GridPreset.GRID_4X5, "4x6" to GridPreset.GRID_4X6, "5x6" to GridPreset.GRID_5X6, "5x7" to GridPreset.GRID_5X7, "6x7" to GridPreset.GRID_6X7)

        private val SHAPES = mapOf("soft" to IconShape.SQUIRCLE, "round" to IconShape.CIRCLE, "square" to IconShape.SQUARE, "drop" to IconShape.TEARDROP)
        private val LOOKS = mapOf("color" to IconLook.COLOR, "dark" to IconLook.DARK, "clear" to IconLook.CLEAR, "tinted" to IconLook.TINTED)
        private val DOCKS = mapOf("floating" to DockStyle.FLOATING, "wide" to DockStyle.WIDE, "clear" to DockStyle.CLEAR)
        private val PAGES = mapOf("slide" to PageTransition.SLIDE, "cube" to PageTransition.CUBE, "depth" to PageTransition.DEPTH, "fade" to PageTransition.FADE)
        private val PLAIN = mapOf("always" to PlainGlass.ALWAYS, "battery_saver" to PlainGlass.IN_BATTERY_SAVER, "never" to PlainGlass.NEVER)

        private val OPTIONS: Map<String, Map<String, Any>> = linkedMapOf(
            "reset" to mapOf("type" to "boolean", "description" to "true: önce ana ekranın tüm görünüm ayarlarını varsayılana döndür"),
            "theme" to AiInput.enumSchema("Cam teması: auto (duvar kâğıdına göre), dark (koyu cam), light (açık cam)", THEMES.keys.toList()),
            "background" to AiInput.enumSchema("Camın arkasında ne görünsün: wallpaper (telefonun duvar kâğıdı) ya da aurora (hareketli renkli arka plan)", BACKGROUNDS.keys.toList()),
            "blur" to mapOf("type" to "number", "description" to "Camın bulanıklığı, 0 ile 1 arası (varsayılan 0.6)"),
            "glass_opacity" to mapOf("type" to "number", "description" to "Camın renk yoğunluğu, 0 (şeffaf) ile 1 arası (varsayılan 0.4)"),
            "refraction" to mapOf("type" to "number", "description" to "Cam kenarındaki kırılma, 0 ile 1 arası (varsayılan 0.55)"),
            "shine" to mapOf("type" to "number", "description" to "Cam kenarındaki parlama, 0 ile 1 arası (varsayılan 0.7)"),
            "icon_size" to AiInput.enumSchema("Uygulama simgelerinin boyutu", IconSize.entries.map { it.name.lowercase(Locale.ROOT) }),
            "icon_shape" to AiInput.enumSchema("Simgelerin şekli: soft (yumuşak köşeli), round (yuvarlak), square (kare), drop (damla)", SHAPES.keys.toList()),
            "icon_look" to AiInput.enumSchema("Simgelerin boyası: color (kendi renkleri), dark (koyu), clear (saydam), tinted (tek tonlu)", LOOKS.keys.toList()),
            "accent" to mapOf("type" to "string", "description" to "Vurgu rengi (düğmeler ve açık anahtarlar), #RRGGBB; duvar kâğıdından almak için \"wallpaper\""),
            "dock" to AiInput.enumSchema("Alttaki dock'un zemini: floating (yüzen), wide (tam genişlik), clear (zeminsiz)", DOCKS.keys.toList()),
            "page_transition" to AiInput.enumSchema("Sayfa geçişi: slide (kaydır), cube (küp), depth (derinlik), fade (solma)", PAGES.keys.toList()),
            "plain_glass" to AiInput.enumSchema("Bulanıklıksız sade cam, daha az pil harcar", PLAIN.keys.toList()),
            "show_labels" to mapOf("type" to "boolean", "description" to "Simgelerin altında uygulama adları"),
            "grid" to AiInput.enumSchema("Ana ekran ızgarası: sütun x satır", GRIDS.keys.toList()),
            "motion" to AiInput.enumSchema("Animasyon miktarı: reduced (az), standard (normal), rich (bol)", MotionLevel.entries.map { it.name.lowercase(Locale.ROOT) }),
            "badges" to mapOf("type" to "boolean", "description" to "Simgelerde kırmızı bildirim sayıları"),
            "grain" to mapOf("type" to "boolean", "description" to "Camda ince kumlu doku"),
            "wallpaper_color" to mapOf("type" to "string", "description" to "Duvar kâğıdının üstteki (ilk söylenen) rengi, #RRGGBB"),
            "wallpaper_color2" to mapOf(
                "type" to "string",
                "description" to "Duvar kâğıdının alttaki (ikinci söylenen) rengi, #RRGGBB. Kullanıcı iki renk ya da geçiş isterse mutlaka gönder; tek renk isterse gönderme",
            ),
        )

        private fun on(v: Boolean) = if (v) "true" else "false"
        private fun num(v: Float) = String.format(Locale.ROOT, "%.2f", v)
        private fun <K, V> keyOf(map: Map<K, V>, value: V): K? = map.entries.firstOrNull { it.value == value }?.key

        fun iconSizeOf(scale: Float): IconSize = IconSize.entries.minBy { abs(it.scale - scale) }

        /** The current values in the tool's option names, so the model can map them directly. */
        fun describe(s: LauncherSettings): String = listOf(
            "theme=${keyOf(THEMES, s.themeMode)}",
            "background=${keyOf(BACKGROUNDS, s.backdropSource)}",
            "blur=${num(s.blurIntensity)}",
            "glass_opacity=${num(s.glassAlpha)}",
            "refraction=${num(s.refractionStrength)}",
            "shine=${num(s.rimIntensity)}",
            "icon_size=${iconSizeOf(s.iconScale).name.lowercase(Locale.ROOT)}",
            "icon_shape=${keyOf(SHAPES, s.iconShape)}",
            "icon_look=${keyOf(LOOKS, s.iconLook)}",
            "accent=${s.accentColor.hex ?: "wallpaper"}",
            "dock=${keyOf(DOCKS, s.dockStyle)}",
            "page_transition=${keyOf(PAGES, s.pageTransition)}",
            "plain_glass=${keyOf(PLAIN, s.plainGlass)}",
            "show_labels=${on(s.showLabels)}",
            "grid=${keyOf(GRIDS, s.gridPreset)}",
            "motion=${s.motionLevel.name.lowercase(Locale.ROOT)}",
            "badges=${on(s.notificationBadges)}",
            "grain=${on(s.enableNoise)}",
        ).joinToString(", ")

        /** Pure: what [changes] would make of [start]. Unknown keys are ignored. */
        fun applyChanges(start: LauncherSettings, changes: Map<String, Any?>): Result {
            var s = if (AiInput.bool(changes, "reset") == true) start.withDefaultHomeLook() else start
            val rejected = ArrayList<String>()

            fun <T> pick(key: String, label: String, map: Map<String, T>, set: (T) -> Unit) {
                if (!changes.containsKey(key)) return
                AiInput.string(changes, key)?.lowercase(Locale.ROOT)?.replace("×", "x")?.replace(" ", "")?.let { map[it] }?.let(set)
                    ?: rejected.add(label)
            }
            fun level(key: String, label: String, set: (Float) -> Unit) {
                if (!changes.containsKey(key)) return
                AiInput.number(changes, key)?.let { set(it.toFloat().coerceIn(0f, 1f)) } ?: rejected.add(label)
            }
            fun flag(key: String, label: String, set: (Boolean) -> Unit) {
                if (!changes.containsKey(key)) return
                AiInput.bool(changes, key)?.let(set) ?: rejected.add(label)
            }

            pick("theme", "tema", THEMES) { s = s.copy(themeMode = it) }
            pick("background", "arka plan", BACKGROUNDS) { s = s.copy(backdropSource = it) }
            level("blur", "bulanıklık") { s = s.copy(blurIntensity = it) }
            level("glass_opacity", "cam yoğunluğu") { s = s.copy(glassAlpha = it) }
            level("refraction", "kırılma") { s = s.copy(refractionStrength = it) }
            level("shine", "parlama") { s = s.copy(rimIntensity = it) }
            pick("icon_size", "simge boyutu", IconSize.entries.associateBy { it.name.lowercase(Locale.ROOT) }) { s = s.copy(iconScale = it.scale) }
            pick("icon_shape", "simge şekli", SHAPES) { s = s.copy(iconShape = it) }
            pick("icon_look", "simge görünümü", LOOKS) { s = s.copy(iconLook = it) }
            if (changes.containsKey("accent")) {
                val said = AiInput.string(changes, "accent")?.trim().orEmpty()
                val accent = if (said.equals("wallpaper", ignoreCase = true)) AccentColor.WALLPAPER else AccentColor.nearest(said)
                if (accent != null) s = s.copy(accentColor = accent) else rejected.add("vurgu rengi")
            }
            pick("dock", "dock", DOCKS) { s = s.copy(dockStyle = it) }
            pick("page_transition", "sayfa geçişi", PAGES) { s = s.copy(pageTransition = it) }
            pick("plain_glass", "sade cam", PLAIN) { s = s.copy(plainGlass = it) }
            flag("show_labels", "uygulama adları") { s = s.copy(showLabels = it) }
            pick("grid", "ızgara", GRIDS) { s = s.copy(gridPreset = it) }
            pick("motion", "animasyon", MotionLevel.entries.associateBy { it.name.lowercase(Locale.ROOT) }) { s = s.copy(motionLevel = it) }
            flag("badges", "bildirim sayıları") { s = s.copy(notificationBadges = it) }
            flag("grain", "doku") { s = s.copy(enableNoise = it) }

            var wallpaper: Pair<Int, Int>? = null
            if (changes.containsKey("wallpaper_color") || changes.containsKey("wallpaper_color2")) {
                val top = normalizeHexColor(AiInput.string(changes, "wallpaper_color"))
                val bottom = normalizeHexColor(AiInput.string(changes, "wallpaper_color2"))
                val first = top ?: bottom
                if (first == null) {
                    rejected.add("duvar kâğıdı rengi")
                } else {
                    wallpaper = rgb(first) to rgb(bottom ?: first)
                }
            }

            val end = s.sanitized()
            return Result(end, changedLabels(start, end), rejected, wallpaper)
        }

        private fun rgb(hex: String): Int = hex.removePrefix("#").toInt(16)

        private fun changedLabels(a: LauncherSettings, b: LauncherSettings): List<String> = buildList {
            if (a.themeMode != b.themeMode) add("tema")
            if (a.backdropSource != b.backdropSource) add("arka plan")
            if (a.blurIntensity != b.blurIntensity) add("bulanıklık")
            if (a.glassAlpha != b.glassAlpha) add("cam yoğunluğu")
            if (a.refractionStrength != b.refractionStrength) add("kırılma")
            if (a.rimIntensity != b.rimIntensity) add("parlama")
            if (a.iconScale != b.iconScale) add("simge boyutu")
            if (a.iconShape != b.iconShape) add("simge şekli")
            if (a.iconLook != b.iconLook) add("simge görünümü")
            if (a.showLabels != b.showLabels) add("uygulama adları")
            if (a.labelScale != b.labelScale || a.labelColor != b.labelColor) add("adların yazısı")
            if (a.accentColor != b.accentColor) add("vurgu rengi")
            if (a.dockStyle != b.dockStyle || a.dockIconScale != b.dockIconScale) add("dock")
            if (a.pageTransition != b.pageTransition) add("sayfa geçişi")
            if (a.plainGlass != b.plainGlass) add("sade cam")
            if (a.gridPreset != b.gridPreset) add("ızgara")
            if (a.motionLevel != b.motionLevel) add("animasyon")
            if (a.notificationBadges != b.notificationBadges) add("bildirim sayıları")
            if (a.enableNoise != b.enableNoise) add("doku")
        }
    }
}
