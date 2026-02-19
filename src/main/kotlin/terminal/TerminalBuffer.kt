package terminal

import kotlin.math.max
import kotlin.math.min

/**
 * 2D grid of character cells with a cursor, current drawing attributes, and scrollback history.
 *
 * Coordinate system:
 * - x = column, 0-indexed from left
 * - y = row, 0-indexed from top
 * - (0, 0) is the top-left corner of the screen
 *
 * The buffer has two parts:
 * - Screen: last `height` lines, editable, what the user sees
 * - Scrollback: lines that scrolled off the top, read-only history
 *
 * Each line carries an [Line.isWrapped] flag that records whether the line break was caused by
 * reaching the right edge (soft wrap) or by an explicit newline / independent write (hard break).
 * This metadata is needed for correct reflow when the terminal is resized.
 */
class TerminalBuffer(width: Int, height: Int, val maxScrollbackLines: Int) {
    var width: Int = width
        private set

    var height: Int = height
        private set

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

    // The visible screen. screen[y]. Row-major, y=0 is top of screen.
    private var screen: Array<Line> = Array(height) { blankLine() }

    // Scrollback history. First = oldest line, last = most recent line
    private val scrollback: ArrayDeque<Line> = ArrayDeque()
    // Number of lines the user is scrolled up from the live bottom.
    private var viewportOffsetFromBottom: Int = 0

    val scrollbackSize: Int
        get() = scrollback.size

    // -----------------
    // Cursor
    // -----------------
    fun getCursorPosition(): CursorPosition = CursorPosition(cursorX, cursorY)

    fun setCursorPosition(x: Int, y: Int) {
        cursorX = clamp(x, 0, width - 1)
        cursorY = clamp(y, 0, height - 1)
        normalizeCursorColumn()
    }

    fun moveCursorUp(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        cursorY = max(0, cursorY - steps)
        normalizeCursorColumn()
    }

    fun moveCursorDown(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        cursorY = min(height - 1, cursorY + steps)
        normalizeCursorColumn()
    }

    fun moveCursorLeft(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        repeat(steps) {
            if (cursorX == 0) return
            val target = cursorX - 1
            cursorX = if (screen[cursorY][target].isWideContinuation) max(0, target - 1) else target
        }
    }

    fun moveCursorRight(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        repeat(steps) {
            if (cursorX >= width - 1) return
            val next = cursorX + 1
            cursorX = if (screen[cursorY][next].isWideContinuation) min(width - 1, next + 1) else next
        }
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

    // -----------------
    // Operations
    // -----------------

    fun clearScreen() {
        for (row in 0 until height) {
            screen[row] = blankLine()
        }
        setCursorPosition(0, 0)
        clampViewport()
    }

    fun clearScreenAndScrollback() {
        clearScreen()
        scrollback.clear()
        viewportOffsetFromBottom = 0
    }

    fun insertEmptyLine() {
        if (scrollback.size >= maxScrollbackLines) {
            scrollback.removeFirst()
        }
        scrollback.addLast(screen[0])
        if (viewportOffsetFromBottom > 0) {
            viewportOffsetFromBottom++
        }

        // Shift all lines up
        for (row in 0 until height - 1) {
            screen[row] = screen[row + 1]
        }
        screen[height - 1] = blankLine()
        clampViewport()
    }

    fun fillLine(row: Int, ch: Char?) {
        require(row in 0 until height) { "Row out of bounds" }
        for (col in 0 until width) {
            screen[row][col] = currentCell(ch)
        }
        // Filling a line explicitly is not a soft wrap
        screen[row].isWrapped = false
    }

    // ----------------
    // Content access
    // ----------------

    fun getScreenContent(): String = screen.joinToString("\n") { lineToString(it) }

    fun getScrollbackContent(): String = scrollback.joinToString("\n") { lineToString(it) }

    fun getAllContent(): String {
        return buildString {
                    scrollback.forEach { line ->
                        append(lineToString(line))
                        append("\n")
                    }
                    screen.forEach { line ->
                        append(lineToString(line))
                        append("\n")
                    }
                }
                .trimEnd()
    }

    fun getCell(x: Int, y: Int): Cell {
        require(x in 0 until width) { "X out of bounds" }
        require(y in 0 until height) { "Y out of bounds" }
        return screen[y][x]
    }

    fun getScrollbackCell(x: Int, lineIndex: Int): Cell {
        require(lineIndex in 0 until scrollback.size) { "Line index out of bounds" }
        require(x in 0 until width) { "X out of bounds" }
        return scrollback[lineIndex][x]
    }

    fun getLine(y: Int): String {
        require(y in 0 until height) { "Y out of bounds" }
        return lineToString(screen[y])
    }

    fun getScrollbackLine(lineIndex: Int): String {
        require(lineIndex in 0 until scrollback.size) { "Line index out of bounds" }
        return lineToString(scrollback[lineIndex])
    }

    // ----------------
    // Viewport
    // ----------------

    fun getViewportOffset(): Int = viewportOffsetFromBottom

    fun scrollViewportUp(lines: Int = 1) {
        require(lines >= 0) { "Lines must be >= 0" }
        viewportOffsetFromBottom = clamp(viewportOffsetFromBottom + lines, 0, maxViewportOffset())
    }

    fun scrollViewportDown(lines: Int = 1) {
        require(lines >= 0) { "Lines must be >= 0" }
        viewportOffsetFromBottom = clamp(viewportOffsetFromBottom - lines, 0, maxViewportOffset())
    }

    fun resetViewportToBottom() {
        viewportOffsetFromBottom = 0
    }

    fun getViewportLine(row: Int): String {
        require(row in 0 until height) { "Row out of bounds" }
        return lineToString(viewportLine(row))
    }

    fun getViewportContent(): String =
            (0 until height).joinToString("\n") { row -> getViewportLine(row) }

    // ----------------
    // Editing
    // ----------------

    fun write(text: String) {
        WideChar.forEachToken(text) { rawToken ->
            val token = if (rawToken.width == 2 && width == 1) {
                WideChar.Token(text = "?", firstChar = '?', width = 1)
            } else {
                rawToken
            }
            ensureCursorReadyForWrite(token.width)
            writeTokenAtCursor(token)
            cursorX += token.width
        }
    }

    fun insert(text: String) {
        WideChar.forEachToken(text) { token ->
            insertTokenAtCursor(token)
        }
    }

    // ----------------
    // Resize
    // ----------------

    /**
     * Resizes the terminal to [newWidth] x [newHeight].
     *
     * Content is reflowed using [Line.isWrapped] flags:
     * 1. All physical lines (scrollback + screen) are grouped into logical lines.
     * 2. Trailing empty cells are trimmed from each logical line.
     * 3. Each logical line is re-wrapped at the new width.
     * 4. The resulting physical lines are distributed into new scrollback and screen.
     * 5. Cursor is reset to (0, 0).
     */
    fun resize(newWidth: Int, newHeight: Int) {
        require(newWidth > 0) { "Width must be > 0" }
        require(newHeight > 0) { "Height must be > 0" }

        if (newWidth == width && newHeight == height) return

        val allLines = collectAllPhysicalLines()
        trimTrailingBlankFillerLines(allLines)

        val logicalLines = buildLogicalLines(allLines)
        val physicalLines = reflowLogicalLines(logicalLines, newWidth)
        applyResizeResult(newWidth, newHeight, physicalLines)
    }

    private data class LogicalLine(val cells: List<Cell>)
    private data class DisplayToken(val lead: Cell, val width: Int)

    private fun collectAllPhysicalLines(): MutableList<Line> =
            buildList(scrollback.size + height) {
                        addAll(scrollback)
                        addAll(screen)
                    }
                    .toMutableList()

    private fun trimTrailingBlankFillerLines(allLines: MutableList<Line>) {
        while (allLines.isNotEmpty()) {
            val last = allLines.last()
            if (last.isWrapped || last.cells.any { !it.isEmpty }) break
            allLines.removeAt(allLines.size - 1)
        }
    }

    // Groups physical lines into logical lines based on soft wrap metadata. (no length limit)
    private fun buildLogicalLines(allLines: List<Line>): List<LogicalLine> {
        val logicalLines = mutableListOf<LogicalLine>()
        var groupStart = 0

        while (groupStart < allLines.size) {
            var groupEnd = groupStart
            while (groupEnd < allLines.lastIndex && allLines[groupEnd].isWrapped) {
                groupEnd++
            }

            val mergedCells = mutableListOf<Cell>()
            for (lineIdx in groupStart..groupEnd) {
                mergedCells.addAll(allLines[lineIdx].cells)
            }

            while (mergedCells.isNotEmpty() && mergedCells.last().isEmpty) {
                mergedCells.removeAt(mergedCells.size - 1)
            }

            logicalLines.add(LogicalLine(cells = mergedCells))
            groupStart = groupEnd + 1
        }

        return logicalLines
    }

    private fun reflowLogicalLines(
            logicalLines: List<LogicalLine>,
            newWidth: Int
    ): MutableList<Line> {
        val physicalLines = mutableListOf<Line>()

        for (logical in logicalLines) {
            if (logical.cells.isEmpty()) {
                physicalLines.add(Line.blank(newWidth))
                continue
            }

            var offset = 0
            while (offset < logical.cells.size) {
                var end = min(offset + newWidth, logical.cells.size)
                if (end < logical.cells.size) {
                    val boundaryLead = logical.cells[end - 1]
                    val boundaryContinuation = logical.cells[end]
                    if (isWideLead(boundaryLead) && boundaryContinuation.isWideContinuation) {
                        end--
                    }
                }
                if (end == offset) {
                    end = min(offset + 1, logical.cells.size)
                }
                val chunk = logical.cells.subList(offset, end)
                val cells =
                        Array(newWidth) { col -> if (col < chunk.size) chunk[col] else Cell.EMPTY }
                val isWrapped = end < logical.cells.size
                physicalLines.add(Line(cells, isWrapped))
                offset = end
            }
        }

        return physicalLines
    }

    private fun applyResizeResult(newWidth: Int, newHeight: Int, lines: MutableList<Line>) {

        while (lines.size < newHeight) {
            lines.add(Line.blank(newWidth))
        }

        val screenStart = lines.size - newHeight

        width = newWidth
        height = newHeight

        scrollback.clear()
        for (i in 0 until screenStart) {
            scrollback.addLast(lines[i])
        }
        while (scrollback.size > maxScrollbackLines) {
            scrollback.removeFirst()
        }

        screen = Array(newHeight) { row -> lines[screenStart + row] }

        cursorX = 0
        cursorY = 0

        viewportOffsetFromBottom = 0
        clampViewport()
    }

    /**
     * Returns a visual representation of the screen (terminal viewport) with a border and cursor
     * marker. Useful for debugging and test output.
     */
    override fun toString(): String = buildString {
        val border = "+" + "-".repeat(width) + "+"
        val topIndex = viewportTopCombinedIndex()
        val cursorCombinedIndex = scrollback.size + cursorY
        appendLine(border)

        for (viewportRow in 0 until height) {
            append('|')
            val line = viewportLine(viewportRow)
            val combinedRowIndex = topIndex + viewportRow
            for (x in 0 until width) {
                if (x == cursorX && combinedRowIndex == cursorCombinedIndex) {
                    append('█') // cursor marker
                } else {
                    append(line[x].glyph ?: ' ')
                }
            }
            appendLine('|')
        }

        appendLine(border)
        append(
                "Cursor: ($cursorX, $cursorY)  " +
                        "Scrollback: ${scrollback.size}/$maxScrollbackLines lines  " +
                        "Viewport offset: $viewportOffsetFromBottom"
        )
    }

    private fun currentCell(ch: Char?): Cell =
            Cell(ch = ch, glyph = ch?.toString(), style = currentStyles.toSet(), fg = currentFg, bg = currentBg)

    private fun currentCell(token: WideChar.Token): Cell =
            Cell(
                    ch = token.firstChar,
                    glyph = token.text,
                    style = currentStyles.toSet(),
                    fg = currentFg,
                    bg = currentBg
            )

    private fun currentWideContinuationCell(): Cell =
            Cell.wideContinuation(style = currentStyles.toSet(), fg = currentFg, bg = currentBg)

    private fun blankLine(): Line = Line.blank(width)

    private fun lineToString(line: Line): String {
        return line.cells.joinToString("") { cell ->
            cell.glyph ?: " "
        }
    }

    private fun insertTokenAtCursor(token: WideChar.Token) {
        val insertToken = toInsertDisplayToken(token)
        val stream = ArrayDeque<DisplayToken>()
        stream.addLast(insertToken)
        extractDisplayTokensFromScreen(cursorX, cursorY).forEach { stream.addLast(it) }

        renderDisplayTokensFrom(cursorX, cursorY, stream)
        advanceCursorAfterInsert(insertToken.width)
    }

    private fun ensureCursorReadyForWrite(cellWidth: Int) {
        if (cursorX >= width || (cellWidth == 2 && cursorX == width - 1)) {
            // Mark the current line as soft-wrapped before moving to the next
            screen[cursorY].isWrapped = true
            cursorX = 0
            if (cursorY < height - 1) {
                cursorY++
            } else {
                insertEmptyLine()
                cursorY = height - 1
            }
        }
    }

    private fun writeTokenAtCursor(token: WideChar.Token) {
        clearWideArtifactsAt(cursorX, cursorY)
        screen[cursorY][cursorX] = currentCell(token)
        if (token.width == 2) {
            clearWideArtifactsAt(cursorX + 1, cursorY)
            screen[cursorY][cursorX + 1] = currentWideContinuationCell()
        }
    }

    private fun clearWideArtifactsAt(x: Int, y: Int) {
        if (x !in 0 until width || y !in 0 until height) return

        val cell = screen[y][x]
        if (cell.isWideContinuation) {
            screen[y][x] = Cell.EMPTY
            if (x - 1 >= 0) {
                val lead = screen[y][x - 1]
                if (!lead.isWideContinuation && displayWidth(lead) == 2) {
                    screen[y][x - 1] = Cell.EMPTY
                }
            }
            return
        }

        if (!cell.isEmpty && displayWidth(cell) == 2) {
            screen[y][x] = Cell.EMPTY
            if (x + 1 < width && screen[y][x + 1].isWideContinuation) {
                screen[y][x + 1] = Cell.EMPTY
            }
            return
        }

        screen[y][x] = Cell.EMPTY
    }

    private fun normalizeCursorColumn() {
        if (screen[cursorY][cursorX].isWideContinuation) {
            cursorX = max(0, cursorX - 1)
        }
    }

    private fun displayWidth(cell: Cell): Int {
        if (cell.isWideContinuation) return 1
        val glyph = cell.glyph ?: return 1
        return WideChar.width(glyph)
    }

    private fun isWideLead(cell: Cell): Boolean =
            !cell.isWideContinuation && displayWidth(cell) == 2

    private fun toInsertDisplayToken(token: WideChar.Token): DisplayToken {
        if (token.width == 2 && width == 1) {
            return DisplayToken(lead = currentCell('?'), width = 1)
        }
        return DisplayToken(lead = currentCell(token), width = token.width)
    }

    private fun extractDisplayTokensFromScreen(startX: Int, startY: Int): List<DisplayToken> {
        val tokens = mutableListOf<DisplayToken>()
        for (row in startY until height) {
            var col = if (row == startY) startX else 0
            while (col < width) {
                val token = readDisplayTokenAt(row, col)
                tokens.add(token)
                col += token.width
            }
        }
        return tokens
    }

    private fun readDisplayTokenAt(row: Int, col: Int): DisplayToken {
        val cell = screen[row][col]
        if (cell.isWideContinuation) return DisplayToken(Cell.EMPTY, 1)
        if (isWideLeadAt(row, col)) return DisplayToken(cell, 2)
        if (isWideLead(cell)) return DisplayToken(Cell.EMPTY, 1)
        return DisplayToken(cell, 1)
    }

    private fun isWideLeadAt(row: Int, col: Int): Boolean {
        if (col + 1 >= width) return false
        val lead = screen[row][col]
        val continuation = screen[row][col + 1]
        return isWideLead(lead) && continuation.isWideContinuation
    }

    private fun continuationForLead(lead: Cell): Cell =
            Cell.wideContinuation(style = lead.style, fg = lead.fg, bg = lead.bg)

    private fun renderDisplayTokensFrom(
            startX: Int,
            startY: Int,
            stream: ArrayDeque<DisplayToken>
    ) {
        for (rowIndex in startY until height) {
            val rowStart = if (rowIndex == startY) startX else 0
            for (x in rowStart until width) {
                screen[rowIndex][x] = Cell.EMPTY
            }

            var col = rowStart
            while (col < width && stream.isNotEmpty()) {
                val token = stream.first()
                if (token.width == 1) {
                    screen[rowIndex][col] = token.lead
                    stream.removeFirst()
                    col++
                    continue
                }

                if (col == width - 1) {
                    // Keep last cell blank and place the wide token on the next row.
                    col++
                    continue
                }

                screen[rowIndex][col] = token.lead
                screen[rowIndex][col + 1] = continuationForLead(token.lead)
                stream.removeFirst()
                col += 2
            }

            screen[rowIndex].isWrapped = rowIndex < height - 1 && stream.isNotEmpty()
        }
    }

    private fun advanceCursorAfterInsert(steps: Int = 1) {
        require(steps >= 0) { "Steps must be >= 0" }
        repeat(steps) {
            cursorX++
            if (cursorX < width) return@repeat

            cursorX = 0
            if (cursorY < height - 1) {
                cursorY++
            } else {
                cursorX = width - 1
                cursorY = height - 1
            }
        }
    }

    private fun maxViewportOffset(): Int = scrollback.size

    private fun clampViewport() {
        viewportOffsetFromBottom = clamp(viewportOffsetFromBottom, 0, maxViewportOffset())
    }

    private fun viewportTopCombinedIndex(): Int {
        val totalLines = scrollback.size + height
        return max(0, totalLines - height - viewportOffsetFromBottom)
    }

    private fun viewportLine(viewportRow: Int): Line {
        val combinedIndex = viewportTopCombinedIndex() + viewportRow
        return if (combinedIndex < scrollback.size) {
            scrollback[combinedIndex]
        } else {
            screen[combinedIndex - scrollback.size]
        }
    }

    private fun clamp(value: Int, minValue: Int, maxValue: Int): Int =
            min(maxValue, max(minValue, value))
}
