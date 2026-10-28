package com.shellrs.android.terminal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Termux's emulator, fed and typed into as the session does. */
class TerminalSurfaceTest {
    private val surface = TerminalSurface()

    @Test
    fun showsWhatTheServerSentWithWideCharacters() {
        surface.feed("hello\r\n中文 ok".toByteArray())
        assertEquals("hello\n中文 ok", surface.text)
        // Each CJK character takes two columns.
        assertEquals(7, surface.screen.emulator.cursorCol)
    }

    @Test
    fun aNoticeIsDimmedOnALineOfItsOwn() {
        surface.feed("$ ".toByteArray())
        surface.notice("已断开连接")
        assertEquals("$\n已断开连接", surface.text)
    }

    @Test
    fun typingGoesToTheRemoteAsUtf8() {
        val typed = mutableListOf<ByteArray>()
        surface.onInput = { typed += it }
        surface.screen.writeCodePoint(false, '中'.code)
        surface.screen.write("ls\r")
        assertArrayEquals("中".toByteArray(), typed[0])
        assertArrayEquals("ls\r".toByteArray(), typed[1])
    }

    @Test
    fun aPasteIsBracketedWhenTheProgramAsks() {
        val typed = mutableListOf<String>()
        surface.onInput = { typed += String(it) }
        surface.paste("a\nb")
        surface.feed("\u001b[?2004h".toByteArray())
        surface.paste("c")
        assertEquals("a\rb\u001b[200~c\u001b[201~", typed.joinToString(""))
    }

    @Test
    fun turningTheScreenKeepsLinesWithWideCharactersApart() {
        surface.screen.updateSize(54, 20, 9, 18)
        surface.feed("中文测试 ok\r\n宽字符|ab|\r\nabcdef|ab|\r\n$ ".toByteArray())
        surface.screen.updateSize(120, 10, 9, 18)
        assertEquals("中文测试 ok\n宽字符|ab|\nabcdef|ab|\n$", surface.text)
        surface.screen.updateSize(54, 20, 9, 18)
        assertEquals("中文测试 ok\n宽字符|ab|\nabcdef|ab|\n$", surface.text)
    }

    /** A row that once held a wrapped line is not joined to the next after `clear`. */
    @Test
    fun clearingTheScreenForgetsWhichLinesWrapped() {
        surface.screen.updateSize(20, 10, 9, 18)
        surface.feed("first\r\n${"x".repeat(25)}\r\n".toByteArray())
        surface.feed("\u001b[H\u001b[2Jone\r\ntwo\r\nthree\r\n".toByteArray())
        surface.screen.updateSize(40, 10, 9, 18)
        assertEquals("one\ntwo\nthree", surface.text)
    }

    @Test
    fun aNewSizeGoesToTheRemoteInPixelsToo() {
        var size: TerminalSize? = null
        surface.onResize = { size = it }
        surface.screen.updateSize(100, 30, 9, 18)
        assertEquals(TerminalSize(100u, 30u, 900u, 540u), size)
        assertEquals(size, surface.size)
        assertEquals(100, surface.screen.emulator.mColumns)
    }

    @Test
    fun whatAProgramCopiesGoesToTheClipboardAndAReadIsNeverAnswered() {
        val copied = mutableListOf<String>()
        val typed = mutableListOf<ByteArray>()
        surface.onCopy = { copied += it }
        surface.onInput = { typed += it }
        surface.feed("\u001b]52;c;aGVsbG8=\u0007".toByteArray())
        surface.feed("\u001b]52;c;?\u0007".toByteArray())
        assertEquals(listOf("hello"), copied)
        assertTrue(typed.isEmpty())
    }
}
