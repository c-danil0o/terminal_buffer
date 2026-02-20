import terminal.Color
import terminal.Style
import terminal.TerminalBuffer

fun main() {
    val buffer = TerminalBuffer(width = 12, height = 4, maxScrollbackLines = 20)

    println("== Initial ==")
    println(buffer)

    buffer.write("Hello world!")
    println("\n== After write(\"Hello world!\") ==")
    println(buffer)

    buffer.setCursorPosition(2, 1)
    buffer.setForeground(Color.GREEN)
    buffer.setBackground(Color.BLACK)
    buffer.addStyle(Style.BOLD)
    buffer.insert("ABC")
    println("\n== After cursor to (2,1) + style + insert(\"ABC\") ==")
    println(buffer)

    buffer.fillLine(2, '-')
    println("\n== After fillLine(2, '-') ==")
    println(buffer)

    buffer.resize(8, 5)
    println("\n== After resize(8, 5) ==")
    println(buffer)

    buffer.write(" demo")
    println("\n== After additional write(\" demo\") ==")
    println(buffer)
}
