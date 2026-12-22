package com.shellrs.android.tools

import androidx.annotation.StringRes
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.core.SshException

/** Why something could not be read from the host, in words. */
class Unread(words: String) : Exception(words)

/**
 * What [command] printed on the host, as [parse] reads it, or [Unread] why not: [unreadable] when
 * there is no command for it, as for a name that is none.
 */
suspend fun <T> askHost(
    exec: suspend (String) -> ByteArray,
    command: String?,
    @StringRes unreadable: Int,
    parse: (ByteArray) -> T,
): Result<T> = try {
    Result.success(parse(exec(command ?: throw Unread(Words.get(unreadable)))))
} catch (e: Unread) {
    Result.failure(e)
} catch (e: SshException.NotConnected) {
    Result.failure(Unread(Words.get(R.string.terminal_command_not_connected)))
} catch (e: SshException) {
    Result.failure(Unread(Words.get(R.string.tools_read_failed, Describe.ssh(e))))
}
