package com.shellrs.android.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.FormChecks
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.OpenForm
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.login
import com.shellrs.android.describe.password
import com.shellrs.android.describe.sync
import com.shellrs.core.CheckedLogin
import com.shellrs.core.PasswordProblem
import com.shellrs.core.S3Login
import com.shellrs.core.SyncFailure
import com.shellrs.core.SyncLocation
import com.shellrs.core.checkNewSyncPassword
import com.shellrs.core.checkS3Login
import com.shellrs.core.checkSyncPassword
import com.shellrs.core.checkSyncSetupCode
import com.shellrs.core.checkWebdavLogin
import com.shellrs.core.isSyncSetupCode
import com.shellrs.core.randomSyncPassword
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A WebDAV server or an S3 bucket. */
enum class RemoteKind {
    WEBDAV,
    S3,
    ;

    companion object {
        /** The kind [location] is; a folder signs in to nothing, and is taken for WebDAV. */
        fun of(location: SyncLocation): RemoteKind = if (location is SyncLocation.S3) S3 else WEBDAV
    }
}

/** The folder in the bucket a new sync goes in, as on the desktop: left as it is, both find the same one. */
private const val S3_FOLDER = "ShellRS"

/**
 * A WebDAV server's or an S3 bucket's login: to set sync up there, then the sync password; or to
 * sign in anew where sync goes, [signingIn]. What it starts runs on [scope], the app's.
 */
class SyncLoginForm(private val sync: SyncModel, private val scope: CoroutineScope, val kind: RemoteKind, val signingIn: SyncLocation?) : OpenForm() {
    /** How 测试连接 went. */
    sealed interface Tested {
        data object Connected : Tested

        data class Failed(val reason: String) : Tested
    }

    enum class Field { URL, USERNAME, PASSWORD, ENDPOINT, BUCKET, ACCESS_KEY, SECRET_KEY }

    private val webDav = signingIn as? SyncLocation.WebDav
    private val s3 = signingIn as? SyncLocation.S3
    var url by mutableStateOf(webDav?.url.orEmpty())
    var username by mutableStateOf(webDav?.username.orEmpty())
    var password by mutableStateOf("")
    var endpoint by mutableStateOf(s3?.endpoint.orEmpty())
    var region by mutableStateOf(s3?.region.orEmpty())
    var bucket by mutableStateOf(s3?.bucket.orEmpty())
    var prefix by mutableStateOf(s3?.prefix ?: if (signingIn == null && kind == RemoteKind.S3) S3_FOLDER else "")
    var pathStyle by mutableStateOf(s3?.pathStyle ?: false)
    var accessKey by mutableStateOf(s3?.accessKey.orEmpty())
    var secretKey by mutableStateOf("")

    /** 测试连接 under way. */
    var testing by mutableStateOf<Job?>(null)
        private set
    var tested by mutableStateOf<Tested?>(null)
        private set

    val fields: List<Field> = when (kind) {
        RemoteKind.WEBDAV -> listOf(Field.URL, Field.USERNAME, Field.PASSWORD)
        RemoteKind.S3 -> listOf(Field.ENDPOINT, Field.BUCKET, Field.ACCESS_KEY, Field.SECRET_KEY)
    }
    val checks = FormChecks(fields, { typed(it).isBlank() }, ::problem)

    /** What the login is, for a test to be of. */
    fun login(): List<Any> = listOf(url, username, password, endpoint, region, bucket, prefix, pathStyle, accessKey, secretKey)

    private val opened = login()
    override val changed: Boolean
        get() = login() != opened

    private fun typed(field: Field): String = when (field) {
        Field.URL -> url
        Field.USERNAME -> username
        Field.PASSWORD -> password
        Field.ENDPOINT -> endpoint
        Field.BUCKET -> bucket
        Field.ACCESS_KEY -> accessKey
        Field.SECRET_KEY -> secretKey
    }

    private fun problem(field: Field): String? {
        // The core says the first that is wrong: each is asked of with the others filled in.
        val filled = { of: Field, with: String -> if (of == field) typed(of) else with }
        return try {
            when (kind) {
                RemoteKind.WEBDAV -> checkWebdavLogin(
                    filled(Field.URL, "https://dav.example.com"),
                    filled(Field.USERNAME, "x"),
                    filled(Field.PASSWORD, "x"),
                )
                RemoteKind.S3 -> checkS3Login(
                    S3Login(
                        filled(Field.ENDPOINT, "https://s3.example.com"),
                        region,
                        filled(Field.BUCKET, "x"),
                        prefix,
                        pathStyle,
                        filled(Field.ACCESS_KEY, "x"),
                        filled(Field.SECRET_KEY, "x"),
                    ),
                )
            }
            null
        } catch (e: Exception) {
            Describe.login(e)
        }
    }

    /** The fields as typed, checked; null after saying what is wrong. */
    private fun checked(): CheckedLogin? {
        if (!checks.pass()) {
            return null
        }
        return try {
            when (kind) {
                RemoteKind.WEBDAV -> checkWebdavLogin(url, username, password)
                RemoteKind.S3 -> checkS3Login(S3Login(endpoint, region, bucket, prefix, pathStyle, accessKey, secretKey))
            }
        } catch (e: Exception) {
            trouble = Trouble(Words.get(R.string.login_failed), Describe.login(e))
            null
        }
    }

    fun test() {
        forget()
        val login = checked() ?: return
        testing = scope.launch {
            try {
                sync.testConnection(login.location, login.login)
                tested = Tested.Connected
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tested = Tested.Failed(Describe.sync(e))
            } finally {
                testing = null
            }
        }
    }

    /** What was tried is not what the form holds any more, or is given up. */
    fun forget() {
        testing?.cancel()
        testing = null
        tested = null
    }

    override fun end() = forget()

    /** Signs in anew; or, setting up, goes to the sync password, to join where sync is there already. */
    fun commit(slot: FormSlot) {
        val login = checked() ?: return
        forget()
        attempt(scope, Words.get(R.string.login_failed), Describe::sync) {
            if (signingIn != null) {
                sync.changeLogin(login.location, login.login)
                slot.close(this)
            } else {
                val present = sync.inspect(login.location, login.login)
                val purpose = if (present) PasswordStep.Purpose.Join(JoinReason.FIRST) else PasswordStep.Purpose.Create
                if (slot.form === this) {
                    slot.step(SyncPasswordForm(sync, scope, PasswordStep(purpose, login.location, login.login), before = this))
                }
            }
        }
    }
}

/**
 * What a sync password is asked for. Not a data class: [login] is the server's or the bucket's
 * secret, which a generated toString would print.
 */
class PasswordStep(
    val purpose: Purpose,
    /** Where sync is set up or joined; null to change the password, and for a setup code, which says where. */
    val location: SyncLocation?,
    /** The server's or the bucket's login, typed the step before; null for the one the keychain keeps. */
    val login: String?,
) {
    sealed interface Purpose {
        /** Set sync up with a new one. */
        data object Create : Purpose

        data class Join(val reason: JoinReason) : Purpose

        /**
         * Join the sync this setup code is of: the place and the login are in the code, which the
         * password opens. Not a data class: to one who knows the password the code is the login.
         */
        class Code(val code: String) : Purpose

        /** 更换同步密码. */
        data object Change : Purpose
    }
}

/** Why the sync password is asked for, to join. */
enum class JoinReason {
    /** This device joins the sync it found. */
    FIRST,

    /** The password was changed on another device. */
    NEW_PASSWORD,

    /** Sync was reset on another device. */
    RESET,
}

/**
 * The sync password: a new one typed twice to set sync up or change it, or the one there is to
 * join. After the login, or a code scanned, it is the step after [before]. What it starts runs on
 * [scope], the app's, so it finishes when the form is gone.
 */
class SyncPasswordForm(
    private val sync: SyncModel,
    private val scope: CoroutineScope,
    private val step: PasswordStep,
    override val before: OpenForm? = null,
) : OpenForm() {
    enum class Field { PASSWORD, REPEATED }

    val purpose = step.purpose

    /** It takes a new password, typed twice. */
    val isNew = purpose is PasswordStep.Purpose.Create || purpose is PasswordStep.Purpose.Change

    var password by mutableStateOf("")
    var repeated by mutableStateOf("")

    /** Both are shown, or neither. */
    val showing = mutableStateOf(false)

    /** Why the sync could not be joined with this password: said with it, until another is typed. */
    private var refused by mutableStateOf<Pair<String, String>?>(null)

    val checks = FormChecks(
        if (isNew) Field.entries else listOf(Field.PASSWORD),
        { (if (it == Field.PASSWORD) password else repeated).isEmpty() },
        ::problem,
    )

    override val changed: Boolean
        get() = password.isNotEmpty() || repeated.isNotEmpty()

    private fun problem(field: Field): String? {
        refused?.let { (with, reason) -> if (field == Field.PASSWORD && with == password) return reason }
        val problem = if (isNew) {
            // Of the first, whatever the second is so far.
            checkNewSyncPassword(password, if (field == Field.PASSWORD) password else repeated)
        } else {
            checkSyncPassword(password)
        } ?: return null
        val of = if (problem == PasswordProblem.MISMATCH) Field.REPEATED else Field.PASSWORD
        return if (of == field) Describe.password(problem) else null
    }

    fun random() {
        val generated = randomSyncPassword()
        password = generated
        repeated = generated
        showing.value = true
    }

    fun commit(slot: FormSlot) {
        if (!checks.pass()) {
            return
        }
        val password = password
        val title = Words.get(
            when (purpose) {
                PasswordStep.Purpose.Create -> R.string.password_failed_create
                is PasswordStep.Purpose.Join, is PasswordStep.Purpose.Code -> R.string.password_failed_join
                PasswordStep.Purpose.Change -> R.string.password_failed_change
            },
        )
        attempt(scope, title, Describe::sync) {
            try {
                when (purpose) {
                    PasswordStep.Purpose.Create -> sync.create(step.location ?: return@attempt, step.login, password)
                    is PasswordStep.Purpose.Join -> sync.join(
                        step.location ?: return@attempt,
                        step.login,
                        password,
                        fresh = purpose.reason != JoinReason.NEW_PASSWORD,
                    )
                    is PasswordStep.Purpose.Code -> sync.join(purpose.code, password)
                    PasswordStep.Purpose.Change -> sync.changePassword(password)
                }
                slot.close(this)
            } catch (e: SyncFailure) {
                if (e !is SyncFailure.WrongPassword && e !is SyncFailure.SetupCodeWrongPassword) {
                    throw e
                }
                // Said at the field, not over the page.
                refused = password to Describe.sync(e)
                checks.pass()
            }
        }
    }
}

/** 扫描二维码: a setup code in front of the camera, then only the sync password. */
class SyncScanForm(private val sync: SyncModel, private val scope: CoroutineScope) : OpenForm() {
    /** Why what was pasted cannot be joined with. */
    var problem by mutableStateOf<String?>(null)

    override val changed: Boolean
        get() = false

    /**
     * A code to join with, once it is one that can be. One [scanned] that is not a setup code is not
     * a word; one that is but cannot be used, cut short or from a newer ShellRS, says why, as
     * anything pasted does.
     */
    fun use(slot: FormSlot, text: String, scanned: Boolean) {
        if (slot.form !== this || (scanned && !isSyncSetupCode(text))) {
            return
        }
        problem = codeProblem(text)
        if (problem == null) {
            slot.step(SyncPasswordForm(sync, scope, PasswordStep(PasswordStep.Purpose.Code(text), null, null), before = this))
        }
    }
}

/** Why [text] is no setup code to join with; null for one that is. */
fun codeProblem(text: String): String? = try {
    checkSyncSetupCode(text)
    null
} catch (e: Exception) {
    Describe.sync(e)
}

/**
 * 同步配置码: this sync's setup code, made once for the page. Not a data class, nor what it holds:
 * the code is the login to one who knows the password, and is printed nowhere.
 */
class SyncCodeForm(private val sync: SyncModel, private val scope: CoroutineScope) : OpenForm() {
    /** null while it is being made, and where it could not be. */
    var code by mutableStateOf<String?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    private var making: Job? = null

    init {
        make()
    }

    override val changed: Boolean
        get() = false

    /** The place is read once for it. */
    fun make() {
        problem = null
        making = scope.launch {
            try {
                code = sync.setupCode()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = Describe.sync(e)
            }
        }
    }

    override fun end() {
        making?.cancel()
        code = null
    }
}
