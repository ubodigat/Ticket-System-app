package com.ubodigat.ticketsystem.core.designsystem

private val BLOCK_END = Regex("(?i)<br\\s*/?>|</(p|div|li|tr|h[1-6]|blockquote|pre)>")
private val LIST_ITEM = Regex("(?i)<li[^>]*>")
private val SCRIPT_OR_STYLE = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
private val TAG = Regex("<[^>]*>")
private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")
private val EXTRA_BLANK_LINES = Regex("\n{3,}")

private val NAMED_ENTITIES = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß",
    "euro" to "€", "ndash" to "–", "mdash" to "—", "hellip" to "…", "laquo" to "«", "raquo" to "»",
)

/**
 * Wissensartikel kommen als HTML vom Server und werden als reiner Text angezeigt: keine Links, keine Skripte,
 * keine nachgeladenen Inhalte. Absaetze und Listen bleiben als Zeilenumbrueche erhalten.
 */
fun htmlToPlainText(html: String): String {
    val text = html
        .replace(SCRIPT_OR_STYLE, "")
        .replace("\r", "")
        .replace("\n", " ")
        .replace(LIST_ITEM, "• ")
        .replace(BLOCK_END, "\n")
        .replace(TAG, "")
        .replace(ENTITY) { match ->
            val name = match.groupValues[1]
            when {
                name.startsWith("#x") || name.startsWith("#X") -> name.drop(2).toIntOrNull(16)?.let(::codePointToString)
                name.startsWith("#") -> name.drop(1).toIntOrNull()?.let(::codePointToString)
                else -> NAMED_ENTITIES[name]
            } ?: match.value
        }
    return text.lines().joinToString("\n") { it.trim() }.replace(EXTRA_BLANK_LINES, "\n\n").trim()
}

private fun codePointToString(codePoint: Int): String? = when {
    codePoint in 0..0xFFFF -> codePoint.toChar().toString()
    codePoint in 0x10000..0x10FFFF -> {
        val offset = codePoint - 0x10000
        charArrayOf((0xD800 + (offset shr 10)).toChar(), (0xDC00 + (offset and 0x3FF)).toChar()).concatToString()
    }
    else -> null
}
