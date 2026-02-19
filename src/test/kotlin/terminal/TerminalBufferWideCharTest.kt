package terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalBufferWideCharTest {

    @Test
    fun `write wide char occupies two cells and advances cursor by 2`() {
        val buffer = TerminalBuffer(width = 6, height = 1, maxScrollbackLines = 0)
        buffer.write("漢")

        assertEquals('漢', buffer.getCell(0, 0).ch)
        assertTrue(buffer.getCell(1, 0).isWideContinuation)
        assertEquals("漢     ", buffer.getLine(0))
        assertEquals(CursorPosition(2, 0), buffer.getCursorPosition())
    }

    @Test
    fun `write multiple wide chars fills cells in pairs`() {
        val buffer = TerminalBuffer(width = 6, height = 1, maxScrollbackLines = 0)
        buffer.write("漢字猫")

        assertEquals('漢', buffer.getCell(0, 0).ch)
        assertTrue(buffer.getCell(1, 0).isWideContinuation)
        assertEquals('字', buffer.getCell(2, 0).ch)
        assertTrue(buffer.getCell(3, 0).isWideContinuation)
        assertEquals('猫', buffer.getCell(4, 0).ch)
        assertTrue(buffer.getCell(5, 0).isWideContinuation)
        assertEquals(CursorPosition(6, 0), buffer.getCursorPosition())
    }

    @Test
    fun `write mixed narrow and wide chars`() {
        val buffer = TerminalBuffer(width = 8, height = 1, maxScrollbackLines = 0)
        buffer.write("a漢b猫")

        assertEquals("a漢 b猫   ", buffer.getLine(0))
        assertEquals('a', buffer.getCell(0, 0).ch)
        assertEquals('漢', buffer.getCell(1, 0).ch)
        assertTrue(buffer.getCell(2, 0).isWideContinuation)
        assertEquals('b', buffer.getCell(3, 0).ch)
        assertEquals('猫', buffer.getCell(4, 0).ch)
        assertTrue(buffer.getCell(5, 0).isWideContinuation)
    }

    @Test
    fun `write wide char applies current attributes`() {
        val buffer = TerminalBuffer(width = 4, height = 1, maxScrollbackLines = 0)
        buffer.setForeground(Color.RED)
        buffer.setBackground(Color.BLUE)
        buffer.addStyle(Style.BOLD)

        buffer.write("漢")

        val cell = buffer.getCell(0, 0)
        assertEquals('漢', cell.ch)
        assertEquals(Color.RED, cell.fg)
        assertEquals(Color.BLUE, cell.bg)
        assertEquals(setOf(Style.BOLD), cell.style)
        assertEquals(true, buffer.getCell(1, 0).isWideContinuation)
    }

    @Test
    fun `wide char at last column wraps to next line`() {
        val buffer = TerminalBuffer(width = 5, height = 2, maxScrollbackLines = 0)
        buffer.write("abcd漢")

        assertEquals("abcd ", buffer.getLine(0))
        assertEquals("漢    ", buffer.getLine(1))
        assertEquals('漢', buffer.getCell(0, 1).ch)
        assertTrue(buffer.getCell(1, 1).isWideContinuation)
    }

    @Test
    fun `narrow char overwrites first half of wide char clears continuation`() {
        val buffer = TerminalBuffer(width = 4, height = 1, maxScrollbackLines = 0)
        buffer.write("漢ab")
        buffer.setCursorPosition(0, 0)
        buffer.write("X")

        assertEquals('X', buffer.getCell(0, 0).ch)
        assertNull(buffer.getCell(1, 0).ch)
        assertEquals(false, buffer.getCell(1, 0).isWideContinuation)
    }

    @Test
    fun `cursor normalize makes overwrite of second half target the wide primary`() {
        val buffer = TerminalBuffer(width = 4, height = 1, maxScrollbackLines = 0)
        buffer.write("漢ab")
        buffer.setCursorPosition(1, 0)
        buffer.write("X")

        assertEquals('X', buffer.getCell(0, 0).ch)
        assertNull(buffer.getCell(1, 0).ch)
    }

    @Test
    fun `insert wide char shifts content right by 2`() {
        val buffer = TerminalBuffer(width = 6, height = 1, maxScrollbackLines = 0)
        buffer.write("abcdef")
        buffer.setCursorPosition(1, 0)

        buffer.insert("漢")

        assertEquals("a漢 bcd", buffer.getLine(0))
        assertEquals('漢', buffer.getCell(1, 0).ch)
        assertTrue(buffer.getCell(2, 0).isWideContinuation)
        assertEquals(CursorPosition(3, 0), buffer.getCursorPosition())
    }

    @Test
    fun `insert narrow char into line with wide chars shifts correctly`() {
        val buffer = TerminalBuffer(width = 6, height = 1, maxScrollbackLines = 0)
        buffer.write("漢字猫")
        buffer.setCursorPosition(0, 0)

        buffer.insert("X")

        assertEquals('X', buffer.getCell(0, 0).ch)
        assertEquals('漢', buffer.getCell(1, 0).ch)
        assertTrue(buffer.getCell(2, 0).isWideContinuation)
    }

    @Test
    fun `insert keeps split wide pair together by moving it to next line`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 0)
        buffer.write("漢字")
        // row0: [漢][cont][字][cont]
        buffer.setCursorPosition(0, 0)

        buffer.insert("X")

        // row0 after insert+repair: [X][漢][cont][ ]
        assertEquals("X漢  ", buffer.getLine(0))
        // row1 starts with moved pair for '字': [字][cont]...
        assertEquals('字', buffer.getCell(0, 1).ch)
        assertTrue(buffer.getCell(1, 1).isWideContinuation)
    }

    @Test
    fun `resize wider joins wrapped wide char lines`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 10)
        buffer.write("漢字猫犬")

        buffer.resize(8, 2)

        assertEquals('漢', buffer.getCell(0, 0).ch)
        assertTrue(buffer.getCell(1, 0).isWideContinuation)
        assertEquals('犬', buffer.getCell(6, 0).ch)
        assertTrue(buffer.getCell(7, 0).isWideContinuation)
    }

    @Test
    fun `resize narrower does not split wide char across line boundary`() {
        val buffer = TerminalBuffer(width = 6, height = 2, maxScrollbackLines = 10)
        buffer.write("ab漢cd")

        buffer.resize(3, 3)

        assertEquals("ab ", buffer.getLine(0))
        assertEquals('漢', buffer.getCell(0, 1).ch)
        assertTrue(buffer.getCell(1, 1).isWideContinuation)
    }

    @Test
    fun `wide chars in scrollback preserve structure`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 5)
        buffer.write("漢字猫犬AB")

        assertEquals(1, buffer.scrollbackSize)
        assertEquals('漢', buffer.getScrollbackCell(0, 0).ch)
        assertTrue(buffer.getScrollbackCell(1, 0).isWideContinuation)
    }

    @Test
    fun `clearScreen clears wide chars`() {
        val buffer = TerminalBuffer(width = 4, height = 1, maxScrollbackLines = 0)
        buffer.write("漢字")
        buffer.clearScreen()

        for (col in 0 until 4) {
            assertNull(buffer.getCell(col, 0).ch)
            assertEquals(false, buffer.getCell(col, 0).isWideContinuation)
        }
    }
}
