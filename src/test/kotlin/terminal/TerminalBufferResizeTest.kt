package terminal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TerminalBufferResizeTest {

    // -------------------------------------------------------
    // Basic dimension changes
    // -------------------------------------------------------

    @Test
    fun `resize to same dimensions is a no-op`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)
        buffer.write("Hello")
        buffer.setCursorPosition(2, 0)

        buffer.resize(5, 3)

        assertEquals(5, buffer.width)
        assertEquals(3, buffer.height)
        assertEquals("Hello", buffer.getLine(0))
        assertEquals(CursorPosition(2, 0), buffer.getCursorPosition())
    }

    @Test
    fun `resize validates positive dimensions`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)

        assertFailsWith<IllegalArgumentException> { buffer.resize(0, 3) }
        assertFailsWith<IllegalArgumentException> { buffer.resize(5, 0) }
        assertFailsWith<IllegalArgumentException> { buffer.resize(-1, 3) }
        assertFailsWith<IllegalArgumentException> { buffer.resize(5, -1) }
    }

    @Test
    fun `resize updates width and height properties`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)

        buffer.resize(10, 6)

        assertEquals(10, buffer.width)
        assertEquals(6, buffer.height)
    }

    // -------------------------------------------------------
    // Width increase — reflow joins wrapped lines
    // -------------------------------------------------------

    @Test
    fun `wider resize joins two wrapped lines into one`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)
        buffer.write("HelloWorld")
        // line 0: "Hello" isWrapped=true
        // line 1: "World" isWrapped=false

        buffer.resize(10, 3)

        assertEquals("HelloWorld", buffer.getLine(0))
        assertEquals("          ", buffer.getLine(1))
    }

    @Test
    fun `wider resize does not join non-wrapped lines`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)
        buffer.write("Hello")
        buffer.setCursorPosition(0, 1)
        buffer.write("World")
        // line 0: "Hello" isWrapped=false
        // line 1: "World" isWrapped=false

        buffer.resize(10, 3)

        assertEquals("Hello     ", buffer.getLine(0))
        assertEquals("World     ", buffer.getLine(1))
    }

    @Test
    fun `wider resize partially joins wrapped content`() {
        val buffer = TerminalBuffer(width = 3, height = 4, maxScrollbackLines = 10)
        buffer.write("abcdefgh")
        // abc|def|gh — first two wrapped, last not

        buffer.resize(5, 4)

        // logical line "abcdefgh" (8 chars) at width 5 → "abcde" + "fgh"
        assertEquals("abcde", buffer.getLine(0))
        assertEquals("fgh  ", buffer.getLine(1))
    }

    // -------------------------------------------------------
    // Width decrease — reflow splits lines
    // -------------------------------------------------------

    @Test
    fun `narrower resize splits a long line into multiple wrapped lines`() {
        val buffer = TerminalBuffer(width = 10, height = 4, maxScrollbackLines = 10)
        buffer.write("HelloWorld")

        buffer.resize(5, 4)

        assertEquals("Hello", buffer.getLine(0))
        assertEquals("World", buffer.getLine(1))
    }

    @Test
    fun `narrower resize does not split short lines`() {
        val buffer = TerminalBuffer(width = 10, height = 3, maxScrollbackLines = 10)
        buffer.write("Hi")

        buffer.resize(5, 3)

        assertEquals("Hi   ", buffer.getLine(0))
    }

    @Test
    fun `narrower resize pushes overflow to scrollback`() {
        val buffer = TerminalBuffer(width = 10, height = 2, maxScrollbackLines = 10)
        buffer.write("HelloWorld")
        buffer.setCursorPosition(0, 1)
        buffer.write("Test!Line2")

        buffer.resize(5, 2)

        // "HelloWorld" → "Hello" + "World" (2 lines)
        // "Test!Line2" → "Test!" + "Line2" (2 lines)
        // Total 4 lines, screen height 2 → 2 in scrollback
        assertEquals(2, buffer.scrollbackSize)
        assertEquals("Hello", buffer.getScrollbackLine(0))
        assertEquals("World", buffer.getScrollbackLine(1))
        assertEquals("Test!", buffer.getLine(0))
        assertEquals("Line2", buffer.getLine(1))
    }

    // -------------------------------------------------------
    // Height changes
    // -------------------------------------------------------

    @Test
    fun `taller resize adds blank lines at bottom`() {
        val buffer = TerminalBuffer(width = 5, height = 2, maxScrollbackLines = 10)
        buffer.write("Hello")
        buffer.setCursorPosition(0, 1)
        buffer.write("World")

        buffer.resize(5, 4)

        assertEquals("Hello", buffer.getLine(0))
        assertEquals("World", buffer.getLine(1))
        assertEquals("     ", buffer.getLine(2))
        assertEquals("     ", buffer.getLine(3))
    }

    @Test
    fun `taller resize pulls lines from scrollback`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 10)
        buffer.write("aaabbbccc")
        // scrollback: "aaa", screen: "bbb" | "ccc"
        assertEquals(1, buffer.scrollbackSize)

        buffer.resize(3, 4)

        // Scrollback line should be pulled back onto screen
        assertEquals(0, buffer.scrollbackSize)
        assertEquals("aaa", buffer.getLine(0))
        assertEquals("bbb", buffer.getLine(1))
        assertEquals("ccc", buffer.getLine(2))
        assertEquals("   ", buffer.getLine(3))
    }

    @Test
    fun `shorter resize pushes lines to scrollback`() {
        val buffer = TerminalBuffer(width = 5, height = 4, maxScrollbackLines = 10)
        buffer.write("AAAAA")
        buffer.setCursorPosition(0, 1)
        buffer.write("BBBBB")
        buffer.setCursorPosition(0, 2)
        buffer.write("CCCCC")
        buffer.setCursorPosition(0, 3)
        buffer.write("DDDDD")

        buffer.resize(5, 2)

        assertEquals(2, buffer.scrollbackSize)
        assertEquals("AAAAA", buffer.getScrollbackLine(0))
        assertEquals("BBBBB", buffer.getScrollbackLine(1))
        assertEquals("CCCCC", buffer.getLine(0))
        assertEquals("DDDDD", buffer.getLine(1))
    }

    @Test
    fun `shorter resize to height 1`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)
        buffer.write("AAAAA")
        buffer.setCursorPosition(0, 1)
        buffer.write("BBBBB")
        buffer.setCursorPosition(0, 2)
        buffer.write("CCCCC")

        buffer.resize(5, 1)

        assertEquals(2, buffer.scrollbackSize)
        assertEquals("CCCCC", buffer.getLine(0))
    }

    // -------------------------------------------------------
    // Combined width + height changes
    // -------------------------------------------------------

    @Test
    fun `wider and taller resize together`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 10)
        buffer.write("abcdef")
        // abc|def — wrapped

        buffer.resize(6, 4)

        assertEquals("abcdef", buffer.getLine(0))
        assertEquals("      ", buffer.getLine(1))
    }

    @Test
    fun `narrower and shorter resize together`() {
        val buffer = TerminalBuffer(width = 6, height = 3, maxScrollbackLines = 10)
        buffer.write("abcdef")
        buffer.setCursorPosition(0, 1)
        buffer.write("ghijkl")

        buffer.resize(3, 2)

        // "abcdef" → "abc" + "def" (2 lines)
        // "ghijkl" → "ghi" + "jkl" (2 lines)
        // Total 4 lines, screen 2 → scrollback gets 2
        assertEquals(2, buffer.scrollbackSize)
        assertEquals("abc", buffer.getScrollbackLine(0))
        assertEquals("def", buffer.getScrollbackLine(1))
        assertEquals("ghi", buffer.getLine(0))
        assertEquals("jkl", buffer.getLine(1))
    }

    // -------------------------------------------------------
    // Cursor behavior during resize
    // -------------------------------------------------------

    @Test
    fun `cursor resets to origin after resize`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)
        buffer.write("HelloWorld")
        buffer.setCursorPosition(2, 1)

        buffer.resize(10, 3)

        assertEquals(CursorPosition(0, 0), buffer.getCursorPosition())
        assertEquals("HelloWorld", buffer.getLine(0))
    }

    // -------------------------------------------------------
    // Scrollback behavior during resize
    // -------------------------------------------------------

    @Test
    fun `scrollback respects maxScrollbackLines after resize`() {
        val buffer = TerminalBuffer(width = 10, height = 2, maxScrollbackLines = 2)
        buffer.write("AAAAAAAAAA")
        buffer.setCursorPosition(0, 1)
        buffer.write("BBBBBBBBBB")

        buffer.resize(2, 2)

        // "AAAAAAAAAA" → 5 lines, "BBBBBBBBBB" → 5 lines = 10 total
        // Screen gets last 2, scrollback gets 8, but max is 2 → evict 6
        assertEquals(2, buffer.scrollbackSize)
        // The last 2 scrollback lines should be the most recent ones pushed out
    }

    @Test
    fun `scrollback reflows with screen content on width change`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 10)
        buffer.write("AAAAbbbbcccc")
        // scrollback: "AAAA" (wrapped), screen: "bbbb" (wrapped) | "cccc"
        // This is all one logical line: "AAAAbbbbcccc"
        assertEquals(1, buffer.scrollbackSize)

        buffer.resize(6, 2)

        // "AAAAbbbbcccc" (12 chars) at width 6 → "AAAAbb" + "bbcccc" = 2 lines
        // Fits in screen height 2, no scrollback needed
        assertEquals(0, buffer.scrollbackSize)
        assertEquals("AAAAbb", buffer.getLine(0))
        assertEquals("bbcccc", buffer.getLine(1))
    }

    // -------------------------------------------------------
    // Edge cases
    // -------------------------------------------------------

    @Test
    fun `resize empty buffer`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)

        buffer.resize(10, 5)

        assertEquals(10, buffer.width)
        assertEquals(5, buffer.height)
        assertEquals(CursorPosition(0, 0), buffer.getCursorPosition())
        assertEquals("          ", buffer.getLine(0))
    }

    @Test
    fun `resize to width 1`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 20)
        buffer.write("Hello")

        buffer.resize(1, 10)

        // "Hello" → 5 lines of 1 char each
        assertEquals("H", buffer.getLine(0))
        assertEquals("e", buffer.getLine(1))
        assertEquals("l", buffer.getLine(2))
        assertEquals("l", buffer.getLine(3))
        assertEquals("o", buffer.getLine(4))
    }

    @Test
    fun `resize to height 1`() {
        val buffer = TerminalBuffer(width = 5, height = 3, maxScrollbackLines = 10)
        buffer.write("Hello")
        buffer.setCursorPosition(0, 1)
        buffer.write("World")

        buffer.resize(5, 1)

        assertEquals(1, buffer.height)
        assertEquals("World", buffer.getLine(0))
        assertEquals(1, buffer.scrollbackSize)
        assertEquals("Hello", buffer.getScrollbackLine(0))
    }

    @Test
    fun `resize resets viewport to bottom`() {
        val buffer = TerminalBuffer(width = 3, height = 2, maxScrollbackLines = 10)
        buffer.write("aaabbbccc")
        buffer.scrollViewportUp(1)
        assertEquals(1, buffer.getViewportOffset())

        buffer.resize(6, 3)

        assertEquals(0, buffer.getViewportOffset())
    }

    @Test
    fun `resize preserves cell attributes through reflow`() {
        val buffer = TerminalBuffer(width = 4, height = 2, maxScrollbackLines = 10)
        buffer.setForeground(Color.RED)
        buffer.setBackground(Color.BLUE)
        buffer.addStyle(Style.BOLD)
        buffer.write("abcdefgh")

        buffer.resize(8, 2)

        // "abcdefgh" joined into one line
        assertEquals("abcdefgh", buffer.getLine(0))
        val cellA = buffer.getCell(0, 0)
        assertEquals('a', cellA.ch)
        assertEquals(Color.RED, cellA.fg)
        assertEquals(Color.BLUE, cellA.bg)
        assertEquals(setOf(Style.BOLD), cellA.style)

        val cellH = buffer.getCell(7, 0)
        assertEquals('h', cellH.ch)
        assertEquals(Color.RED, cellH.fg)
        assertEquals(Color.BLUE, cellH.bg)
        assertEquals(setOf(Style.BOLD), cellH.style)
    }

    @Test
    fun `resize with maxScrollbackLines zero discards overflow`() {
        val buffer = TerminalBuffer(width = 10, height = 2, maxScrollbackLines = 0)
        buffer.write("abcdefghij")
        buffer.setCursorPosition(0, 1)
        buffer.write("klmnopqrst")

        buffer.resize(5, 2)

        // 4 lines total, screen 2, would need 2 scrollback but max is 0
        assertEquals(0, buffer.scrollbackSize)
        assertEquals("klmno", buffer.getLine(0))
        assertEquals("pqrst", buffer.getLine(1))
    }
}
