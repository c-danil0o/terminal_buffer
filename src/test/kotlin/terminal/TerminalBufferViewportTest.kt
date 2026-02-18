package terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TerminalBufferViewportTest {

    @Test
    fun `viewport shows screen at bottom and can scroll through scrollback`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 3)
        buffer.fillLine(0, 'a')
        buffer.fillLine(1, 'b')
        buffer.insertEmptyLine()
        buffer.fillLine(1, 'c')
        buffer.insertEmptyLine()

        assertEquals(0, buffer.getViewportOffset())
        assertEquals("cc\n  ", buffer.getViewportContent())

        buffer.scrollViewportUp(1)
        assertEquals(1, buffer.getViewportOffset())
        assertEquals("bb\ncc", buffer.getViewportContent())

        buffer.scrollViewportUp(99)
        assertEquals(2, buffer.getViewportOffset())
        assertEquals("aa\nbb", buffer.getViewportContent())

        buffer.scrollViewportDown(1)
        assertEquals(1, buffer.getViewportOffset())
        assertEquals("bb\ncc", buffer.getViewportContent())

        buffer.resetViewportToBottom()
        assertEquals(0, buffer.getViewportOffset())
        assertEquals("cc\n  ", buffer.getViewportContent())
    }

    @Test
    fun `viewport stays on same history content when new output arrives while scrolled up`() {
        val buffer = TerminalBuffer(width = 2, height = 1, maxScrollbackLines = 3)
        buffer.write("aa")
        buffer.write("bb")
        buffer.scrollViewportUp(1)
        assertEquals("aa", buffer.getViewportContent())
        assertEquals(1, buffer.getViewportOffset())

        buffer.write("cc")

        assertEquals("aa", buffer.getViewportContent())
        assertEquals(2, buffer.getViewportOffset())

        buffer.resetViewportToBottom()
        assertEquals("cc", buffer.getViewportContent())
    }

    @Test
    fun `viewport methods validate input`() {
        val buffer = TerminalBuffer(width = 2, height = 2, maxScrollbackLines = 1)

        assertFailsWith<IllegalArgumentException> { buffer.scrollViewportUp(-1) }
        assertFailsWith<IllegalArgumentException> { buffer.scrollViewportDown(-1) }
        assertFailsWith<IllegalArgumentException> { buffer.getViewportLine(-1) }
        assertFailsWith<IllegalArgumentException> { buffer.getViewportLine(2) }
    }
}
