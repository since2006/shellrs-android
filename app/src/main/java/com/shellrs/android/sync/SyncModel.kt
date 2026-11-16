package com.shellrs.android.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.sync
import com.shellrs.core.Attention
import com.shellrs.core.SyncDevice
import com.shellrs.core.SyncFailure
import com.shellrs.core.SyncLocation
import com.shellrs.core.SyncOutcome
import com.shellrs.core.SyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Sync as the settings show it, and when it runs: when the app starts or comes to the foreground
 * (at most once a minute), a few seconds after the user stops editing, and before the app goes to
 * the background if something changed. Never on a timer. What only the user can settle holds the
 * automatic rounds until they have.
 *
 * Its state changes on [scope]'s thread, the main one in the app.
 */
class SyncModel(
    val service: SyncService,
    /** What the other devices call this one. */
    val deviceName: String,
    private val scope: CoroutineScope,
    /**
     * Keeps the app running in the background until [holding] is false again: the system's say,
     * outside the model, as iOS's background task is.
     */
    private val hold: () -> Unit = {},
) {
    /** How the last round went, as the page says it. A round running is [syncing], beside it. */
    sealed interface Phase {
        data object Off : Phase

        /** On, and no round went through this run. */
        data object Waiting : Phase

        /** When, in milliseconds since 1970. */
        data class Synced(val at: Long) : Phase

        /** In words, errors only show here (as on the desktop). */
        data class Failed(val reason: String) : Phase
    }

    /** null while sync is off. */
    var location by mutableStateOf<SyncLocation?>(null)
        private set

    /** This device's id in sync, once a round has gone through. */
    var deviceId by mutableStateOf<String?>(null)
        private set

    /** The other devices, as the last round found them. */
    var devices by mutableStateOf(emptyList<SyncDevice>())
        private set

    var phase by mutableStateOf<Phase>(Phase.Off)
        private set

    /** What only the user can settle; automatic rounds wait for it. */
    var attention by mutableStateOf<Attention?>(null)
        private set

    /** An attention the user has not been told about yet. */
    var notice by mutableStateOf<Attention?>(null)

    /** The sync page is on screen: it says what [notice] would. */
    var pageShown by mutableStateOf(false)

    /** Someone asked from elsewhere for the page to settle [attention]. */
    var reviewRequested by mutableStateOf(false)

    /** A job other than a round runs: setting up, joining, … */
    var jobRunning by mutableStateOf(false)
        private set

    /** Whether the app is asked to keep running in the background for a round. */
    var holding by mutableStateOf(false)
        private set

    /** How long after the last edit a round runs. */
    var editPause: Duration = 5.seconds

    /** The least time between rounds the foreground brings. */
    var foregroundGap: Duration = 60.seconds

    /** A round asked for while something ran, to run after it. */
    private enum class Again {
        AUTOMATIC,

        /** The user asked: it runs whatever waits for them. */
        ASKED,
    }

    private var round by mutableStateOf<Job?>(null)
    private var again: Again? = null
    private var allowMassDelete = false
    private var acceptRemoved = false
    private var lastRoundAt: TimeMark? = null
    private var pause: Job? = null

    init {
        refresh()
        phase = if (location == null) Phase.Off else Phase.Waiting
    }

    val syncing: Boolean
        get() = round != null

    val busy: Boolean
        get() = round != null || jobRunning

    // When to sync

    /** 立即同步: a round now, whatever waited for the user (it asks again if it still does). */
    fun syncNow() {
        attention = null
        notice = null
        startRound(asked = true)
    }

    /** The app started or came to the foreground: a round, unless one ran just now. */
    fun cameForward() {
        val last = lastRoundAt
        if (last != null && last.elapsedNow() < foregroundGap) {
            return
        }
        syncAutomatically()
    }

    /** The store changed: a round once the user stops editing, if what syncs did. */
    fun storeChanged() {
        if (location == null || !service.status().hasChanges) {
            return
        }
        pause?.cancel()
        pause = scope.launch {
            delay(editPause)
            pause = null
            if (service.status().hasChanges) {
                syncAutomatically()
            }
        }
    }

    /** The app goes to the background: what changed goes out first, the app kept running for it. */
    fun goingToBackground() {
        if (location == null || attention != null || (round == null && !service.status().hasChanges)) {
            return
        }
        if (!holding) {
            holding = true
            hold()
        }
        if (round == null) {
            startRound()
        }
    }

    /**
     * The hold [goingToBackground] asked for has started ([SyncWorker]): it holds while a round
     * runs, or one waits to run after a job. It asks for no hold of its own, being one: each would
     * ask for the next, back to back for as long as the rounds fail and what changed stays. Nor
     * does it run the round again when it has already ended, failed as it may have; only in a
     * process that has run none, the one the system started again for it after stopping the app.
     */
    fun holdStarted() {
        when {
            round != null -> holding = true
            holding -> {}
            lastRoundAt == null && location != null && attention == null && service.status().hasChanges -> {
                holding = true
                startRound()
            }
        }
    }

    /** The user agreed to the deletions the round would make. */
    fun allowMassDeletes() {
        allowMassDelete = true
        syncNow()
    }

    /** The user wants this device back in sync, removed elsewhere as it was. */
    fun rejoin() {
        acceptRemoved = true
        syncNow()
    }

    private fun syncAutomatically() {
        if (attention == null) {
            startRound()
        }
    }

    private fun startRound(asked: Boolean = false) {
        if (busy) {
            if (asked || again == null) {
                again = if (asked) Again.ASKED else Again.AUTOMATIC
            }
            return
        }
        if (location == null) {
            holding = false
            return
        }
        pause?.cancel()
        pause = null
        val allowMassDelete = allowMassDelete
        val acceptRemoved = acceptRemoved
        this.allowMassDelete = false
        this.acceptRemoved = false
        round = scope.launch {
            val outcome = try {
                Result.success(service.syncNow(allowMassDelete, acceptRemoved))
            } catch (e: CancellationException) {
                // The app's scope ended: nothing runs after it, a job waiting on the round neither.
                round = null
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            roundEnded(outcome)
        }
    }

    private fun roundEnded(outcome: Result<SyncOutcome>) {
        round = null
        lastRoundAt = TimeSource.Monotonic.markNow()
        outcome.fold(
            onSuccess = {
                when (it) {
                    is SyncOutcome.Synced -> phase = Phase.Synced(System.currentTimeMillis())
                    // What the last round that went through found still stands.
                    is SyncOutcome.Attention -> if (attention != it.attention) {
                        attention = it.attention
                        notice = if (pageShown) null else it.attention
                    }
                }
            },
            onFailure = {
                when (it) {
                    is SyncFailure.Closed -> {}
                    is SyncFailure.NotSetUp -> phase = Phase.Off
                    else -> phase = Phase.Failed(Describe.sync(it))
                }
            },
        )
        refresh()
        ended()
    }

    /** A round or a job ended: what waited for it runs now. */
    private fun ended() {
        val next = again
        again = null
        when (next) {
            Again.ASKED -> syncNow()
            Again.AUTOMATIC -> syncAutomatically()
            null -> {}
        }
        if (round == null) {
            holding = false
        }
    }

    /** Where sync goes, this device's id and the others, as the core keeps them. */
    private fun refresh() {
        val status = service.status()
        location = status.location
        deviceId = status.deviceId
        devices = status.devices
    }

    // Jobs

    /** Whether sync is set up at [location] already: to join it, or to set it up. */
    suspend fun inspect(location: SyncLocation, login: String?): Boolean = job { service.inspect(location, login) }

    /** 测试连接: write, read and delete a file there, keeping nothing. */
    suspend fun testConnection(location: SyncLocation, login: String?) {
        service.testConnection(location, login)
    }

    /** Set sync up at [location] with a new sync password, then sync. */
    suspend fun create(location: SyncLocation, login: String?, password: String) {
        job { service.create(location, login, password) }
        joined()
    }

    /** Join the sync at [location], then sync. [fresh] forgets what this device synced before: the first time, or sync was reset. */
    suspend fun join(location: SyncLocation, login: String?, password: String, fresh: Boolean) {
        job { service.join(location, login, password, fresh) }
        joined()
    }

    /** Join the sync a setup code is of, with its sync password, then sync: the place and the login come out of the code. */
    suspend fun join(code: String, password: String) {
        job { service.joinWithSetupCode(code, password) }
        joined()
    }

    /**
     * The setup code of this sync, for another device to join with: where sync goes and the login to
     * it, sealed with the sync password. It only reads the place, beside a round as well. Never
     * logged: to one who knows the password, it is the login.
     */
    suspend fun setupCode(): String = service.setupCode()

    /** Sign in anew to where sync goes, then sync. */
    suspend fun changeLogin(location: SyncLocation, login: String) {
        job { service.changeLogin(location, login) }
        joined()
    }

    /** 更换同步密码, the data key with it; then sync. */
    suspend fun changePassword(password: String) {
        job { service.changePassword(password) }
        syncNow()
    }

    suspend fun removeDevice(device: SyncDevice) {
        job { service.removeDevice(device.id) }
        refresh()
    }

    /** 关闭同步: the data here stays; with [deleteFile], this device's file there goes too. */
    suspend fun turnOff(deleteFile: Boolean) {
        job { service.turnOff(deleteFile) }
        pause?.cancel()
        pause = null
        attention = null
        notice = null
        lastRoundAt = null
        refresh()
        phase = Phase.Off
    }

    /** Sync goes somewhere now, or again: a round tells how it stands. */
    private fun joined() {
        refresh()
        phase = Phase.Waiting
        syncNow()
    }

    /** Runs [work] once the round running has ended: the core runs one job at a time. */
    private suspend fun <R> job(work: suspend () -> R): R {
        jobRunning = true
        try {
            while (true) {
                (round ?: break).join()
            }
            return work()
        } finally {
            jobRunning = false
            ended()
        }
    }
}
