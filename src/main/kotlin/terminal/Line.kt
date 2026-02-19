package terminal

/**
 * A single line in the terminal grid.
 *
 * Wraps a fixed-width array of [Cell]s and carries a [isWrapped] flag
 * that indicates whether this line continues on the next line below
 */
class Line(
    val cells: Array<Cell>,
    var isWrapped: Boolean = false
) {
    val width: Int
        get() = cells.size

    operator fun get(index: Int): Cell = cells[index]

    operator fun set(index: Int, cell: Cell) {
        cells[index] = cell
    }

    companion object {
        fun blank(width: Int): Line = Line(Array(width) { Cell.EMPTY })
    }
}
