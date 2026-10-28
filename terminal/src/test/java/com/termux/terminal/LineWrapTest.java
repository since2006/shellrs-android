/*
 * Added by ShellRS (see terminal/UPSTREAM.md): rows forget that they wrapped
 * once erased or blanked, so later lines are not joined to them.
 */
package com.termux.terminal;

public class LineWrapTest extends TerminalTestCase {

	public void testClearingTheScreenForgetsWrappedLines() {
		withTerminalSized(3, 3).enterString("abcdef").assertLineWraps(true, false, false);
		enterString("\033[H\033[2Ja\r\nb\r\nc").assertLineWraps(false, false, false);
		resize(5, 3).assertLinesAre("a    ", "b    ", "c    ");
	}

	public void testErasingToTheEndOfALineForgetsItWrapped() {
		withTerminalSized(3, 3).enterString("abcdef\033[1;2H\033[K").assertLineWraps(false, false, false);
		// Erasing only up to the cursor leaves it wrapped.
		withTerminalSized(3, 3).enterString("abcdef\033[1;2H\033[1K").assertLineWraps(true, false, false);
	}

	public void testALineScrolledBackInBlankHasNotWrapped() {
		// The alternate screen keeps no history: scrolling reuses its top row as the new bottom one.
		withTerminalSized(3, 3).enterString("\033[?1049habcdef\r\n\r\n").assertLinesAre("def", "   ", "   ");
		assertLineWraps(false, false, false);
	}

}
