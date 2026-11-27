package com.shellrs.android.describe

import com.shellrs.android.R
import com.shellrs.core.AiProviderProblem
import com.shellrs.core.AssistantException
import com.shellrs.core.AssistantFailure
import com.shellrs.core.ProviderErrorKind
import com.shellrs.core.TurnEnd

// AI 助手's failures and notes, worded as the desktop words them (its locales/assistant.yml): the
// core types them, with no words of its own.

/** What stands in the way of saving a model service. */
fun Describe.aiProvider(problem: AiProviderProblem): String = when (problem) {
    AiProviderProblem.NAME -> w(R.string.assistant_problem_name)
    AiProviderProblem.BASE_URL -> w(R.string.assistant_problem_base_url)
    AiProviderProblem.MODEL -> w(R.string.assistant_problem_model)
}

/** What a model service's failure means for the user, with what the service said after it. */
fun Describe.provider(kind: ProviderErrorKind, serviceMessage: String?): String {
    val what = when (kind) {
        ProviderErrorKind.KEY_REJECTED -> w(R.string.assistant_error_key_rejected)
        ProviderErrorKind.NOT_FOUND -> w(R.string.assistant_error_not_found)
        ProviderErrorKind.QUOTA_EXHAUSTED -> w(R.string.assistant_error_quota)
        ProviderErrorKind.RATE_LIMITED -> w(R.string.assistant_error_rate_limited)
        ProviderErrorKind.OVERLOADED -> w(R.string.assistant_error_overloaded)
        ProviderErrorKind.CONTEXT_TOO_LONG -> w(R.string.assistant_error_context)
        ProviderErrorKind.BAD_REQUEST -> w(R.string.assistant_error_bad_request)
        ProviderErrorKind.SERVER_ERROR -> w(R.string.assistant_error_server)
        ProviderErrorKind.NETWORK -> w(R.string.assistant_error_network)
        ProviderErrorKind.TIMEOUT -> w(R.string.assistant_error_timeout)
        ProviderErrorKind.PROTOCOL -> w(R.string.assistant_error_protocol)
    }
    return serviceMessage?.takeIf { it.isNotBlank() }?.let { w(R.string.assistant_error_with_detail, what, it) } ?: what
}

/** Why a conversation could not go on. */
fun Describe.assistant(failure: AssistantFailure): String = when (failure) {
    is AssistantFailure.Provider -> provider(failure.kind, failure.serviceMessage)
    is AssistantFailure.Store -> w(R.string.assistant_error_store, failure.detail)
    is AssistantFailure.NotFound -> w(R.string.assistant_error_conversation_gone)
}

/** Why a conversation could not start, a model service be tried, or the conversations be read. */
fun Describe.assistant(error: Throwable): String {
    if (error !is AssistantException) {
        return error.message ?: error.toString()
    }
    return when (error) {
        is AssistantException.NoProvider -> w(R.string.assistant_error_no_provider)
        is AssistantException.NotConnected -> w(R.string.assistant_error_not_connected)
        is AssistantException.Unavailable -> w(R.string.assistant_error_unavailable, error.detail)
        is AssistantException.Provider -> provider(error.kind, error.serviceMessage)
        is AssistantException.Closed -> w(R.string.closed)
        is AssistantException.Internal -> error.detail
    }
}

/** Whether [error] is the model service turning the key down: the way out is its form. */
fun Describe.keyRejected(error: Throwable): Boolean =
    error is AssistantException.Provider && error.kind == ProviderErrorKind.KEY_REJECTED

/** The note a turn that did not simply end leaves under it; none for one that did. */
fun Describe.turnEnd(end: TurnEnd): String? = when (end) {
    TurnEnd.DONE -> null
    TurnEnd.REFUSED -> w(R.string.assistant_turn_refused)
    TurnEnd.STOPPED -> w(R.string.assistant_turn_stopped)
    TurnEnd.STEP_LIMIT -> w(R.string.assistant_turn_step_limit)
    TurnEnd.MAX_TOKENS -> w(R.string.assistant_turn_max_tokens)
    TurnEnd.CONTEXT_FULL -> w(R.string.assistant_turn_context_full)
}
