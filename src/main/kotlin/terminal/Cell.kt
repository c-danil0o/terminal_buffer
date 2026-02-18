package terminal

/**
 * A single immutable cell in the terminal grid.
 * Empty cells use [ch] = null.
 */
data class Cell(
    val ch: Char? = null,
    val style: Set<Style> = emptySet(),
    val fg: Color = Color.DEFAULT,
    val bg: Color = Color.DEFAULT
) {
    val isEmpty: Boolean
        get() = ch == null

    companion object {
        val EMPTY = Cell()
    }
}
