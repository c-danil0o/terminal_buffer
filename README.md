# Terminal Text Buffer

A terminal text buffer implementation in Kotlin — the core data structure that terminal emulators use to store and manipulate displayed text.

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

| Type | Purpose |
|---|---|
| `Cell` | A single grid cell storing glyph/attributes (plus wide-char continuation marker) |
| `Line` | A fixed-width array of `Cell`s with an `isWrapped` flag for reflow |
| `CursorPosition` | Value type holding `(x, y)` coordinates |
| `Color` | Enum of 16 ANSI colors plus `DEFAULT` |
| `Style` | Enum of text styles: `BOLD`, `ITALIC`, `UNDERLINE`, `STRIKETHROUGH` |
| `TerminalBuffer` | The main buffer class with all operations |

## Design Decisions

### 1. Line Wrapping Strategy: Per-Row Wrap Flag

**Decision:** Each `Line` carries an `isWrapped: Boolean` flag. When `write()` causes the cursor to advance past the right edge, the current line is marked `isWrapped = true` before moving to the next row. This records that the line break was caused by reaching the screen width (soft wrap), not by an explicit newline or independent write (hard break).

**Alternatives considered:**

| Approach | Description | Resize behavior |
|---|---|---|
| **Per-row wrap flag** ✅ | Each row has a boolean. Consecutive `isWrapped=true` rows form one logical line. | Walk rows, join wrapped sequences, re-chunk at new width. |
| **Logical lines** | Store variable-length logical lines; derive fixed-width rows as a view. | Trivial — just re-render the view at the new width. |
| **Hard wrap only** | No metadata. Each row is independent. | Pad or truncate rows. No reflow. |

**Why per-row wrap flag:**
- Minimal change to a fixed-grid architecture (1 bit per row).
- Industry standard — used by xterm, VTE/GNOME Terminal, iTerm2, Alacritty, Kitty.
- Resize reflow can be implemented later without changing the storage model.
- Logical lines are elegant but require physical-to-logical coordinate mapping in every operation (cursor movement, cell access, scrollback, insert, fill), amounting to a full rewrite.
- Hard wrap only looks wrong to users on resize and loses content when shrinking.

**Known limitation:** When a `write()` crosses the right edge onto a line that already has independent content, that line gets marked as wrapped. On resize to a wider terminal, the two lines will be incorrectly joined. This is the same tradeoff every mainstream terminal makes. In practice it rarely matters because stream output fills entire rows before wrapping, and cursor-positioning programs (vim, htop) use alternate screen mode where reflow is disabled.

---

### 2. `write()` Auto-Scrolls, `insert()` Does Not

**Decision:** When `write()` reaches the bottom-right corner of the screen, it calls `insertEmptyLine()` to scroll the top screen line into scrollback and continue writing. When `insert()` shifts content off the bottom-right corner, that content is silently dropped.

**Rationale — they model fundamentally different things:**

| | `write()` | `insert()` |
|---|---|---|
| **Models** | Program output stream | In-place screen editing |
| **Content source** | New content arriving from a program | Rearranging existing screen content |
| **Overflow handling** | Must preserve → scroll into scrollback | Acceptable to drop → falls off the edge |
| **Real terminal equivalent** | Normal character output (default mode) | Insert Character / ICH (`ESC [ n @`) |
| **Without this behavior** | Terminal is broken — output is lost | Terminal is fine — bounded edit within a workspace |

`write()` scrolls because the terminal has an obligation to accept all program output. Without auto-scroll, running `cat` on a large file would overwrite the last screen line forever.

`insert()` does not scroll because it is an edit within a fixed workspace. If inserting a character on line 5 caused line 0 (completely unrelated content) to vanish into read-only scrollback, that would be surprising and unrecoverable. Dropping overflow also maintains symmetry with a future delete-character operation (shift left, fill blank at right edge) — insert and delete stay as inverses.

---

### 3. `write()` Only Sets `isWrapped`, Never Clears It

**Decision:** The `write()` method sets `isWrapped = true` when the cursor crosses the right edge. It never sets `isWrapped = false`. The flag is only cleared by explicit erase operations (`fillLine`, `clearScreen`, or creating a new blank line).

**Rationale:** A `write()` that doesn't reach the right edge is just patching characters in place — it doesn't know whether it's part of a wrapped logical line or an independent short line. Only the operation that originally created the wrap (or an explicit erase) has enough context to set or clear the flag.

This matches real terminal behavior: programs use erase escape sequences (`ESC[K`, `ESC[2K`) to break wrap relationships before writing new independent content on a line.

**Example showing correct behavior:**
```
write("HelloWorld")   → line 0: "Hello" isWrapped=true, line 1: "World"
setCursorPosition(0, 0)
write("Hi")           → line 0: "Hillo" isWrapped=true (still correct — "llo" continues into "World")
```

If `write("Hi")` had cleared `isWrapped`, the logical line "HelloWorld" would have been incorrectly split, and resize reflow would break.

---

### 4. `insert()` Wraps Across Rows (Non-Standard)

**Decision:** When `insert()` shifts content rightward and it overflows past the last column, the overflow carries to the next row rather than being dropped at the end of the current row.

**How real terminals differ:** The standard Insert Character (ICH) escape sequence (`ESC [ n @`) operates on a single line only. Characters that shift past the right margin are lost. No wrapping to subsequent rows occurs.

**Why we diverge:** The task specification explicitly requires "Insert a text on a line, possibly wrapping the line." Multi-row carry is a deliberate choice to match this spec, making insert behave more like a text-editor insert than a terminal ICH.

**Tradeoff:** This means `insert()` can disturb content on rows below the cursor. A single-line-only insert would be more isolated but wouldn't satisfy the wrapping requirement.

---

### 5. Empty Cells Use `null` Character, Not Space

**Decision:** `Cell.ch` is `Char?`. An empty/unwritten cell has `ch = null`. A cell where a space was explicitly written has `ch = ' '`.

**Why it matters:**
- Distinguishes "nothing was written here" from "a space was intentionally written here."
- Allows future operations to detect trailing blanks vs. intentional spaces (relevant for copy-paste, trimming, or selection).
- `Cell.EMPTY` is the canonical empty cell with `null` character, `DEFAULT` colors, and no styles.
- String rendering treats `null` as a space character for display purposes.

---

### 6. Cell Is Immutable

**Decision:** `Cell` is a Kotlin `data class` with all `val` fields. Every write or insert creates a new `Cell` instance rather than mutating an existing one.

**Pros:**
- No aliasing bugs — sharing a cell reference between positions can't cause unintended mutations.
- Thread-safe by construction.
- Styles are stored as `Set<Style>` (immutable snapshot at write time), so changing the current style set doesn't retroactively affect previously written cells.

**Cons:**
- More object allocation than a mutable approach. Not a concern for terminal-sized grids (typically 80×24 to ~300×80).

---

### 7. Cursor Clamping vs. Errors

**Decision:** Two different policies depending on the operation:

| Operation | Out-of-bounds behavior |
|---|---|
| `setCursorPosition(x, y)` | Silently clamps to valid range |
| `moveCursorUp/Down/Left/Right(n)` | Clamps to screen edge, but rejects negative steps with `IllegalArgumentException` |
| `getCell(x, y)`, `getLine(y)`, etc. | Throws `IllegalArgumentException` |
| `fillLine(row, ch)` | Throws `IllegalArgumentException` |

**Rationale:** Cursor positioning is forgiving because programs frequently send coordinates near or beyond edges (e.g., escape sequences that move the cursor to "column 999" to mean "end of line"). Content access is strict because reading from an invalid position is always a programming error.

---

### 8. Scrollback: Bounded FIFO with Read-Only Access

**Decision:** Scrollback is an `ArrayDeque<Line>` bounded by `maxScrollbackLines`. When the limit is reached, the oldest line (front of the deque) is evicted. No public API exists to modify scrollback content.

**Rationale:**
- `ArrayDeque` gives O(1) add/remove at both ends — efficient for the FIFO eviction pattern.
- Read-only access matches real terminal behavior: scrollback is history you can view but not edit.
- The size bound prevents unbounded memory growth from long-running programs.

---

### 9. Viewport: Offset-From-Bottom Model

**Decision:** The viewport position is tracked as `viewportOffsetFromBottom`. Zero means viewing the live screen. Scrolling up increases the offset. When new content arrives via `write()` while the user is scrolled up, the offset is incremented so the viewport stays on the same historical content.

**Why offset-from-bottom instead of absolute position:**
- The natural resting state is "at the bottom" (offset = 0), which is the common case.
- When new lines are added, the absolute index of every historical line changes (the combined buffer grows), but the offset-from-bottom semantics are stable — "I'm looking at content N lines above the current output" stays meaningful regardless of new output.
- `resetViewportToBottom()` is trivial: set offset to 0.

**Viewport stability behavior:** If the user is scrolled up and new output arrives, the viewport stays in place (viewing the same history). The user must explicitly scroll down or reset to see new content. This matches the behavior of GNOME Terminal, iTerm2, and most modern terminal emulators.

---

### 10. Attributes Are Global State

**Decision:** Foreground color, background color, and style flags are set on the `TerminalBuffer` as current state. All subsequent `write()`, `insert()`, and `fillLine()` operations apply whatever attributes are current at the time of the call.

**Why not per-call parameters:**
- Matches how real terminals work: escape sequences (`ESC[31m` for red, `ESC[1m` for bold, etc.) set attributes as persistent state, then subsequent characters are written with those attributes.
- Reduces parameter noise on the most frequently called methods (`write`, `insert`).
- `resetAttributes()` restores defaults, mirroring `ESC[0m`.

---

### 11. Color Model: 16 ANSI Colors + Default

**Decision:** Colors are represented as a 17-value enum: 8 standard colors, 8 bright variants, and `DEFAULT`.

**What's not included:**
- 256-color palette (indices 16–255 from `ESC[38;5;Nm`)
- 24-bit truecolor RGB (`ESC[38;2;R;G;Bm`)

**Rationale:** The 16-color model covers the vast majority of terminal output. 256-color and truecolor support would require changing `Color` from an enum to a sealed class or similar, which can be done later without affecting the buffer's core logic.

---

### 12. `clearScreen` Does Not Clear Scrollback

**Decision:** `clearScreen()` replaces all screen lines with blank lines and resets the cursor to (0, 0). Scrollback is untouched. `clearScreenAndScrollback()` is a separate method that does both.

**Rationale:** Matches real terminal behavior. The `ESC[2J` (clear screen) escape sequence does not clear scrollback. Programs that clear the screen (like `clear` or `Ctrl-L`) typically only want to reset the visible area. Full history wipe is a distinct, destructive action.

---

### 13. `fillLine` Resets `isWrapped` to `false`

**Decision:** After `fillLine()` fills a row with a character (or null), it explicitly sets `isWrapped = false` on that line.

**Rationale:** Filling a line is an explicit content operation — the caller is deliberately setting the entire row. Any previous wrap relationship is no longer valid. This prevents stale `isWrapped = true` flags from surviving through line manipulation, which would cause incorrect reflow on resize.

---

### 14. `insertEmptyLine` Preserves Viewport Position

**Decision:** When `insertEmptyLine()` scrolls the top screen line into scrollback, if the user is currently scrolled up (`viewportOffsetFromBottom > 0`), the offset is incremented to keep the viewport on the same content.

**Rationale:** Without this adjustment, every new line of output would shift the viewport's view by one line, making it impossible to read scrollback while a program is producing output. Incrementing the offset compensates for the new scrollback line, keeping the viewport stable.

---

### 15. Resize Reflow Algorithm

**Decision:** `resize(newWidth, newHeight)` reflows all content (scrollback + screen) using `isWrapped` flags:

1. Collect all physical lines (scrollback + screen) in order.
2. Trim trailing all-empty lines from the end (but preserve at least up to the cursor's line).
3. Group consecutive physical lines where all but the last have `isWrapped = true` into logical lines.
4. Trim trailing empty cells from each logical line.
5. Re-chunk each logical line at the new width, marking all but the last chunk as `isWrapped = true`.
6. Distribute the resulting physical lines: last `newHeight` go to the screen, the rest to scrollback (respecting `maxScrollbackLines`).

**Why trailing blank lines are trimmed (step 2):** Without this, blank filler rows at the bottom of the original screen would be treated as independent content. On a narrower resize that splits a long line into more rows, these blank lines would push real content into scrollback. For example, resizing a 10×4 screen with "HelloWorld" on line 0 (and 3 blank lines below) to width 5 would push "Hello" into scrollback, leaving only "World" visible. Trimming blank trailing lines prevents this — real content stays on screen and blank lines are re-added as padding if needed.

**Why same-dimensions resize is a no-op:** If `newWidth == width && newHeight == height`, the method returns immediately. No reflow, no viewport reset. This avoids unnecessary work and preserves viewport state.

**Tradeoff:** The reflow rebuilds the entire content from scratch on every resize. For typical terminal sizes (up to ~300×80 with a few thousand scrollback lines) this is fast enough. A more incremental approach would be more complex with no practical benefit at these scales.

---

### 16. Resize Cursor Tracking

**Decision:** The cursor position is mapped through the reflow to stay on the same character:

1. Compute the cursor's offset within its logical line: `(physical lines before cursor in group) × oldWidth + cursorX`.
2. Clamp to the logical line's cell count (the cursor may have been on trailing blanks that were trimmed).
3. Map to the new physical position: `line = offset / newWidth`, `column = offset % newWidth`.
4. Compute the new `cursorY` as the cursor's absolute line index minus the screen start offset, clamped to `[0, newHeight - 1]`.

**Cursor on trailing blanks:** If the cursor was on trailing empty space (e.g., column 8 of a "Hi" line), the offset is clamped to the logical line's length (2 in this case). After reflow, the cursor snaps to the end of the content rather than preserving a position in blank space. This prevents the cursor from landing on a physical line that doesn't exist in the reflowed output.

**Why bottom-anchored screen placement:** After reflow, the screen is the last `newHeight` physical lines. This anchors content to the bottom, matching the behavior of xterm and most terminals — the most recent content stays visible, and older content scrolls into history.

---

### 17. Resize Resets Viewport to Bottom

**Decision:** After a resize, `viewportOffsetFromBottom` is reset to 0 (viewing the live screen).

**Rationale:** The reflow changes the total number of physical lines — logical lines that were 2 rows at the old width might become 1 or 3 rows at the new width. A pre-resize viewport offset would point to a different position in the reflowed content, showing the user unexpected content. Resetting to the bottom is the safest default and matches what most terminal emulators do on resize.

---

### 18. Wide Character Support (Simplified)

**Decision:** `write()`, `insert()`, `resize()` reflow, and cursor movement are width-aware for 2-cell characters (for example CJK ideographs and emoji). Wide-character logic is extracted into `WideChar.kt`.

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

## Project Structure

```
src/
├── main/kotlin/
│   ├── Main.kt                          Demo / manual testing entry point
│   └── terminal/
│       ├── Cell.kt                      Single character cell with attributes
│       ├── Color.kt                     16 ANSI colors + DEFAULT
│       ├── CursorPosition.kt           (x, y) cursor coordinates
│       ├── Line.kt                      Fixed-width cell array + isWrapped flag
│       ├── Style.kt                     Text style flags (bold, italic, etc.)
│       ├── WideChar.kt                  Unicode code-point tokenization + width detection
│       └── TerminalBuffer.kt           Main buffer class
└── test/kotlin/terminal/
    ├── TerminalBufferTest.kt            Constructor, cursor, attributes
    ├── TerminalBufferWriteTest.kt       Write operation and auto-scroll
    ├── TerminalBufferInsertOperationTest.kt  Insert with shift and wrap
    ├── TerminalBufferInsertEmptyLineTest.kt  Scroll and scrollback eviction
    ├── TerminalBufferFillLineTest.kt    Fill line with attributes
    ├── TerminalBufferContentAccessTest.kt   Cell/line/screen content access
    ├── TerminalBufferViewportTest.kt    Viewport scrolling and stability
    └── TerminalBufferResizeTest.kt      Resize reflow, cursor tracking, scrollback
```

## Building and Testing

```sh
./gradlew build    # Compile and run all tests
./gradlew test     # Run tests only
./gradlew run      # Run the demo in Main.kt
```
