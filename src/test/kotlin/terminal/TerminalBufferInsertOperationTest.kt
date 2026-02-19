package terminal

import kotlin.test.Test
import kotlin.test.assertEquals

class TerminalBufferInsertOperationTest {

    @Test
    fun `insert shifts right at cursor and carries into following rows`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 3)
        buffer.write("abcdwxyz")
        buffer.setCursorPosition(1, 0)

        buffer.insert("Q")

        assertEquals("aQbc", buffer.getLine(0))
        assertEquals("dwxy", buffer.getLine(1))
        assertEquals(CursorPosition(2, 0), buffer.getCursorPosition())
        assertEquals(0, buffer.scrollbackSize)
    }

    @Test
    fun `insert wraps cursor across rows`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 2)
        buffer.write("abcdef")
        buffer.setCursorPosition(2, 0)

        buffer.insert("XY")

        assertEquals("abX", buffer.getLine(0))
        assertEquals("Ycd", buffer.getLine(1))
        assertEquals(CursorPosition(1, 1), buffer.getCursorPosition())
    }

    @Test
    fun `insert at last cell keeps cursor in bounds and drops overflow`() {
        val buffer = TerminalBuffer(width = 2, height = 1, maxScrollbackLines = 5)
        buffer.write("ab")
        buffer.setCursorPosition(1, 0)

        buffer.insert("XYZ")

        assertEquals("aZ", buffer.getLine(0))
        assertEquals(CursorPosition(1, 0), buffer.getCursorPosition())
        assertEquals(0, buffer.scrollbackSize)
    }

    @Test
    fun `insert uses current attributes for inserted cells`() {
        val buffer = TerminalBuffer(width = 3, height = 1, maxScrollbackLines = 0)
        buffer.write("abc")
        buffer.setCursorPosition(1, 0)
        buffer.setForeground(Color.YELLOW)
        buffer.setBackground(Color.BLUE)
        buffer.addStyle(Style.BOLD)

        buffer.insert("Q")

        val inserted = buffer.getCell(1, 0)
        assertEquals('Q', inserted.ch)
        assertEquals(Color.YELLOW, inserted.fg)
        assertEquals(Color.BLUE, inserted.bg)
        assertEquals(setOf(Style.BOLD), inserted.style)
        assertEquals("aQb", buffer.getLine(0))
    }

    // -------------------------------------------------------
    // Cascade cursor wrapping
    // -------------------------------------------------------

    @Test
    fun `cursor wraps through multiple rows during insert`() {
        val buffer = TerminalBuffer(width = 3, height = 4, maxScrollbackLines = 0)
        buffer.write("abcdefghijkl") // fills all 4 rows: abc|def|ghi|jkl
        buffer.setCursorPosition(2, 0)

        buffer.insert("1234567")
        assertEquals(CursorPosition(0, 3), buffer.getCursorPosition())
    }

    @Test
    fun `cursor clamps at bottom-right when insert exceeds screen`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 0)
        buffer.write("abcdef") // abc|def
        buffer.setCursorPosition(1, 1)

        buffer.insert("XYZW")

        assertEquals(CursorPosition(2, 1), buffer.getCursorPosition())
    }


    // -------------------------------------------------------
    // Cascade line shifting
    // -------------------------------------------------------

    @Test
    fun `insert at row 0 cascades content through 3 rows`() {
        val buffer = TerminalBuffer(width = 3, height = 3, maxScrollbackLines = 0)
        buffer.write("abcdefghi") // abc|def|ghi
        buffer.setCursorPosition(0, 0)

        buffer.insert("X")

        assertEquals("Xab", buffer.getLine(0))
        assertEquals("cde", buffer.getLine(1))
        assertEquals("fgh", buffer.getLine(2)) // 'i' dropped off
    }


    @Test
    fun `insert mid-row only shifts that row and below`() {
        val buffer = TerminalBuffer(width = 4, height = 3, maxScrollbackLines = 0)
        buffer.write("AAAAbbbbcccc") // AAAA|bbbb|cccc
        buffer.setCursorPosition(1, 1)

        buffer.insert("XY")

        assertEquals("AAAA", buffer.getLine(0)) // row above cursor is untouched
        assertEquals("bXYb", buffer.getLine(1))
        assertEquals("bbcc", buffer.getLine(2)) // last 2 chars of original row 2 dropped
    }

    @Test
    fun `multiple sequential inserts cascade correctly`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 0)
        buffer.write("abcdefgh") // abcd|efgh
        buffer.setCursorPosition(0, 0)

        buffer.insert("1")
        assertEquals("1abc", buffer.getLine(0))
        assertEquals("defg", buffer.getLine(1)) // 'h' dropped

        buffer.insert("2") // cursor is now at (1,0)
        assertEquals("12ab", buffer.getLine(0))
        assertEquals("cdef", buffer.getLine(1)) // 'g' dropped
    }

    @Test
    fun `insert preserves attributes of shifted cells`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 0)
        buffer.setForeground(Color.RED)
        buffer.addStyle(Style.ITALIC)
        buffer.write("abcdef") // all cells are RED + ITALIC
        buffer.setCursorPosition(0, 0)
        buffer.resetAttributes() // insert with default attributes

        buffer.insert("X")

        val insertedCell = buffer.getCell(0, 0)
        assertEquals('X', insertedCell.ch)
        assertEquals(Color.DEFAULT, insertedCell.fg)
        assertEquals(emptySet(), insertedCell.style)

        val shiftedA = buffer.getCell(1, 0)
        assertEquals('a', shiftedA.ch)
        assertEquals(Color.RED, shiftedA.fg)
        assertEquals(setOf(Style.ITALIC), shiftedA.style)

        val shiftedC = buffer.getCell(0, 1)
        assertEquals('c', shiftedC.ch)
        assertEquals(Color.RED, shiftedC.fg)
        assertEquals(setOf(Style.ITALIC), shiftedC.style)
    }

    @Test
    fun `insert into empty grid cascades no real content`() {
        val buffer = TerminalBuffer(width = 3, height = 3, maxScrollbackLines = 0)
        buffer.setCursorPosition(0, 0)

        buffer.insert("AB")

        assertEquals("AB ", buffer.getLine(0))
        assertEquals("   ", buffer.getLine(1)) // no content to cascade
        assertEquals("   ", buffer.getLine(2))
        assertEquals(CursorPosition(2, 0), buffer.getCursorPosition())
    }
}
