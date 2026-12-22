package com.shellrs.android.tools

/** Why a tool beside a terminal has nothing to show of its host, or nothing new. */
sealed interface ToolProblem {
    /** The terminal is not connected, so there is no connection to read on. */
    data object NotConnected : ToolProblem

    /** The program the tool is for is not on the host. */
    data object Missing : ToolProblem

    /** Not a host the tool can read: `uname -s` when it said. */
    data class Unsupported(val system: String?) : ToolProblem

    /** Why it could not be read, in words. What was read before still shows. */
    data class Failed(val reason: String) : ToolProblem
}
