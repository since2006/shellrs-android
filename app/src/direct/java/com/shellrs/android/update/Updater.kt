package com.shellrs.android.update

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.core.UpdateChannel
import com.shellrs.core.UpdateFailure
import com.shellrs.core.UpdateOffer
import com.shellrs.core.UpdatePackage
import com.shellrs.core.UpdateRelease
import com.shellrs.core.checkAndroidUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** Where the updates come from: the manifest, and the package's bytes. */
interface UpdateFeed {
    /** The bytes at [url]. */
    suspend fun fetch(url: String): ByteArray

    /** [url]'s bytes into [file], [progress] told the bytes so far on the caller's thread. */
    suspend fun download(url: String, file: File, progress: suspend (Long) -> Unit)
}

/** An APK as Android sees it: whose it is, which version, signed by what. */
data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    /** The SHA-256 of each signing certificate, lowercase hex: an APK's lineage, the installed app's current signers. */
    val certificates: Set<String>,
)

/** Android's side of installing. */
interface ApkInstaller {
    /** This app, as installed. */
    val installed: ApkIdentity

    /** What [file] is, or `null` where it is not an APK. */
    fun identify(file: File): ApkIdentity?

    /** Whether the user lets this app install packages. */
    fun canInstall(): Boolean

    /**
     * Whether the outcome comes back, to [Updater.installEnded]: a package installer session's does.
     * Opening the package in the system's installer, as on Xiaomi's phones, tells nothing.
     */
    val reportsOutcome: Boolean
        get() = true

    /** Hands [file] to the system, which asks the user; the outcome comes to [Updater.installEnded] where it [reportsOutcome]. */
    fun install(file: File)
}

/** What the updater keeps between launches, on this device only. */
interface UpdateSettings {
    /** The device's number for staged rollouts, in 0..1; NaN until drawn. */
    var draw: Double

    /** When the manifest was last read, in milliseconds. */
    var lastCheck: Long

    /** The version the user said 以后 to: not asked about again. */
    var dismissed: String?
}

/**
 * The copy from shellrs.com updating itself, as the desktop does: the signed manifest from
 * dl.shellrs.com, which the core checks ([checkAndroidUpdate]), then the APK it names, checked by
 * its size and SHA-256 and by being this app's, newer and signed by the same key, then Android's
 * installer, which asks the user. It looks when the app comes forward, every few hours; downloads
 * only when the user says so, never 30 MB unasked on a phone's data.
 *
 * Its state changes on [scope]'s thread, the main one in the app.
 */
class Updater(
    private val feed: UpdateFeed,
    private val installer: ApkInstaller,
    private val settings: UpdateSettings,
    private val scope: CoroutineScope,
    /** Where the packages come down to, emptied of what is no longer newer. */
    private val folder: File,
    /** This copy's version, `BuildConfig.VERSION_NAME`. */
    private val version: String,
    private val manifestUrl: String,
    private val channel: UpdateChannel = UpdateChannel.STABLE,
    /** Trusted besides the built-in keys: a debug build's, for a server of its own. */
    private val extraKeys: List<String> = emptyList(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    sealed interface State {
        data object Idle : State

        data object Checking : State

        data class UpToDate(val at: Long) : State

        data class Available(val release: UpdateRelease) : State

        data class Downloading(val release: UpdateRelease, val done: Long) : State

        /** Down and checked; [needsPermission] until the user lets this app install packages. */
        data class Ready(val release: UpdateRelease, val file: File, val needsPermission: Boolean = false) : State

        data class Installing(val release: UpdateRelease) : State

        /** A newer version this copy cannot install itself. */
        data class Manual(val version: String) : State

        /** Why the last step failed; with [release], downloading or installing it can be tried again. */
        data class Failed(val reason: String, val release: UpdateRelease? = null) : State
    }

    /** What a newer version found says to the user, once. */
    sealed interface Notice {
        data class Update(val release: UpdateRelease) : Notice

        data class Manual(val version: String) : Notice
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    var notice by mutableStateOf<Notice?>(null)
        private set

    /** How long between looks when the app comes forward. */
    var interval: Duration = 6.hours

    init {
        folder.mkdirs()
        clearOld()
    }

    /** Whether something waits for the user: a newer version to install, or one to download by hand. */
    val attention: Boolean
        get() = when (state) {
            is State.Available, is State.Ready, is State.Manual -> true
            else -> false
        }

    private val busy: Boolean
        get() = state is State.Checking || state is State.Downloading || state is State.Installing

    /** The app came forward: look again if it has been a while. */
    fun cameForward() {
        if (!busy && now() - settings.lastCheck >= interval.inWholeMilliseconds) {
            check()
        }
    }

    /** Reads the manifest and says what it offers. */
    fun check() {
        if (busy) {
            return
        }
        state = State.Checking
        scope.launch {
            try {
                val bytes = feed.fetch(manifestUrl)
                val offer = withContext(Dispatchers.Default) {
                    checkAndroidUpdate(bytes, channel, version, draw(), extraKeys)
                }
                settings.lastCheck = now()
                when (offer) {
                    UpdateOffer.UpToDate -> state = State.UpToDate(now())
                    is UpdateOffer.Update -> {
                        val release = offer.release
                        val file = packageFile(release)
                        state = if (withContext(Dispatchers.IO) { matches(file, release.asset) }) {
                            State.Ready(release, file)
                        } else {
                            State.Available(release)
                        }
                        if (release.version != settings.dismissed) {
                            notice = Notice.Update(release)
                        }
                    }
                    is UpdateOffer.Manual -> {
                        state = State.Manual(offer.version)
                        if (offer.version != settings.dismissed) {
                            notice = Notice.Manual(offer.version)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateFailure) {
                state = State.Failed(describe(e))
            } catch (e: IOException) {
                state = State.Failed(network(e))
            }
        }
    }

    /** The user said 以后: not asked about this version again, though the settings still show it. */
    fun dismiss() {
        when (val shown = notice) {
            is Notice.Update -> settings.dismissed = shown.release.version
            is Notice.Manual -> settings.dismissed = shown.version
            null -> Unit
        }
        notice = null
    }

    /** Downloads the version offered, from its mirrors in turn, checks it, and installs it. */
    fun update() {
        val release = when (val now = state) {
            is State.Available -> now.release
            is State.Failed -> now.release ?: return
            is State.Ready -> return install()
            else -> return
        }
        notice = null
        scope.launch {
            val file = packageFile(release)
            if (!withContext(Dispatchers.IO) { matches(file, release.asset) }) {
                val part = File(folder, file.name + ".part")
                state = State.Downloading(release, 0)
                var failure: IOException? = null
                for (url in release.asset.urls) {
                    try {
                        withContext(Dispatchers.IO) { part.delete() }
                        feed.download(url, part) { done -> state = State.Downloading(release, done) }
                        failure = null
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        failure = e
                    }
                }
                if (failure != null) {
                    state = State.Failed(network(failure), release)
                    return@launch
                }
                val whole = withContext(Dispatchers.IO) { matches(part, release.asset) && part.renameTo(file) }
                if (!whole) {
                    withContext(Dispatchers.IO) { part.delete() }
                    state = State.Failed(Words.get(R.string.update_failure_corrupt), release)
                    return@launch
                }
            }
            state = State.Ready(release, file)
            install()
        }
    }

    /** Hands the package down to Android's installer, once it is this app's, newer and signed by the same key. */
    fun install() {
        val ready = state as? State.Ready ?: return
        val identity = installer.identify(ready.file)
        val ours = installer.installed
        // Signed by this app's key (a rotated key's lineage still holds it), as Android requires anyway.
        if (identity == null || identity.packageName != ours.packageName || !identity.certificates.containsAll(ours.certificates) ||
            identity.versionCode <= ours.versionCode
        ) {
            ready.file.delete()
            state = State.Failed(Words.get(R.string.update_failure_not_ours), ready.release)
            return
        }
        if (!installer.canInstall()) {
            state = ready.copy(needsPermission = true)
            return
        }
        if (!installer.reportsOutcome) {
            // Nothing comes back: still 已下载, to tap again where the user cancelled; installed, the app is replaced.
            state = ready.copy(needsPermission = false)
            installer.install(ready.file)
            return
        }
        state = State.Installing(ready.release)
        installer.install(ready.file)
    }

    /** What Android's installer said: [failure] `null` when it finished (and the app is replaced). */
    fun installEnded(failure: String?) {
        val installing = state as? State.Installing ?: return
        state = if (failure == null) State.Idle else State.Failed(failure, installing.release)
    }

    private fun packageFile(release: UpdateRelease) = File(folder, "ShellRS-${release.version}.apk")

    /** The device's own number for staged rollouts, drawn once and kept. */
    private fun draw(): Double {
        val drawn = settings.draw
        if (drawn in 0.0..1.0) {
            return drawn
        }
        return Random.nextDouble().also { settings.draw = it }
    }

    /** Leaves only packages newer than this copy: what is installed or older is no use. */
    private fun clearOld() {
        val current = version.parts()
        folder.listFiles()?.forEach { file ->
            val packaged = file.name.removePrefix("ShellRS-").removeSuffix(".apk")
            if (file.name.endsWith(".part") || !file.name.startsWith("ShellRS-") || !newer(packaged.parts(), current)) {
                file.delete()
            }
        }
    }

    companion object {
        /** Whether [file] is the package [asset] describes: its size and SHA-256. */
        fun matches(file: File, asset: UpdatePackage): Boolean {
            if (!file.isFile || file.length().toULong() != asset.size) {
                return false
            }
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) {
                        break
                    }
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }.equals(asset.sha256.trim(), ignoreCase = true)
        }

        private fun String.parts(): List<Int> = substringBefore('-').split('.').map { it.toIntOrNull() ?: -1 }

        private fun newer(version: List<Int>, than: List<Int>): Boolean {
            for (index in 0 until maxOf(version.size, than.size)) {
                val a = version.getOrElse(index) { 0 }
                val b = than.getOrElse(index) { 0 }
                if (a != b) {
                    return a > b
                }
            }
            return false
        }

        fun describe(failure: UpdateFailure): String = when (failure) {
            is UpdateFailure.BadSignature -> Words.get(R.string.update_failure_signature)
            is UpdateFailure.BadManifest -> Words.get(R.string.update_failure_manifest, failure.detail)
            is UpdateFailure.BadVersion -> Words.get(R.string.update_failure_manifest, failure.version)
        }

        fun network(error: IOException): String =
            Words.get(R.string.update_failure_network, error.message ?: error.javaClass.simpleName)
    }
}
