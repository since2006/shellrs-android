package com.shellrs.android.terminal

import androidx.compose.ui.graphics.toArgb
import com.shellrs.android.design.DarkPalette
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalSessionClient
import com.termux.terminal.TextStyle
import com.termux.terminal.TerminalSession as Screen

/** The terminal's size in characters and pixels. */
data class TerminalSize(val columns: UInt, val rows: UInt, val width: UInt, val height: UInt)

/**
 * Termux's emulator and what it asks of the app. Only this file and the screen's view see
 * Termux: its `TerminalSession` is not the core's terminal, nor this app's.
 *
 * It outlives the views, so the screen keeps its text when the terminal is hidden, shown again
 * or turned: a new view attaches to the same [screen].
 */
class TerminalSurface : TerminalSessionClient {
    /** Bytes the user typed or pasted. */
    var onInput: (ByteArray) -> Unit = {}

    /** Told of each input too: the view keeps the cursor lit. */
    var onTyping: () -> Unit = {}

    /** The columns, rows and pixels the terminal now has. */
    var onResize: (TerminalSize) -> Unit = {}

    /** Told when the screen changed, on the thread that fed it: the view redraws. */
    var onScreenChanged: () -> Unit = {}

    /** What a program copies with OSC 52, or the user copies from a selection. */
    var onCopy: (String) -> Unit = {}

    /** The user asked to paste, from the selection's menu: the view puts the clipboard in. */
    var onPasteRequested: () -> Unit = {}

    /** The size the terminal has now: 80 × 24 until a view gives it one. */
    var size = TerminalSize(Screen.DEFAULT_COLUMNS.toUInt(), Screen.DEFAULT_ROWS.toUInt(), 0u, 0u)
        private set

    val screen = Screen(TRANSCRIPT_ROWS, this, object : Screen.Remote {
        override fun write(data: ByteArray, offset: Int, count: Int) {
            onInput(data.copyOfRange(offset, offset + count))
            onTyping()
        }

        override fun resize(columns: Int, rows: Int, cellWidthPixels: Int, cellHeightPixels: Int) {
            size = TerminalSize(
                columns.coerceAtLeast(1).toUInt(),
                rows.coerceAtLeast(1).toUInt(),
                (columns * cellWidthPixels).coerceAtLeast(0).toUInt(),
                (rows * cellHeightPixels).coerceAtLeast(0).toUInt(),
            )
            onResize(size)
        }
    })

    /** Shows what the server sent. */
    fun feed(bytes: ByteArray) {
        screen.feed(bytes, bytes.size)
    }

    /** Writes a line of the app's own into the terminal, dimmed, as the desktop writes its notices. */
    fun notice(text: String) {
        feed("\r\n\u001b[2m$text\u001b[0m\r\n".toByteArray())
    }

    /** Puts [text] in as typed, bracketed if the program asked for it. */
    fun paste(text: String) {
        screen.emulator.paste(text)
    }

    /** The text on the screen and above it. */
    val text: String
        get() = screen.emulator.screen.transcriptText

    /** What a terminal shows, for AI 助手's `read_terminal`. */
    data class Recent(val text: String, val fullScreen: Boolean)

    /**
     * The last [lines] lines as plain text, wrapped lines joined and the blank ones under the last
     * left out. A full-screen program's screen is all there is: its buffer keeps nothing above.
     */
    fun recentText(lines: Int): Recent {
        val emulator = screen.emulator
        val buffer = emulator.screen
        val all = buffer.getSelectedText(0, -buffer.activeTranscriptRows, emulator.mColumns, emulator.mRows)
            .split('\n')
            .map { it.trimEnd() }
            .dropLastWhile { it.isEmpty() }
        return Recent(all.takeLast(lines.coerceAtLeast(1)).joinToString("\n"), emulator.isAlternateBufferActive)
    }

    /** Why a command could not go on the shell's line. */
    enum class InsertProblem { FULL_SCREEN, MULTILINE }

    /**
     * Puts [command] on the shell's line in place of what was typed there (Ctrl+E, Ctrl+U), and
     * with [run] presses Enter, as the desktop's 插入终端, 命令片段 and 历史命令 do: not over a
     * full-screen program, and not a command of several lines left on the line unless the program
     * takes a paste whole (without one, its first line break would run it). Null when it went in.
     */
    fun insertCommand(command: String, run: Boolean = false): InsertProblem? {
        val emulator = screen.emulator
        if (emulator.isAlternateBufferActive) {
            return InsertProblem.FULL_SCREEN
        }
        if (!run && command.contains('\n') && !emulator.isBracketedPasteMode) {
            return InsertProblem.MULTILINE
        }
        screen.write("\u0005\u0015")
        paste(command)
        if (run) {
            screen.write("\r")
        }
        return null
    }

    // TerminalSessionClient

    override fun onTextChanged(changedSession: Screen) = onScreenChanged()

    override fun onTitleChanged(changedSession: Screen) {}

    override fun onSessionFinished(finishedSession: Screen) {}

    /** OSC 52: what a program copies goes on the clipboard. Reading it back is never answered. */
    override fun onCopyTextToClipboard(session: Screen, text: String) = onCopy(text)

    override fun onPasteTextFromClipboard(session: Screen) = onPasteRequested()

    override fun onBell(session: Screen) {}

    override fun onColorsChanged(session: Screen) = onScreenChanged()

    override fun onTerminalCursorStateChange(state: Boolean) {}

    override fun getTerminalCursorStyle(): Int? = null

    override fun logError(tag: String, message: String) {}

    override fun logWarn(tag: String, message: String) {}

    override fun logInfo(tag: String, message: String) {}

    override fun logDebug(tag: String, message: String) {}

    override fun logVerbose(tag: String, message: String) {}

    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {}

    override fun logStackTrace(tag: String, e: Exception) {}

    companion object {
        init {
            // The desktop's default theme, ShellRS Dark, with the logo's cursor: every emulator starts with these.
            val colors = TerminalColors.COLOR_SCHEME.mDefaultColors
            with(DarkPalette) {
                listOf(
                    ansi0, ansi1, ansi2, ansi3, ansi4, ansi5, ansi6, ansi7,
                    ansi8, ansi9, ansi10, ansi11, ansi12, ansi13, ansi14, ansi15,
                ).forEachIndexed { index, color -> colors[index] = color.toArgb() }
                colors[TextStyle.COLOR_INDEX_FOREGROUND] = termText.toArgb()
                colors[TextStyle.COLOR_INDEX_BACKGROUND] = termBg.toArgb()
                colors[TextStyle.COLOR_INDEX_CURSOR] = accent.toArgb()
            }
        }

        /** The lines kept above the screen, as on the desktop. */
        const val TRANSCRIPT_ROWS = 2000
    }
}
