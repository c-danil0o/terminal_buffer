package terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TerminalBufferFillLineTest {

    @Test
    fun `fillLine writes character across full row with current attributes`() {
        val buffer = TerminalBuffer(width = 4, height = 3, maxScrollbackLines = 5)
        buffer.setForeground(Color.RED)
        buffer.setBackground(Color.BLUE)
        buffer.addStyle(Style.BOLD)
        buffer.addStyle(Style.UNDERLINE)

        buffer.fillLine(row = 1, ch = 'x')

        assertEquals("xxxx", buffer.getLine(1))
        for (x in 0 until buffer.width) {
            val cell = buffer.getCell(x, 1)
            assertEquals('x', cell.ch)
            assertEquals(Color.RED, cell.fg)
            assertEquals(Color.BLUE, cell.bg)
            assertEquals(setOf(Style.BOLD, Style.UNDERLINE), cell.style)
        }
    }

    @Test
    fun `fillLine with null clears row characters`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 1)
        buffer.fillLine(row = 0, ch = 'a')

        buffer.fillLine(row = 0, ch = null)

        assertEquals("   ", buffer.getLine(0))
        for (x in 0 until buffer.width) {
            assertNull(buffer.getCell(x, 0).ch)
        }
    }

    @Test
    fun `fillLine rejects out of bounds row`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 1)

        assertFailsWith<IllegalArgumentException> { buffer.fillLine(row = -1, ch = 'a') }
        assertFailsWith<IllegalArgumentException> { buffer.fillLine(row = 2, ch = 'a') }
    }
}
