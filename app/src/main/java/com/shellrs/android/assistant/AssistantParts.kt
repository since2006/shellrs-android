package com.shellrs.android.assistant

import androidx.annotation.StringRes
import com.shellrs.android.R
import com.shellrs.core.Approval

/** Whether [a] and [b] are the same model of the same service, whatever else of the service changed. */
fun sameModel(a: ModelChoice?, b: ModelChoice?): Boolean =
    a?.provider?.publicId == b?.provider?.publicId && a?.model == b?.model

@get:StringRes
val Approval.labelRes: Int
    get() = when (this) {
        Approval.ASK -> R.string.assistant_approval_ask
        Approval.APPROVE_FOR_ME -> R.string.assistant_approval_approve_for_me
        Approval.FULL_ACCESS -> R.string.assistant_approval_full_access
    }

@get:StringRes
val Approval.noteRes: Int
    get() = when (this) {
        Approval.ASK -> R.string.assistant_approval_ask_note
        Approval.APPROVE_FOR_ME -> R.string.assistant_approval_approve_for_me_note
        Approval.FULL_ACCESS -> R.string.assistant_approval_full_access_note
    }
