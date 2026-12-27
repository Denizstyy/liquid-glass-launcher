package com.liquidglass.desktop.state

import com.liquidglass.desktop.model.LauncherSettings
import com.liquidglass.desktop.model.normalizeHexColor
import com.liquidglass.tini.AiCustomizer
import com.liquidglass.tini.AiInput
import com.liquidglass.tini.AiToolOutcome

/**
 * Lets the assistant restyle the screen locker the desktop session starts. [locker] names the
 * installed locker; only swaylock and i3lock take these options.
 */
class LockerCustomizer(
    private val read: () -> LauncherSettings,
    private val update: ((LauncherSettings) -> LauncherSettings) -> Unit,
    private val locker: () -> String?,
) : AiCustomizer {

    override val options: Map<String, Map<String, Any>> get() = OPTIONS

    override fun current(): String = describe(read(), locker())

    override fun apply(changes: Map<String, Any?>): AiToolOutcome {
        val before = read()
        val result = applyChanges(before, changes)
        if (result.changed.isEmpty()) {
            val why = if (result.rejected.isEmpty()) "Değerler zaten böyleydi, bir şey değişmedi." else "Geçersiz değerler: ${result.rejected.joinToString()}."
            return AiToolOutcome(ok = result.rejected.isEmpty(), text = why + " Şu anki ayarlar: " + current())
        }
        update { it.withLockLookOf(result.settings) }
        val name = locker()
        val text = buildString {
            append("Kaydedildi: ").append(result.changed.joinToString())
            if (result.rejected.isNotEmpty()) append(". Uygulanmayan geçersiz değerler: ").append(result.rejected.joinToString())
            append(". Bir sonraki kilitlemede geçerli olur.")
            if (name !in STYLED) {
                append(" Not: kurulu kilitleyici ${name ?: "yok"}; bu ayarlar yalnızca swaylock ve i3lock'ta görünür, kullanıcıya swaylock kurmasını öner.")
            }
        }
        val note = if (name in STYLED) null else "Ama bu görünümü yalnız swaylock ve i3lock gösterebiliyor; görmek için birini kur (örnek: sudo apt install swaylock)."
        return AiToolOutcome(ok = true, text = text, summary = "Ekran kilidi: " + result.changed.joinToString(), note = note) {
            update { it.withLockLookOf(before) }
            null
        }
    }

    data class Result(val settings: LauncherSettings, val changed: List<String>, val rejected: List<String>)

    companion object {
        private val STYLED = setOf("swaylock", "i3lock")

        private val OPTIONS: Map<String, Map<String, Any>> = linkedMapOf(
            "reset" to mapOf("type" to "boolean", "description" to "true: önce tüm ekran kilidi ayarlarını varsayılana döndür"),
            "background_color" to mapOf("type" to "string", "description" to "Kilit ekranının arka plan rengi, #RRGGBB"),
            "accent_color" to mapOf("type" to "string", "description" to "Yazarken parlayan halkanın rengi, #RRGGBB (yalnız swaylock)"),
            "use_wallpaper" to mapOf("type" to "boolean", "description" to "Düz renk yerine başlatıcının duvar kâğıdını göster (i3lock yalnız PNG gösterir)"),
            "show_indicator" to mapOf("type" to "boolean", "description" to "Yazarken tepki veren halka"),
            "show_failed_attempts" to mapOf("type" to "boolean", "description" to "Hatalı deneme sayısını göster"),
            "ignore_empty_password" to mapOf("type" to "boolean", "description" to "Boş parolayla Enter'a basmak hatalı deneme sayılmasın"),
        )

        private fun onOff(v: Boolean) = if (v) "true" else "false"

        fun describe(s: LauncherSettings, locker: String?): String = listOf(
            "background_color=${s.lockColor}",
            "accent_color=${s.lockAccent}",
            "use_wallpaper=${onOff(s.lockUseWallpaper)}" + if (s.wallpaperPath == null) " (özel duvar kâğıdı seçilmemiş, düz renk görünür)" else "",
            "show_indicator=${onOff(s.lockShowIndicator)}",
            "show_failed_attempts=${onOff(s.lockShowFailedAttempts)}",
            "ignore_empty_password=${onOff(s.lockIgnoreEmptyPassword)}",
            "kilitleyici=${locker ?: "kurulu değil"}" + if (locker !in STYLED) " (görünüm ayarları yalnızca swaylock ve i3lock'ta uygulanır)" else "",
        ).joinToString(", ")

        /** Pure: what [changes] would make of [start]. */
        fun applyChanges(start: LauncherSettings, changes: Map<String, Any?>): Result {
            var s = if (AiInput.bool(changes, "reset") == true) start.withDefaultLockLook() else start
            val rejected = ArrayList<String>()

            fun colorOf(key: String, label: String, set: (String) -> Unit) {
                if (!changes.containsKey(key)) return
                normalizeHexColor(AiInput.string(changes, key))?.let(set) ?: rejected.add(label)
            }
            fun boolOf(key: String, label: String, set: (Boolean) -> Unit) {
                if (!changes.containsKey(key)) return
                AiInput.bool(changes, key)?.let(set) ?: rejected.add(label)
            }

            colorOf("background_color", "arka plan rengi") { s = s.copy(lockColor = it) }
            colorOf("accent_color", "halka rengi") { s = s.copy(lockAccent = it) }
            boolOf("use_wallpaper", "duvar kâğıdı") { s = s.copy(lockUseWallpaper = it) }
            boolOf("show_indicator", "halka") { s = s.copy(lockShowIndicator = it) }
            boolOf("show_failed_attempts", "hatalı deneme sayısı") { s = s.copy(lockShowFailedAttempts = it) }
            boolOf("ignore_empty_password", "boş parola") { s = s.copy(lockIgnoreEmptyPassword = it) }

            val end = s.sanitized()
            val changed = buildList {
                if (start.lockColor != end.lockColor) add("arka plan rengi")
                if (start.lockAccent != end.lockAccent) add("halka rengi")
                if (start.lockUseWallpaper != end.lockUseWallpaper) add("duvar kâğıdı")
                if (start.lockShowIndicator != end.lockShowIndicator) add("halka")
                if (start.lockShowFailedAttempts != end.lockShowFailedAttempts) add("hatalı deneme sayısı")
                if (start.lockIgnoreEmptyPassword != end.lockIgnoreEmptyPassword) add("boş parola")
            }
            return Result(end, changed, rejected)
        }
    }
}
