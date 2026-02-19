package emulator

import terminal.Color
import terminal.Style
import terminal.TerminalBuffer

/**
 * Minimal interactive terminal emulator for manual testing of TerminalBuffer behavior.
 */
class ConsoleTerminalEmulator(
    width: Int = 20,
    height: Int = 8,
    scrollback: Int = 200
) {
    private val buffer = TerminalBuffer(width, height, scrollback)

    fun run() {
        println("TerminalBuffer console emulator")
        printHelp()
        printBuffer()

        while (true) {
            print("term> ")
            val raw = readlnOrNull() ?: break
            val input = raw.trim()
            if (input.isEmpty()) continue

            if (input.equals("quit", ignoreCase = true) || input.equals("exit", ignoreCase = true)) {
                break
            }

            try {
                handle(input)
            } catch (e: Exception) {
                println("Error: ${e.message}")
            }
        }
    }

    private fun handle(input: String) {
        val command = input.substringBefore(' ').lowercase()
        val rest = input.substringAfter(' ', "")

        when (command) {
            "help" -> printHelp()
            "show" -> printBuffer()
            "status" -> printStatus()
            "write" -> {
                buffer.write(rest)
                printBuffer()
            }
            "insert" -> {
                buffer.insert(rest)
                printBuffer()
            }
            "cursor" -> {
                val (x, y) = parseTwoInts(rest)
                buffer.setCursorPosition(x, y)
                printBuffer()
            }
            "move" -> {
                val parts = rest.trim().split(Regex("\\s+"))
                require(parts.isNotEmpty() && parts[0].isNotBlank()) {
                    "Usage: move <up|down|left|right> [steps]"
                }
                val steps = if (parts.size >= 2) parts[1].toInt() else 1
                when (parts[0].lowercase()) {
                    "up" -> buffer.moveCursorUp(steps)
                    "down" -> buffer.moveCursorDown(steps)
                    "left" -> buffer.moveCursorLeft(steps)
                    "right" -> buffer.moveCursorRight(steps)
                    else -> error("Unknown direction: ${parts[0]}")
                }
                printBuffer()
            }
            "fill" -> {
                val parts = rest.trim().split(Regex("\\s+"), limit = 2)
                require(parts.size == 2) { "Usage: fill <row> <char|space|null>" }
                val row = parts[0].toInt()
                val ch =
                    when (parts[1].lowercase()) {
                        "null" -> null
                        "space" -> ' '
                        else -> parts[1].firstOrNull()
                    }
                require(parts[1].equals("null", true) || ch != null) { "Invalid fill char" }
                buffer.fillLine(row, ch)
                printBuffer()
            }
            "resize" -> {
                val (w, h) = parseTwoInts(rest)
                buffer.resize(w, h)
                printBuffer()
            }
            "scrollup" -> {
                val n = parseOptionalInt(rest, 1)
                buffer.scrollViewportUp(n)
                printBuffer()
            }
            "scrolldown" -> {
                val n = parseOptionalInt(rest, 1)
                buffer.scrollViewportDown(n)
                printBuffer()
            }
            "bottom" -> {
                buffer.resetViewportToBottom()
                printBuffer()
            }
            "clear" -> {
                buffer.clearScreen()
                printBuffer()
            }
            "clearall" -> {
                buffer.clearScreenAndScrollback()
                printBuffer()
            }
            "fg" -> {
                buffer.setForeground(Color.valueOf(rest.trim().uppercase()))
                printStatus()
            }
            "bg" -> {
                buffer.setBackground(Color.valueOf(rest.trim().uppercase()))
                printStatus()
            }
            "style" -> {
                val parts = rest.trim().split(Regex("\\s+"))
                require(parts.isNotEmpty()) { "Usage: style <add|remove|clear> [name]" }
                when (parts[0].lowercase()) {
                    "add" -> {
                        require(parts.size >= 2) { "Usage: style add <name>" }
                        buffer.addStyle(Style.valueOf(parts[1].uppercase()))
                    }
                    "remove" -> {
                        require(parts.size >= 2) { "Usage: style remove <name>" }
                        buffer.removeStyle(Style.valueOf(parts[1].uppercase()))
                    }
                    "clear" -> buffer.clearStyles()
                    else -> error("Unknown style command: ${parts[0]}")
                }
                printStatus()
            }
            "resetattrs" -> {
                buffer.resetAttributes()
                printStatus()
            }
            "line" -> {
                val row = rest.trim().toInt()
                println(buffer.getLine(row))
            }
            "screen" -> println(buffer.getScreenContent())
            "scrollback" -> println(buffer.getScrollbackContent())
            "all" -> println(buffer.getAllContent())
            else -> println("Unknown command: $command. Type `help`.")
        }
    }

    private fun parseTwoInts(raw: String): Pair<Int, Int> {
        val parts = raw.trim().split(Regex("\\s+"))
        require(parts.size >= 2) { "Expected two integers" }
        return parts[0].toInt() to parts[1].toInt()
    }

    private fun parseOptionalInt(raw: String, defaultValue: Int): Int {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) defaultValue else trimmed.toInt()
    }

    private fun printBuffer() {
        println(buffer)
    }

    private fun printStatus() {
        println("Cursor=${buffer.getCursorPosition()} viewportOffset=${buffer.getViewportOffset()}")
        println(
            "Attributes fg=${buffer.getCurrentForeground()} bg=${buffer.getCurrentBackground()} " +
                "styles=${buffer.getCurrentStyles()}"
        )
    }

    private fun printHelp() {
        println("Commands:")
        println("  show")
        println("  write <text>")
        println("  insert <text>")
        println("  cursor <x> <y>")
        println("  move <up|down|left|right> [steps]")
        println("  fill <row> <char|space|null>")
        println("  resize <width> <height>")
        println("  scrollup [lines]")
        println("  scrolldown [lines]")
        println("  bottom")
        println("  clear")
        println("  clearall")
        println("  fg <color>")
        println("  bg <color>")
        println("  style <add|remove|clear> [style]")
        println("  resetattrs")
        println("  status")
        println("  line <row>")
        println("  screen | scrollback | all")
        println("  help")
        println("  quit | exit")
    }
}
