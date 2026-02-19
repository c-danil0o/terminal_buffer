package terminal

/**
 * Wide-character helpers used by terminal write/cursor behavior.
 *
 * Simplified model:
 * - width is always 1 or 2 cells
 * - no support for zero-width/combining characters
 */
object WideChar {
    data class Token(
        val text: String,
        val firstChar: Char?,
        val width: Int
    )

    fun forEachToken(text: String, onToken: (Token) -> Unit) {
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            val codePointText = String(Character.toChars(codePoint))
            val firstChar = if (codePointText.length == 1) codePointText[0] else null
            onToken(Token(codePointText, firstChar, cellWidth(codePoint)))
            index += Character.charCount(codePoint)
        }
    }

    fun tokens(text: String): List<Token> {
        val result = mutableListOf<Token>()
        forEachToken(text) { result.add(it) }
        return result
    }

    fun width(glyph: String): Int {
        if (glyph.isEmpty()) return 1
        val codePoint = Character.codePointAt(glyph, 0)
        return cellWidth(codePoint)
    }

    private fun cellWidth(codePoint: Int): Int {
        if (isEmoji(codePoint) || isCjkWide(codePoint)) return 2
        return 1
    }

    private fun isEmoji(codePoint: Int): Boolean =
        codePoint in 0x1F300..0x1FAFF ||
            codePoint in 0x2600..0x26FF ||
            codePoint in 0x2700..0x27BF

    private fun isCjkWide(codePoint: Int): Boolean =
        codePoint in 0x1100..0x115F ||
            codePoint in 0x2329..0x232A ||
            codePoint in 0x2E80..0x303E ||
            codePoint in 0x3040..0xA4CF ||
            codePoint in 0xAC00..0xD7A3 ||
            codePoint in 0xF900..0xFAFF ||
            codePoint in 0xFE10..0xFE19 ||
            codePoint in 0xFE30..0xFE6F ||
            codePoint in 0xFF00..0xFF60 ||
            codePoint in 0xFFE0..0xFFE6 ||
            codePoint in 0x20000..0x2FFFD ||
            codePoint in 0x30000..0x3FFFD
}
