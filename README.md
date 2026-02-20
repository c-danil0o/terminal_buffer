# Terminal Text Buffer

A terminal text buffer implementation in Kotlin

When a shell sends output, the terminal emulator updates this buffer, and the UI renders it.

## Architecture

### Data Model

```
┌─────────────────────────────────────────┐
│              Scrollback                 │  ArrayDeque<Line>, bounded by maxScrollbackLines
│  (read-only history, oldest at top)     │  Lines that scrolled off the top of the screen
├─────────────────────────────────────────┤
│              Screen                     │  Array<Line>, fixed size (width × height)
│  (editable, what the user sees)         │  The live terminal grid
│                                         │
│  Cursor: (x, y)                         │  Where the next character will be written
│  Current attributes: fg, bg, styles     │  Applied to all subsequent edits
└─────────────────────────────────────────┘
```

The coordinate system is 0-indexed with origin at the top-left corner. `x` is the column (horizontal), `y` is the row (vertical).

### Core Types

| Type             | Purpose                                                                          |
| ---------------- | -------------------------------------------------------------------------------- |
| `Cell`           | A single grid cell storing glyph/attributes (plus wide-char continuation marker) |
| `Line`           | A fixed-width array of `Cell`s with an `isWrapped` flag for reflow               |
| `CursorPosition` | Value type holding `(x, y)` coordinates                                          |
| `Color`          | Enum of 16 ANSI colors plus `DEFAULT`                                            |
| `Style`          | Enum of text styles: `BOLD`, `ITALIC`, `UNDERLINE`, `STRIKETHROUGH`              |
| `TerminalBuffer` | The main buffer class with all operations                                        |

## Design Decisions

### 1. Line Wrapping Strategy: Per-Row Wrap Flag

Each `Line` carries an `isWrapped: Boolean` flag. When `write()` causes the cursor to advance past the right edge, the current line is marked `isWrapped = true` before moving to the next row. This records that the line break was caused by reaching the screen width (soft wrap), not by an explicit newline or independent write (hard break).

Alternatives that were considered include storing variable-length logical lines and deriving fixed-width physical lines as a view, or having no wrap metadata and treating every line as independent. The per-row wrap flag is a minimal change to the fixed-grid model that allows correct reflow on resize.

**Known limitation:** When a `write()` crosses the right edge onto a line that already has independent content, that line gets marked as wrapped. On resize to a wider terminal, the two lines will be incorrectly joined.

---

### 2. `write()` Auto-Scrolls, `insert()` Does Not

When `write()` reaches the bottom-right corner of the screen, it calls `insertEmptyLine()` to scroll the top screen line into scrollback and continue writing. When `insert()` shifts content off the bottom-right corner, that content is silently dropped.

`write()` scrolls because the terminal has an obligation to accept all program output. Without auto-scroll, running `cat` on a large file would overwrite the last screen line forever.

`insert()` does not scroll because it is an edit within a fixed workspace. If inserting a character on line 5 caused line 0 (completely unrelated content) to vanish into read-only scrollback, that would be surprising and unrecoverable. Dropping overflow also maintains symmetry with a future delete-character operation (shift left, fill blank at right edge) — insert and delete stay as inverses.

---

### 3. `insert()` Wraps Across Rows

When `insert()` shifts content rightward and it overflows past the last column, the overflow carries to the next row rather than being dropped at the end of the current row.
This implementation differs from the standard Insert Character (ICH) escape sequence (`ESC [ n @`), which operates on a single line only. Characters that shift past the right margin are lost. No wrapping to subsequent rows occurs.
The task specification explicitly requires "Insert a text on a line, possibly wrapping the line." Multi-row carry is a deliberate choice to match this spec, making insert behave more like a text-editor insert than a terminal ICH.

**Tradeoff:** This means `insert()` can disturb content on rows below the cursor. A single-line-only insert would be more isolated but wouldn't satisfy the wrapping requirement.

---

### 4. Cell Is Immutable

`Cell` is a Kotlin `data class` with all `val` fields. Every write or insert creates a new `Cell` instance rather than mutating an existing one.

**Pros:**

- No aliasing bugs — sharing a cell reference between positions can't cause unintended mutations.
- Styles are stored as `Set<Style>` (immutable snapshot at write time), so changing the current style set doesn't retroactively affect previously written cells.

**Cons:**

- More object allocation than a mutable approach.

---

### 5. Cursor Clamping vs. Errors

Two different policies depending on the operation:

| Operation                           | Out-of-bounds behavior                                                            |
| ----------------------------------- | --------------------------------------------------------------------------------- |
| `setCursorPosition(x, y)`           | Silently clamps to valid range                                                    |
| `moveCursorUp/Down/Left/Right(n)`   | Clamps to screen edge, but rejects negative steps with `IllegalArgumentException` |
| `getCell(x, y)`, `getLine(y)`, etc. | Throws `IllegalArgumentException`                                                 |
| `fillLine(row, ch)`                 | Throws `IllegalArgumentException`                                                 |

Cursor positioning is forgiving because programs frequently send coordinates near or beyond edges (e.g., escape sequences that move the cursor to "column 999" to mean "end of line"). Content access is strict because reading from an invalid position is always a programming error.

---

### 6. Scrollback: Bounded FIFO with Read-Only Access

Scrollback is an `ArrayDeque<Line>` bounded by `maxScrollbackLines`. When the limit is reached, the oldest line (front of the deque) is evicted. No public API exists to modify scrollback content.

- `ArrayDeque` gives O(1) add/remove at both ends — efficient for the FIFO eviction pattern.
- Read-only access matches real terminal behavior: scrollback is history you can view but not edit.
- The size bound prevents unbounded memory growth from long-running programs.

---

### 7. Viewport: Offset-From-Bottom Model

The viewport position is tracked as `viewportOffsetFromBottom`. Zero means viewing the live screen. Scrolling up increases the offset. When new content arrives via `write()` while the user is scrolled up, the offset is incremented so the viewport stays on the same historical content.

---

### 8. Resize Reflow Algorithm

`resize(newWidth, newHeight)` reflows all content (scrollback + screen) using `isWrapped` flags:

1. Collect all physical lines (scrollback + screen) in order.
2. Trim trailing all-empty lines from the end
3. Group consecutive physical lines where all but the last have `isWrapped = true` into logical lines.
4. Trim trailing empty cells from each logical line.
5. Re-chunk each logical line at the new width, marking all but the last chunk as `isWrapped = true`.
6. Distribute the resulting physical lines: last `newHeight` go to the screen, the rest to scrollback (respecting `maxScrollbackLines`).
7. Reset cursor position to (0,0)

Resetting the cursor to (0,0) is a simplification that avoids complex edge cases of trying to track the cursor through a reflow that can drastically change line boundaries.

---

### 9. Wide Character Support (Simplified)

`write()`, `insert()`, `resize()` reflow, and cursor movement are width-aware for 2-cell characters (for example CJK ideographs and emoji). Wide-character logic is extracted into `WideChar.kt`.

**Model:**

- Text is iterated by Unicode code point (not Kotlin `Char`) so surrogate-pair emoji are processed as one token.
- Each token is assigned a display width of `1` or `2`.
- A width-2 glyph is stored as:

1. lead cell containing the glyph and attributes
2. continuation cell (`isWideContinuation=true`) occupying the second terminal column

**Cursor behavior:**

- `moveCursorLeft`/`moveCursorRight` skip continuation cells.
- `setCursorPosition` and vertical moves normalize away from continuation cells to the lead cell.
- Writing a width-2 glyph at the last column wraps before writing.

**Overwrite and shift behavior:**

- Before writing, any affected wide lead/continuation pair is cleared so partial/orphaned wide glyphs do not remain.
- `insert()` uses the same 2-cell model, then removes orphaned halves if a shift would split a pair across invalid positions.

**Resize behavior:**

- Reflow never intentionally splits a wide lead cell from its continuation cell at a line boundary.

**Explicit simplification:** zero-width/combining characters are out of scope. The implementation assumes every input token has width `1` or `2`.

## Building and Testing

```sh
./gradlew build    # Compile and run all tests
./gradlew test     # Run tests only
./gradlew run      # Run the demo in Main.kt
```

### Possible improvements

- Support zero-width/combining characters, which would require a more complex cell and cursor movement logic.
- Optimize `resize()` to avoid reflowing all content on every resize, perhaps by tracking line break points more granularly or using a more sophisticated data structure for lines.
- Optimize `insert()` to minimize cell copying when shifting content, especially for large inserts.

### Bonus

_emulator_ branch contains a simple console UI that allows interacting with the `TerminalBuffer` using keyboard input. It demonstrates writing text, moving the cursor, inserting characters, and resizing the terminal. It's not tested and is meant for manual exploration of the buffer behavior.
