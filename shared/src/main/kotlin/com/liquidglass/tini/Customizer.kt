package com.liquidglass.tini

/**
 * A look Tini may change through a customize tool: the lock screen, or the home screen and
 * wallpaper. Each platform lists its own options; the engine only forwards what was asked for.
 */
interface AiCustomizer {
    /** JSON Schema of each option by name. Every option is optional in a call. */
    val options: Map<String, Map<String, Any>>

    /** One line describing the current values. */
    fun current(): String

    /** Applies [changes] (option name to the requested value). Called on a background thread. */
    fun apply(changes: Map<String, Any?>): AiToolOutcome
}

/**
 * [text] describes what happened; [summary] (when [ok]) is shown to the user under the reply.
 * [note] is something the user should know besides, e.g. why the change is not visible yet.
 * [undo] puts back what was there before and returns what it could not put back, if anything.
 */
data class AiToolOutcome(val ok: Boolean, val text: String, val summary: String? = null, val note: String? = null, val undo: (() -> String?)? = null)

/** Readers for loosely typed tool input; each returns null for a missing or wrongly typed value. */
object AiInput {
    fun string(map: Map<String, Any?>, key: String): String? = (map[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }

    fun bool(map: Map<String, Any?>, key: String): Boolean? = map[key] as? Boolean

    fun number(map: Map<String, Any?>, key: String): Double? = (map[key] as? Number)?.toDouble()?.takeIf { it.isFinite() }

    fun <E : Enum<E>> enum(map: Map<String, Any?>, key: String, entries: List<E>): E? =
        string(map, key)?.let { s -> entries.firstOrNull { it.name.equals(s, ignoreCase = true) } }

    /** "#abc", "abc", "#aabbcc" or "aabbcc" as "#AABBCC"; null for anything else. */
    fun color(raw: String?): String? {
        val hex = raw?.trim()?.removePrefix("#") ?: return null
        if (hex.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
        return when (hex.length) {
            3 -> "#" + hex.map { "$it$it" }.joinToString("").uppercase()
            6 -> "#" + hex.uppercase()
            else -> null
        }
    }

    /** Enum schema helper: names in lower case, so the model writes them the way it reads them. */
    fun enumSchema(description: String, names: List<String>): Map<String, Any> =
        mapOf("type" to "string", "enum" to names, "description" to description)
}
