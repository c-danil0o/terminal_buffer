package terminal

import kotlin.test.Test
import kotlin.test.assertEquals

class TerminalBufferWriteTest {

    @Test
    fun `write overwrites from cursor and advances cursor`() {
        val buffer = TerminalBuffer(width = 5, height = 2, maxScrollbackLines = 3)
        buffer.fillLine(0, 'a')
        buffer.setCursorPosition(1, 0)

        buffer.write("BC")

        assertEquals("aBCaa", buffer.getLine(0))
        assertEquals(CursorPosition(3, 0), buffer.getCursorPosition())
    }

    @Test
    fun `write wraps to next row when reaching line end`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 3)

        buffer.write("abcd")

        assertEquals("abc", buffer.getLine(0))
        assertEquals("d  ", buffer.getLine(1))
        assertEquals(CursorPosition(1, 1), buffer.getCursorPosition())
    }

    @Test
    fun `write auto-scrolls when continuing past last row`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 10)

        buffer.write("abcdefg")

        assertEquals(1, buffer.scrollbackSize)
        assertEquals("abc", buffer.getScrollbackLine(0))
        assertEquals("def", buffer.getLine(0))
        assertEquals("g  ", buffer.getLine(1))
        assertEquals(CursorPosition(1, 1), buffer.getCursorPosition())
    }

    @Test
    fun `write scrolling respects scrollback max size`() {
        val buffer = TerminalBuffer(width = 2, height = 1, maxScrollbackLines = 2)

        buffer.write("aabbccdd")

        assertEquals(2, buffer.scrollbackSize)
        assertEquals("bb", buffer.getScrollbackLine(0))
        assertEquals("cc", buffer.getScrollbackLine(1))
        assertEquals("dd", buffer.getLine(0))
    }

    @Test
    fun `write uses current attributes for written cells`() {
        val buffer = TerminalBuffer(width = 2, height = 1, maxScrollbackLines = 0)
        buffer.setForeground(Color.GREEN)
        buffer.setBackground(Color.BLACK)
        buffer.addStyle(Style.ITALIC)

        buffer.write("x")

        val cell = buffer.getCell(0, 0)
        assertEquals('x', cell.ch)
        assertEquals(Color.GREEN, cell.fg)
        assertEquals(Color.BLACK, cell.bg)
        assertEquals(setOf(Style.ITALIC), cell.style)
    }
}
