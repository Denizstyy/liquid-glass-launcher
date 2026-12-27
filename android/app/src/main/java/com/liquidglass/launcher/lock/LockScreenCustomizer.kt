package com.liquidglass.launcher.lock

import com.liquidglass.launcher.model.LauncherSettings
import com.liquidglass.launcher.model.LockClockFont
import com.liquidglass.launcher.model.LockClockLayout
import com.liquidglass.launcher.model.LockClockSize
import com.liquidglass.launcher.model.LockClockStyle
import com.liquidglass.launcher.model.normalizeHexColor
import com.liquidglass.tini.AiCustomizer
import com.liquidglass.tini.AiInput
import com.liquidglass.tini.AiToolOutcome
import java.util.Locale

/**
 * Lets the assistant restyle the Liquid Glass lock screen. [read] and [update] are the launcher's
 * settings state; [update] must be safe to call from a background thread.
 */
class LockScreenCustomizer(
    private val read: () -> LauncherSettings,
    private val update: ((LauncherSettings) -> LauncherSettings) -> Unit,
) : AiCustomizer {

    override val options: Map<String, Map<String, Any>> get() = OPTIONS

    override fun current(): String = describe(read())

    override fun apply(changes: Map<String, Any?>): AiToolOutcome {
        val before = read()
        val result = applyChanges(before, changes)
        if (result.changed.isEmpty()) {
            val why = if (result.rejected.isEmpty()) "Değerler zaten böyleydi, bir şey değişmedi." else "Geçersiz değerler: ${result.rejected.joinToString()}."
            return AiToolOutcome(ok = result.rejected.isEmpty(), text = why + " Şu anki ayarlar: " + describe(read()))
        }
        // Only the look: another setting may have changed since [before] was read.
        update { it.withLockLookOf(result.settings) }
        val text = buildString {
            append("Kaydedildi: ").append(result.changed.joinToString())
            if (result.rejected.isNotEmpty()) append(". Uygulanmayan geçersiz değerler: ").append(result.rejected.joinToString())
            if (!result.settings.lockScreenEnabled) {
                append(". Not: Liquid Glass kilit ekranı kapalı; kullanıcı Ayarlar › Kilit Ekranı bölümünden açmalı.")
            }
        }
        val note = if (result.settings.lockScreenEnabled) null else "Ama Liquid Glass kilit ekranı kapalı; Ayarlar › Kilit Ekranı bölümünden açınca görünür."
        return AiToolOutcome(ok = true, text = text, summary = "Kilit ekranı: " + result.changed.joinToString(), note = note) {
            update { it.withLockLookOf(before) }
            null
        }
    }

    /** [changed] and [rejected] are Turkish labels of the options. */
    data class Result(val settings: LauncherSettings, val changed: List<String>, val rejected: List<String>)

    companion object {
        private val OPTIONS: Map<String, Map<String, Any>> = linkedMapOf(
            "reset" to mapOf("type" to "boolean", "description" to "true: önce tüm kilit ekranı görünüm ayarlarını varsayılana döndür"),
            "clock_weight" to AiInput.enumSchema("Saatin yazı kalınlığı", names(LockClockStyle.entries)),
            "clock_font" to AiInput.enumSchema("Saatin yazı tipi: system, serif (klasik), mono (dijital), cursive (el yazısı)", names(LockClockFont.entries)),
            "clock_size" to AiInput.enumSchema("Saatin boyutu", names(LockClockSize.entries)),
            "clock_layout" to AiInput.enumSchema("inline: 09:41 tek satır; stacked: saat ve dakika alt alta", names(LockClockLayout.entries)),
            "clock_color" to mapOf("type" to "string", "description" to "Saat ve tarih rengi, #RRGGBB (ör. #FFFFFF)"),
            "tint_color" to mapOf("type" to "string", "description" to "Duvar kâğıdının üstüne hafifçe sürülen renk, #RRGGBB; kaldırmak için \"none\""),
            "dim" to mapOf("type" to "number", "description" to "Duvar kâğıdını karartma miktarı, 0 ile 0.85 arası (varsayılan 0.3)"),
            "show_date" to mapOf("type" to "boolean", "description" to "Saatin üstünde tarih"),
            "show_notifications" to mapOf("type" to "boolean", "description" to "Bildirim listesi"),
            "show_media" to mapOf("type" to "boolean", "description" to "Çalan müzik kartı"),
            "show_status_chips" to mapOf("type" to "boolean", "description" to "Şarj ve alarm bilgisi"),
            "show_shortcuts" to mapOf("type" to "boolean", "description" to "Alttaki fener ve kamera düğmeleri"),
            "message" to mapOf(
                "type" to "string",
                "description" to "Saatin altında görünen kısa yazı (en çok ${LauncherSettings.MAX_LOCK_MESSAGE} karakter); kaldırmak için boş metin",
            ),
        )

        private fun names(entries: List<Enum<*>>): List<String> = entries.map { it.name.lowercase(Locale.ROOT) }

        private fun onOff(v: Boolean) = if (v) "true" else "false"

        /** The current values in the tool's own option names, so the model can map them directly. */
        fun describe(s: LauncherSettings): String = listOf(
            "clock_weight=${s.lockClockStyle.name.lowercase(Locale.ROOT)}",
            "clock_font=${s.lockClockFont.name.lowercase(Locale.ROOT)}",
            "clock_size=${s.lockClockSize.name.lowercase(Locale.ROOT)}",
            "clock_layout=${s.lockClockLayout.name.lowercase(Locale.ROOT)}",
            "clock_color=${s.lockClockColor}",
            "tint_color=${s.lockTint ?: "none"}",
            "dim=${String.format(Locale.ROOT, "%.2f", s.lockDim)}",
            "show_date=${onOff(s.lockShowDate)}",
            "show_notifications=${onOff(s.lockShowNotifications)}",
            "show_media=${onOff(s.lockShowMedia)}",
            "show_status_chips=${onOff(s.lockShowInfoChips)}",
            "show_shortcuts=${onOff(s.lockShowShortcuts)}",
            "message=\"${s.lockMessage}\"",
            "kilit ekranı etkin=${if (s.lockScreenEnabled) "evet" else "hayır (Ayarlar › Kilit Ekranı'ndan açılır)"}",
        ).joinToString(", ")

        /** Pure: what [changes] would make of [start]. Unknown keys are ignored (the schema forbids them). */
        fun applyChanges(start: LauncherSettings, changes: Map<String, Any?>): Result {
            var s = if (AiInput.bool(changes, "reset") == true) start.withDefaultLockLook() else start
            val rejected = ArrayList<String>()

            fun <E : Enum<E>> enumOf(key: String, label: String, entries: List<E>, set: (E) -> Unit) {
                if (!changes.containsKey(key)) return
                AiInput.enum(changes, key, entries)?.let(set) ?: rejected.add(label)
            }
            fun boolOf(key: String, label: String, set: (Boolean) -> Unit) {
                if (!changes.containsKey(key)) return
                AiInput.bool(changes, key)?.let(set) ?: rejected.add(label)
            }

            enumOf("clock_weight", "saat kalınlığı", LockClockStyle.entries) { s = s.copy(lockClockStyle = it) }
            enumOf("clock_font", "yazı tipi", LockClockFont.entries) { s = s.copy(lockClockFont = it) }
            enumOf("clock_size", "saat boyutu", LockClockSize.entries) { s = s.copy(lockClockSize = it) }
            enumOf("clock_layout", "saat düzeni", LockClockLayout.entries) { s = s.copy(lockClockLayout = it) }
            if (changes.containsKey("clock_color")) {
                normalizeHexColor(AiInput.string(changes, "clock_color"))?.let { s = s.copy(lockClockColor = it) } ?: rejected.add("saat rengi")
            }
            if (changes.containsKey("tint_color")) {
                val raw = AiInput.string(changes, "tint_color")
                when {
                    raw == null || raw.equals("none", ignoreCase = true) -> s = s.copy(lockTint = null)
                    else -> normalizeHexColor(raw)?.let { s = s.copy(lockTint = it) } ?: rejected.add("renk tonu")
                }
            }
            if (changes.containsKey("dim")) {
                AiInput.number(changes, "dim")?.let { s = s.copy(lockDim = it.toFloat()) } ?: rejected.add("karartma")
            }
            boolOf("show_date", "tarih") { s = s.copy(lockShowDate = it) }
            boolOf("show_notifications", "bildirimler") { s = s.copy(lockShowNotifications = it) }
            boolOf("show_media", "medya kartı") { s = s.copy(lockShowMedia = it) }
            boolOf("show_status_chips", "şarj ve alarm bilgisi") { s = s.copy(lockShowInfoChips = it) }
            boolOf("show_shortcuts", "fener ve kamera") { s = s.copy(lockShowShortcuts = it) }
            if (changes.containsKey("message")) {
                val raw = changes["message"]
                if (raw is String) s = s.copy(lockMessage = raw) else rejected.add("mesaj")
            }

            val end = s.sanitized()
            return Result(end, changedLabels(start, end), rejected)
        }

        private fun changedLabels(a: LauncherSettings, b: LauncherSettings): List<String> = buildList {
            if (a.lockClockStyle != b.lockClockStyle) add("saat kalınlığı")
            if (a.lockClockFont != b.lockClockFont) add("yazı tipi")
            if (a.lockClockSize != b.lockClockSize) add("saat boyutu")
            if (a.lockClockLayout != b.lockClockLayout) add("saat düzeni")
            if (a.lockClockColor != b.lockClockColor) add("saat rengi")
            if (a.lockTint != b.lockTint) add("renk tonu")
            if (a.lockDim != b.lockDim) add("karartma")
            if (a.lockShowDate != b.lockShowDate) add("tarih")
            if (a.lockShowNotifications != b.lockShowNotifications) add("bildirimler")
            if (a.lockShowMedia != b.lockShowMedia) add("medya kartı")
            if (a.lockShowInfoChips != b.lockShowInfoChips) add("şarj ve alarm bilgisi")
            if (a.lockShowShortcuts != b.lockShowShortcuts) add("fener ve kamera")
            if (a.lockMessage != b.lockMessage) add("mesaj")
        }
    }
}
