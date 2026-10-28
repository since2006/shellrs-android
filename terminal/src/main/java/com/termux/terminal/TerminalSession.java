/*
 * Modified by ShellRS (see terminal/UPSTREAM.md): the upstream class runs a
 * local shell in a pseudo-terminal through JNI. This one has no process of its
 * own. What the user types and the terminal's size go to a Remote (the SSH
 * shell ShellRS's core opens), and what the remote shell prints is handed in
 * through feed(). Its emulator exists from the start, 80 × 24 until a view
 * gives it a size, so output that arrives before the terminal is on screen
 * is kept.
 */
package com.termux.terminal;

import java.util.UUID;

/**
 * A terminal session on a remote shell: the emulator holding the screen and
 * its history, the place keystrokes go, and the client told of changes.
 * <p>
 * All terminal emulation and callback methods are performed on the thread that
 * calls {@link #feed(byte[], int)}, which on Android is the main thread.
 * <p>
 * NOTE: The terminal session may outlive the EmulatorView, so be careful with callbacks!
 */
public final class TerminalSession extends TerminalOutput {

    /** The remote shell: where typed bytes go and what is told the terminal's size. */
    public interface Remote {
        void write(byte[] data, int offset, int count);

        void resize(int columns, int rows, int cellWidthPixels, int cellHeightPixels);
    }

    public static final int DEFAULT_COLUMNS = 80;
    public static final int DEFAULT_ROWS = 24;

    public final String mHandle = UUID.randomUUID().toString();

    final TerminalEmulator mEmulator;

    /** Buffer to write translate code points into utf8 before writing to the remote. */
    private final byte[] mUtf8InputBuffer = new byte[5];

    /** Callback which gets notified when the screen or the title changes. */
    TerminalSessionClient mClient;

    /** Set by the application for user identification of session, not by terminal. */
    public String mSessionName;

    private final Remote mRemote;

    public TerminalSession(Integer transcriptRows, TerminalSessionClient client, Remote remote) {
        this.mClient = client;
        this.mRemote = remote;
        this.mEmulator = new TerminalEmulator(this, DEFAULT_COLUMNS, DEFAULT_ROWS, 0, 0, transcriptRows, client);
    }

    /**
     * @param client The {@link TerminalSessionClient} interface implementation to allow
     *               for communication between {@link TerminalSession} and its client.
     */
    public void updateTerminalSessionClient(TerminalSessionClient client) {
        mClient = client;
        mEmulator.updateTerminalSessionClient(client);
    }

    /** Reflow the emulator to the new size and tell the remote shell. */
    public void updateSize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        mEmulator.resize(columns, rows, cellWidthPixels, cellHeightPixels);
        mRemote.resize(columns, rows, cellWidthPixels, cellHeightPixels);
    }

    /** The terminal title as set through escape sequences or null if none set. */
    public String getTitle() {
        return mEmulator.getTitle();
    }

    /** Process what the remote shell printed and tell the client the screen changed. */
    public void feed(byte[] data, int count) {
        mEmulator.append(data, count);
        notifyScreenUpdate();
    }

    /** Write data to the remote shell. */
    @Override
    public void write(byte[] data, int offset, int count) {
        mRemote.write(data, offset, count);
    }

    /** Write the Unicode code point to the terminal encoded in UTF-8. */
    public void writeCodePoint(boolean prependEscape, int codePoint) {
        if (codePoint > 1114111 || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
            // 1114111 (= 2**16 + 1024**2 - 1) is the highest code point, [0xD800,0xDFFF] is the surrogate range.
            throw new IllegalArgumentException("Invalid code point: " + codePoint);
        }

        int bufferPosition = 0;
        if (prependEscape) mUtf8InputBuffer[bufferPosition++] = 27;

        if (codePoint <= /* 7 bits */0b1111111) {
            mUtf8InputBuffer[bufferPosition++] = (byte) codePoint;
        } else if (codePoint <= /* 11 bits */0b11111111111) {
            /* 110xxxxx leading byte with leading 5 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11000000 | (codePoint >> 6));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else if (codePoint <= /* 16 bits */0b1111111111111111) {
            /* 1110xxxx leading byte with leading 4 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11100000 | (codePoint >> 12));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        } else { /* We have checked codePoint <= 1114111 above, so we have max 21 bits = 0b111111111111111111111 */
            /* 11110xxx leading byte with leading 3 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b11110000 | (codePoint >> 18));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 12) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | ((codePoint >> 6) & 0b111111));
            /* 10xxxxxx continuation byte with following 6 bits */
            mUtf8InputBuffer[bufferPosition++] = (byte) (0b10000000 | (codePoint & 0b111111));
        }
        write(mUtf8InputBuffer, 0, bufferPosition);
    }

    public TerminalEmulator getEmulator() {
        return mEmulator;
    }

    /** Notify the {@link #mClient} that the screen has changed. */
    protected void notifyScreenUpdate() {
        mClient.onTextChanged(this);
    }

    /** Reset state for terminal emulator state. */
    public void reset() {
        mEmulator.reset();
        notifyScreenUpdate();
    }

    @Override
    public void titleChanged(String oldTitle, String newTitle) {
        mClient.onTitleChanged(this);
    }

    @Override
    public void onCopyTextToClipboard(String text) {
        mClient.onCopyTextToClipboard(this, text);
    }

    @Override
    public void onPasteTextFromClipboard() {
        mClient.onPasteTextFromClipboard(this);
    }

    @Override
    public void onBell() {
        mClient.onBell(this);
    }

    @Override
    public void onColorsChanged() {
        mClient.onColorsChanged(this);
    }

}
