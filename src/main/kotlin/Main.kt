import terminal.Color
import terminal.Style
import terminal.TerminalBuffer

fun main() {
    val buffer = TerminalBuffer(width = 12, height = 4, maxScrollbackLines = 20)

    println("== Initial ==")
    println(buffer)

    buffer.write("Hello World")
    println("\n== After write(\"Hello 中🌍\") ==")
    println(buffer)

    buffer.setCursorPosition(2, 1)
    buffer.setForeground(Color.GREEN)
    buffer.addStyle(Style.BOLD)
    buffer.insert("猫A")
    println("\n== After cursor to (2,1) + insert(\"猫A\") ==")
    println(buffer)

    buffer.fillLine(2, '-')
    println("\n== After fillLine(2, '-') ==")
    println(buffer)

    buffer.resize(8, 5)
    println("\n== After resize(8, 5) ==")
    println(buffer)

    buffer.write(" terminal buffer demo")
    println("\n== After additional write ==")
    println(buffer)
}
