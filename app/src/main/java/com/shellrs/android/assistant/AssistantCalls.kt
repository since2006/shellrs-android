package com.shellrs.android.assistant

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.design.Lucide
import com.shellrs.core.AssistantCall
import com.shellrs.core.AssistantToolCall
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

internal val AssistantCall.icon: Lucide
    get() = when (this) {
        is AssistantCall.ReadTerminal -> Lucide.SQUARE_TERMINAL
        is AssistantCall.RunCommand -> Lucide.TERMINAL
        is AssistantCall.ReadFile -> Lucide.FILE_TEXT
    }

/** What it does, in a line. */
internal val AssistantCall.summary: String
    @Composable get() = when (this) {
        is AssistantCall.ReadTerminal -> pluralStringResource(R.plurals.assistant_call_read_terminal, lines.toInt(), lines.toInt())
        is AssistantCall.RunCommand -> command.lineSequence().first()
        is AssistantCall.ReadFile -> stringResource(R.string.assistant_call_read_file, path)
    }

/** The command it runs or the file it reads, whole. */
internal val AssistantCall.subject: String
    get() = when (this) {
        is AssistantCall.ReadTerminal -> ""
        is AssistantCall.RunCommand -> command
        is AssistantCall.ReadFile -> path
    }

/** A call as the conversation saved it: its input is the model's JSON. */
internal fun callOf(tool: AssistantToolCall): AssistantCall? {
    val input = runCatching { Json.parseToJsonElement(tool.input).jsonObject }.getOrNull() ?: return null
    fun text(key: String) = input[key]?.jsonPrimitive?.contentOrNull
    return when (tool.name) {
        "read_terminal" -> AssistantCall.ReadTerminal((input["lines"]?.jsonPrimitive?.intOrNull ?: 200).toUInt())
        "run_command" -> AssistantCall.RunCommand(
            text("command") ?: return null,
            text("cwd"),
            (input["timeout"]?.jsonPrimitive?.longOrNull ?: 60).toULong(),
        )
        "read_file" -> AssistantCall.ReadFile(text("path") ?: return null)
        else -> null
    }
}
