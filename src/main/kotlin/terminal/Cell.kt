package terminal

/**
 * A single immutable cell in the terminal grid.
 * Empty cells use [ch] = null.
 */
data class Cell(
    val ch: Char? = null,
    val glyph: String? = ch?.toString(),
    val isWideContinuation: Boolean = false,
    val style: Set<Style> = emptySet(),
    val fg: Color = Color.DEFAULT,
    val bg: Color = Color.DEFAULT
) {
    val isEmpty: Boolean
        get() = ch == null && glyph == null && !isWideContinuation

    companion object {
        val EMPTY = Cell()
        fun wideContinuation(
            style: Set<Style>,
            fg: Color,
            bg: Color
        ): Cell = Cell(
            ch = null,
            glyph = null,
            isWideContinuation = true,
            style = style,
            fg = fg,
            bg = bg
        )
    }
}
