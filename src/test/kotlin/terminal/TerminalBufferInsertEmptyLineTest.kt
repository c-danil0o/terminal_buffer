package terminal

import kotlin.test.Test
import kotlin.test.assertEquals

class TerminalBufferInsertEmptyLineTest {

    @Test
    fun `insertEmptyLine moves top screen line to scrollback and shifts screen up`() {
        val buffer = TerminalBuffer(width = 3, height = 3, maxScrollbackLines = 5)
        buffer.fillLine(row = 0, ch = 'a')
        buffer.fillLine(row = 1, ch = 'b')
        buffer.fillLine(row = 2, ch = 'c')

        buffer.insertEmptyLine()

        assertEquals(1, buffer.scrollbackSize)
        assertEquals("aaa", buffer.getScrollbackLine(0))
        assertEquals("bbb", buffer.getLine(0))
        assertEquals("ccc", buffer.getLine(1))
        assertEquals("   ", buffer.getLine(2))
    }

    @Test
    fun `insertEmptyLine respects maxScrollbackLines cap`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 1)
        buffer.fillLine(row = 0, ch = 'a')
        buffer.fillLine(row = 1, ch = 'b')
        buffer.insertEmptyLine()

        buffer.fillLine(row = 0, ch = 'c')
        buffer.fillLine(row = 1, ch = 'd')
        buffer.insertEmptyLine()

        assertEquals(1, buffer.scrollbackSize)
        assertEquals("cc", buffer.getScrollbackLine(0))
        assertEquals("dd", buffer.getLine(0))
        assertEquals("  ", buffer.getLine(1))
    }
}
