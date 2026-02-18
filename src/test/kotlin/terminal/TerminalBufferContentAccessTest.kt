package terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TerminalBufferContentAccessTest {

    @Test
    fun `getScreenContent returns all visible lines joined by newline`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 2)
        buffer.fillLine(0, 'a')
        buffer.fillLine(1, 'b')

        assertEquals("aaa\nbbb", buffer.getScreenContent())
    }

    @Test
    fun `getScrollbackContent and getAllContent include scrolled lines`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 3)
        buffer.fillLine(0, 'a')
        buffer.fillLine(1, 'b')
        buffer.insertEmptyLine()
        buffer.fillLine(1, 'c')
        buffer.insertEmptyLine()

        assertEquals("aa\nbb", buffer.getScrollbackContent())
        assertEquals("aa\nbb\ncc", buffer.getAllContent())
    }

    @Test
    fun `getLine and getScrollbackLine return line text`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 2)
        buffer.fillLine(0, 'x')
        buffer.fillLine(1, 'y')
        buffer.insertEmptyLine()

        assertEquals("yyyy", buffer.getLine(0))
        assertEquals("    ", buffer.getLine(1))
        assertEquals("xxxx", buffer.getScrollbackLine(0))
    }

    @Test
    fun `getCell returns screen cell with character and attributes`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 1)
        buffer.setForeground(Color.GREEN)
        buffer.setBackground(Color.BLACK)
        buffer.addStyle(Style.ITALIC)
        buffer.fillLine(1, 'q')

        val cell = buffer.getCell(1, 1)
        assertEquals('q', cell.ch)
        assertEquals(Color.GREEN, cell.fg)
        assertEquals(Color.BLACK, cell.bg)
        assertEquals(setOf(Style.ITALIC), cell.style)
    }

    @Test
    fun `getScrollbackCell returns scrolled cell with character and attributes`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 2)
        buffer.setForeground(Color.RED)
        buffer.fillLine(0, 'm')
        buffer.insertEmptyLine()

        val scrolled = buffer.getScrollbackCell(1, 0)
        assertEquals('m', scrolled.ch)
        assertEquals(Color.RED, scrolled.fg)
    }

    @Test
    fun `empty cell exposes null character`() {
        val buffer = TerminalBuffer(width = 2, height = 1, maxScrollbackLines = 0)
        assertNull(buffer.getCell(0, 0).ch)
    }

    @Test
    fun `content access methods reject out of bounds indices`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 1)

        assertFailsWith<IllegalArgumentException> { buffer.getCell(-1, 0) }
        assertFailsWith<IllegalArgumentException> { buffer.getCell(2, 0) }
        assertFailsWith<IllegalArgumentException> { buffer.getCell(0, 2) }
        assertFailsWith<IllegalArgumentException> { buffer.getLine(-1) }
        assertFailsWith<IllegalArgumentException> { buffer.getLine(2) }
        assertFailsWith<IllegalArgumentException> { buffer.getScrollbackLine(0) }
        assertFailsWith<IllegalArgumentException> { buffer.getScrollbackCell(0, 0) }
    }
}
