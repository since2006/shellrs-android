package com.shellrs.android.describe

import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.core.Attention
import com.shellrs.core.LoginProblem
import com.shellrs.core.PasswordProblem
import com.shellrs.core.StorageProblem
import com.shellrs.core.SyncFailure
import com.shellrs.core.minSyncPasswordLength

// Sync in words, as the desktop words it (its locales/sync.yml and the sync part of
// settings.yml), for a device rather than a computer.

/** Why a round or a job failed: a whole sentence, shown alone or after 「未能同步」. */
fun Describe.sync(error: Throwable): String {
    if (error !is SyncFailure) {
        return error.message ?: error.toString()
    }
    return when (error) {
        is SyncFailure.Unavailable -> w(R.string.sync_unavailable)
        is SyncFailure.NotSetUp -> w(R.string.sync_not_set_up)
        is SyncFailure.InProgress -> w(R.string.sync_in_progress)
        is SyncFailure.Busy -> w(R.string.sync_busy)
        is SyncFailure.NoKeyring -> w(R.string.sync_no_keyring)
        is SyncFailure.NoLogin -> w(R.string.sync_no_login)
        is SyncFailure.Keychain -> secret(error.problem)
        is SyncFailure.NotSaved -> w(R.string.sync_not_saved, error.detail)
        is SyncFailure.StateNotSaved -> w(R.string.sync_state_not_saved, error.detail)
        is SyncFailure.Storage -> storage(error.problem)
        is SyncFailure.VaultMissing -> w(R.string.sync_vault_missing)
        is SyncFailure.VaultExists -> w(R.string.sync_vault_exists)
        is SyncFailure.VaultTooNew -> w(R.string.sync_vault_too_new)
        is SyncFailure.BadVault -> w(R.string.sync_bad_vault, error.detail)
        is SyncFailure.WrongPassword -> w(R.string.sync_wrong_password)
        is SyncFailure.NeedsPassword -> w(R.string.sync_needs_password)
        is SyncFailure.VaultReplaced -> w(R.string.sync_vault_replaced)
        is SyncFailure.StateUnreadable -> w(R.string.sync_state_unreadable, error.detail)
        is SyncFailure.MassDelete -> Words.count(R.plurals.sync_mass_delete, error.of.toInt(), error.of.toLong(), error.count.toLong())
        is SyncFailure.ReadOnly -> w(R.string.sync_read_only)
        is SyncFailure.Random -> w(R.string.sync_random)
        is SyncFailure.Password -> password(error.problem)
        is SyncFailure.OtherPlace -> w(R.string.sync_other_place)
        is SyncFailure.NoSuchDevice -> w(R.string.sync_no_such_device)
        is SyncFailure.LocationNotSaved -> w(R.string.sync_location_not_saved, error.detail)
        is SyncFailure.BadSetupCode -> w(R.string.sync_bad_setup_code)
        is SyncFailure.SetupCodeTooNew -> w(R.string.sync_setup_code_too_new)
        is SyncFailure.SetupCodeWrongPassword -> w(R.string.sync_setup_code_wrong_password)
        is SyncFailure.Closed -> w(R.string.closed)
        is SyncFailure.Internal -> error.detail
    }
}

/** What the server or the bucket said. */
fun Describe.storage(problem: StorageProblem): String = when (problem) {
    is StorageProblem.NotFound -> w(R.string.storage_not_found)
    is StorageProblem.PreconditionFailed -> w(R.string.storage_precondition_failed)
    is StorageProblem.TooLarge -> w(R.string.storage_too_large)
    is StorageProblem.Timeout -> w(R.string.storage_timeout)
    is StorageProblem.Unauthorized -> w(R.string.storage_unauthorized)
    is StorageProblem.Unavailable -> w(R.string.storage_unavailable, problem.detail)
    is StorageProblem.Io -> w(R.string.storage_io, problem.detail)
}

/** What is wrong with a sync password as typed. */
fun Describe.password(problem: PasswordProblem): String = when (problem) {
    PasswordProblem.MISSING -> w(R.string.sync_password_missing)
    PasswordProblem.TOO_SHORT -> minSyncPasswordLength().toInt().let { Words.count(R.plurals.sync_password_too_short, it) }
    PasswordProblem.MISMATCH -> w(R.string.sync_password_mismatch)
}

/** What is wrong with a server's or a bucket's login as typed. */
fun Describe.login(error: Throwable): String {
    if (error !is LoginProblem) {
        return sync(error)
    }
    return when (error) {
        is LoginProblem.UrlInvalid -> w(R.string.login_url_invalid)
        is LoginProblem.UsernameMissing -> w(R.string.login_username_missing)
        is LoginProblem.PasswordMissing -> w(R.string.login_password_missing)
        is LoginProblem.EndpointInvalid -> w(R.string.login_endpoint_invalid)
        is LoginProblem.BucketInvalid -> w(R.string.login_bucket_invalid)
        is LoginProblem.AccessKeyMissing -> w(R.string.login_access_key_missing)
        is LoginProblem.SecretKeyMissing -> w(R.string.login_secret_key_missing)
    }
}

/** What only the user can settle, as the page and the notice say it. */
fun Describe.attention(attention: Attention): String = when (attention) {
    is Attention.NeedsPassword -> w(R.string.attention_needs_password)
    is Attention.VaultReplaced -> w(R.string.attention_vault_replaced)
    is Attention.Removed -> w(R.string.attention_removed)
    is Attention.MassDelete -> Words.count(R.plurals.attention_mass_delete, attention.count.toInt())
    is Attention.LoginRefused -> w(R.string.attention_login_refused)
}

/** The system a device runs, as people call it. */
fun Describe.platform(platform: String): String = when (platform) {
    "macos" -> "macOS"
    "windows" -> "Windows"
    "linux" -> "Linux"
    "ios" -> "iOS"
    "android" -> "Android"
    else -> platform
}
