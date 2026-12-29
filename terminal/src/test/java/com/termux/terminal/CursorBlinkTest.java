package com.termux.terminal;

/** When the cursor blinks, and when it stays lit. */
public class CursorBlinkTest extends TerminalTestCase {

    /** The dark half of a blink. */
    private void assertGoesDark(boolean dark) {
        mTerminal.setCursorBlinkState(false);
        assertEquals(!dark, mTerminal.shouldCursorBeVisible());
        mTerminal.setCursorBlinkState(true);
        assertTrue(mTerminal.shouldCursorBeVisible());
    }

    public void testBlinksWhereTheViewBlinksIt() {
        withTerminalSized(4, 2);
        assertGoesDark(false);
        mTerminal.setCursorBlinkingEnabled(true);
        assertGoesDark(true);
        mTerminal.setCursorBlinkingEnabled(false);
        assertGoesDark(false);
    }

    public void testAProgramSaysWhetherItBlinks() {
        withTerminalSized(4, 2);
        mTerminal.setCursorBlinkingEnabled(true);
        for (int style = 0; style <= 6; style++) {
            enterString("\033[" + style + " q");
            assertGoesDark(style == 0 || style % 2 == 1);
        }
        // One there is not changes nothing.
        enterString("\033[7 q");
        assertGoesDark(false);
        enterString("\033[ q");
        assertGoesDark(true);
    }

    public void testAResetBlinksAgain() {
        withTerminalSized(4, 2);
        mTerminal.setCursorBlinkingEnabled(true);
        enterString("\033[2 q");
        assertGoesDark(false);
        mTerminal.reset();
        assertGoesDark(true);
    }

    public void testHiddenStaysHidden() {
        withTerminalSized(4, 2);
        mTerminal.setCursorBlinkingEnabled(true);
        enterString("\033[?25l");
        mTerminal.setCursorBlinkState(true);
        assertFalse(mTerminal.shouldCursorBeVisible());
        enterString("\033[?25h");
        assertGoesDark(true);
    }
}
