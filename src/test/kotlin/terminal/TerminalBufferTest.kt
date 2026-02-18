package terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TerminalBufferTest {

    @Test
    fun `constructor validates dimensions`() {
        assertFailsWith<IllegalArgumentException> { TerminalBuffer(0, 2, 1) }
        assertFailsWith<IllegalArgumentException> { TerminalBuffer(2, 0, 1) }
        assertFailsWith<IllegalArgumentException> { TerminalBuffer(2, 2, -1) }
    }

    @Test
    fun `cursor set and move are clamped`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)

        buffer.setCursorPosition(100, -20)
        assertEquals(CursorPosition(4, 0), buffer.getCursorPosition())

        buffer.moveCursorRight(10)
        buffer.moveCursorDown(10)
        assertEquals(CursorPosition(4, 2), buffer.getCursorPosition())

        buffer.moveCursorLeft(10)
        buffer.moveCursorUp(99)
        assertEquals(CursorPosition(0, 0), buffer.getCursorPosition())
    }

    @Test
    fun `cursor defaults to top-left`() {
        val buffer = TerminalBuffer(width = 10, height = 4, maxScrollbackLines = 0)

        assertEquals(CursorPosition(0, 0), buffer.getCursorPosition())
    }

    @Test
    fun `setting cursor to in-range value keeps exact position`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 1)

        buffer.setCursorPosition(3, 2)
        assertEquals(CursorPosition(3, 2), buffer.getCursorPosition())
    }

    @Test
    fun `clearScreen resets cursor to top-left`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 5)

        buffer.setCursorPosition(3, 1)
        buffer.clearScreen()
        assertEquals(CursorPosition(0, 0), buffer.getCursorPosition())
    }

    @Test
    fun `clearScreenAndScrollback resets cursor and empties scrollback`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 5)

        buffer.setCursorPosition(2, 1)
        buffer.clearScreenAndScrollback()
        assertEquals(CursorPosition(0, 0), buffer.getCursorPosition())
        assertEquals(0, buffer.scrollbackSize)
    }

    @Test
    fun `attribute updates and reset work`() {
        val buffer = TerminalBuffer(width = 5, height = 2, maxScrollbackLines = 10)

        buffer.setForeground(Color.GREEN)
        buffer.setBackground(Color.BLACK)
        buffer.addStyle(Style.BOLD)
        buffer.addStyle(Style.ITALIC)

        assertEquals(Color.GREEN, buffer.getCurrentForeground())
        assertEquals(Color.BLACK, buffer.getCurrentBackground())
        assertEquals(setOf(Style.BOLD, Style.ITALIC), buffer.getCurrentStyles())

        buffer.removeStyle(Style.BOLD)
        assertEquals(setOf(Style.ITALIC), buffer.getCurrentStyles())

        buffer.clearStyles()
        assertEquals(emptySet(), buffer.getCurrentStyles())

        buffer.setForeground(Color.RED)
        buffer.setBackground(Color.BLUE)
        buffer.addStyle(Style.UNDERLINE)
        buffer.resetAttributes()

        assertEquals(Color.DEFAULT, buffer.getCurrentForeground())
        assertEquals(Color.DEFAULT, buffer.getCurrentBackground())
        assertEquals(emptySet(), buffer.getCurrentStyles())
    }

    @Test
    fun `negative cursor movement step is rejected`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 1)

        assertFailsWith<IllegalArgumentException> { buffer.moveCursorUp(-1) }
        assertFailsWith<IllegalArgumentException> { buffer.moveCursorDown(-1) }
        assertFailsWith<IllegalArgumentException> { buffer.moveCursorLeft(-1) }
        assertFailsWith<IllegalArgumentException> { buffer.moveCursorRight(-1) }
    }
}
