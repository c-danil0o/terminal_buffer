package terminal

import kotlin.math.max
import kotlin.math.min

/**
 * 2D grid of character cells with a cursor,
 * current drawing attributes, and scrollback history.
 *
 * Coordinate system:
 *   - x = column, 0-indexed from left
 *   - y = row,    0-indexed from top
 *   - (0, 0) is the top-left corner of the screen
 *
 * The buffer has two parts:
 *   - Screen:    last `height` lines, editable, what the user sees
 *   - Scrollback: lines that scrolled off the top, read-only history
 */
class TerminalBuffer(
    val width: Int,
    val height: Int,
    val maxScrollbackLines: Int
) {
    init {
        require(width > 0) { "Width must be > 0" }
        require(height > 0) { "Height must be > 0" }
        require(maxScrollbackLines >= 0) { "Scrollback must be >= 0" }
    }

    // Current cursor position
    private var cursorX: Int = 0
    private var cursorY: Int = 0

    // Current drawing attributes
    private var currentFg: Color = Color.DEFAULT
    private var currentBg: Color = Color.DEFAULT
    private var currentStyles: MutableSet<Style> = mutableSetOf()

    // The visible screen. screen[y][x]. Row-major, y=0 is top of screen.
    private val screen: Array<Array<Cell>> = Array(height) { blankLine() }

    // Scrollback history. First = oldest line, last = most recent line
    private val scrollback: ArrayDeque<Array<Cell>> = ArrayDeque()

    val scrollbackSize: Int
        get() = scrollback.size

    // -----------------
    // Cursor
    // -----------------
    fun getCursorPosition(): CursorPosition = CursorPosition(cursorX, cursorY)

    fun setCursorPosition(x: Int, y: Int) {
        cursorX = clamp(x, 0, width - 1)
        cursorY = clamp(y, 0, height - 1)
    }

    fun moveCursorUp(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        cursorY = max(0, cursorY - steps)
    }

    fun moveCursorDown(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        cursorY = min(height - 1, cursorY + steps)
    }

    fun moveCursorLeft(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        cursorX = max(0, cursorX - steps)
    }

    fun moveCursorRight(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        cursorX = min(width - 1, cursorX + steps)
    }

    // -----------------
    // Attributes
    // -----------------
    fun setForeground(fg: Color) {
        currentFg = fg
    }

    fun setBackground(bg: Color) {
        currentBg = bg
    }

    fun addStyle(style: Style) {
        currentStyles.add(style)
    }

    fun removeStyle(style: Style) {
        currentStyles.remove(style)
    }

    fun clearStyles() {
        currentStyles.clear()
    }

    fun resetAttributes() {
        currentFg = Color.DEFAULT
        currentBg = Color.DEFAULT
        currentStyles.clear()
    }

    fun getCurrentForeground(): Color = currentFg
    fun getCurrentBackground(): Color = currentBg
    fun getCurrentStyles(): Set<Style> = currentStyles.toSet()

    fun clearScreen() {
        for (row in 0 until height) {
            screen[row] = blankLine()
        }
        setCursorPosition(0, 0)
    }

    fun clearScreenAndScrollback() {
        clearScreen()
        scrollback.clear()
    }

    private fun currentCell(ch: Char): Cell = Cell(
        ch = ch,
        style = currentStyles,
        fg = currentFg,
        bg = currentBg
    )

    private fun blankLine(): Array<Cell> = Array(width) { Cell.EMPTY }

    private fun rowToString(row: List<Cell>): String =
        row.joinToString(separator = "") { it.ch?.toString() ?: " " }

    private fun clamp(value: Int, minValue: Int, maxValue: Int): Int =
        min(maxValue, max(minValue, value))
}
