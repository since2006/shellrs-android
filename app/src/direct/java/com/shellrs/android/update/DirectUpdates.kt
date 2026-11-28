package com.shellrs.android.update

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.shellrs.android.BuildConfig
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.AppUpdates
import com.shellrs.android.app.ShellRSApplication
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Format
import com.shellrs.core.UpdateChannel
import com.shellrs.core.androidUpdateManifestUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

/** Where a person downloads ShellRS by hand: the website's page, never an address the manifest gives. */
private const val DOWNLOAD_PAGE = "https://shellrs.com/download"

/**
 * The copy from shellrs.com updating itself: the [Updater], wired to Android (the JDK's HTTP, the
 * system's package installer, this device's preferences), and what the settings and a notice show.
 */
class DirectUpdates(private val app: Application, private val model: AppModel) : AppUpdates {
    /** A beta (its version has a pre-release) follows the beta channel, as the desktop's does. */
    private val channel = if (BuildConfig.UPDATE_CHANNEL == "beta") UpdateChannel.BETA else UpdateChannel.STABLE

    private val installer = SessionInstaller(app, model.scope, byIntent = opensPackage()) { failure -> updater.installEnded(failure) }

    val updater: Updater = Updater(
        feed = HttpFeed("ShellRS/${BuildConfig.VERSION_NAME} (android; ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"})"),
        installer = installer,
        settings = PrefsUpdateSettings(app),
        scope = model.scope,
        folder = File(app.cacheDir, "Updates"),
        version = BuildConfig.VERSION_NAME,
        // A debug build may be pointed at a server of its own, and trust its key.
        manifestUrl = BuildConfig.UPDATE_URL.ifEmpty { androidUpdateManifestUrl(channel) },
        extraKeys = listOfNotNull(BuildConfig.UPDATE_TEST_KEY.ifEmpty { null }),
        channel = channel,
    )

    /** The system's 安装 confirmation, which the installer hands back to show. */
    private var confirmation by mutableStateOf<Intent?>(null)

    override val attention: Boolean
        get() = updater.attention

    override fun cameForward() = updater.cameForward()

    /** From [InstallReceiver]: the system wants the user to confirm. */
    fun confirm(intent: Intent?) {
        if (intent == null) {
            updater.installEnded(Words.get(R.string.update_failure_install, "no confirmation"))
        } else {
            confirmation = intent
        }
    }

    @Composable
    override fun SettingsItem() {
        val context = LocalContext.current
        val state = updater.state
        // Back from the system's settings, where installing may have just been allowed.
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            val ready = updater.state as? Updater.State.Ready
            if (ready?.needsPermission == true && installer.canInstall()) {
                updater.install()
            }
        }
        val busy = state is Updater.State.Checking || state is Updater.State.Downloading || state is Updater.State.Installing
        ListItem(
            headlineContent = { Text(stringResource(R.string.update_check)) },
            supportingContent = { Status(state) },
            trailingContent = {
                when {
                    state is Updater.State.Checking || state is Updater.State.Installing ->
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    updater.attention -> Badge()
                }
            },
            modifier = Modifier.clickable(enabled = !busy) {
                when (state) {
                    is Updater.State.Available -> updater.update()
                    is Updater.State.Failed -> if (state.release != null) updater.update() else updater.check()
                    is Updater.State.Ready ->
                        if (state.needsPermission) openInstallSettings(context) else updater.install()
                    is Updater.State.Manual -> open(context, DOWNLOAD_PAGE)
                    else -> updater.check()
                }
            },
        )
    }

    @Composable
    private fun Status(state: Updater.State) {
        when (state) {
            Updater.State.Idle -> Text(stringResource(R.string.settings_version) + " " + BuildConfig.VERSION_NAME)
            Updater.State.Checking -> Text(stringResource(R.string.update_checking))
            is Updater.State.UpToDate -> Text(
                stringResource(R.string.update_up_to_date_at, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(state.at))),
            )
            is Updater.State.Available -> Text(stringResource(R.string.update_available, state.release.version))
            is Updater.State.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val total = state.release.asset.size
                Text(stringResource(R.string.update_downloading, Format.size(state.done.toULong()), Format.size(total)))
                LinearProgressIndicator(
                    progress = { if (total == 0uL) 0f else (state.done.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is Updater.State.Ready -> Text(
                if (state.needsPermission) {
                    stringResource(R.string.update_needs_permission)
                } else {
                    stringResource(R.string.update_ready, state.release.version)
                },
            )
            is Updater.State.Installing -> Text(stringResource(R.string.update_installing))
            is Updater.State.Manual -> Text(stringResource(R.string.update_manual, state.version))
            is Updater.State.Failed -> Text(stringResource(R.string.update_failed, state.reason), color = MaterialTheme.colorScheme.error)
        }
    }

    @Composable
    override fun Notice() {
        val context = LocalContext.current
        confirmation?.let { intent ->
            LaunchedEffect(intent) {
                confirmation = null
                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { updater.installEnded(Words.get(R.string.update_failure_install, it.message ?: "")) }
            }
        }
        // Not over a terminal being typed in: the dot on the settings waits, and this comes once it is put away.
        if (model.terminalShown) {
            return
        }
        when (val notice = updater.notice) {
            is Updater.Notice.Update -> AlertDialog(
                onDismissRequest = updater::dismiss,
                title = { Text(stringResource(R.string.update_notice_title, notice.release.version)) },
                // What changed is the website's changelog, as the desktop's dialog opens it: not here.
                text = model.liveSessions.takeIf { it > 0 }?.let { terminals ->
                    {
                        Text(
                            pluralStringResource(R.plurals.update_notice_terminals, terminals, terminals),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                },
                confirmButton = { TextButton(onClick = updater::update) { Text(stringResource(R.string.update_now)) } },
                dismissButton = {
                    Row {
                        val changelog = stringResource(R.string.update_changelog_url)
                        TextButton(onClick = { open(context, changelog) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.update_whats_new))
                        }
                        TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.update_later)) }
                    }
                },
            )
            is Updater.Notice.Manual -> AlertDialog(
                onDismissRequest = updater::dismiss,
                title = { Text(stringResource(R.string.update_notice_title, notice.version)) },
                text = { Text(stringResource(R.string.update_notice_manual)) },
                confirmButton = {
                    TextButton(onClick = {
                        updater.dismiss()
                        open(context, DOWNLOAD_PAGE)
                    }) { Text(stringResource(R.string.update_open_website)) }
                },
                dismissButton = { TextButton(onClick = updater::dismiss) { Text(stringResource(R.string.update_later)) } },
            )
            null -> Unit
        }
    }
}

private fun open(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** This app's page in the system's settings where installing apps is allowed. */
private fun openInstallSettings(context: Context) {
    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/**
 * Whether updates are opened in the system's installer rather than installed in a session. Xiaomi's
 * MIUI and HyperOS abort a session another app commits (STATUS_FAILURE_ABORTED, with nothing shown:
 * 安装已取消 at once), unless the user turns MIUI's optimization off; their own installer opens an
 * APK, with its checks. A debug build tries it with -Pshellrs.intentInstaller=true.
 */
private fun opensPackage(): Boolean = BuildConfig.INTENT_INSTALLER || Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

/**
 * The system's package installer: what an APK is, and a session to install it in, which the user
 * confirms; or, [byIntent], the package opened in the installer, which tells nothing back.
 */
private class SessionInstaller(
    private val context: Context,
    private val scope: CoroutineScope,
    private val byIntent: Boolean,
    private val ended: (String?) -> Unit,
) : ApkInstaller {
    override val reportsOutcome: Boolean
        get() = !byIntent

    override val installed: ApkIdentity by lazy {
        identity(installedInfo(), lineage = false) ?: ApkIdentity(context.packageName, 0, emptySet())
    }

    override fun identify(file: File): ApkIdentity? = identity(archiveInfo(file), lineage = true)

    override fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun install(file: File) {
        if (byIntent) {
            open(file)
            return
        }
        // Some 30 MB into the session: not on the main thread.
        scope.launch(Dispatchers.IO) {
            try {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setSize(file.length())
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("ShellRS.apk", 0, file.length()).use { output ->
                        file.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                    val intent = Intent(context, InstallReceiver::class.java).setPackage(context.packageName)
                    // The installer adds its status to the intent: mutable, as it is explicit.
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                    session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { ended(Words.get(R.string.update_failure_install, e.message ?: e.javaClass.simpleName)) }
            }
        }
    }

    /** The package opened in the system's installer, through this app's provider of its updates. */
    private fun open(file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            ended(Words.get(R.string.update_failure_install, e.message ?: e.javaClass.simpleName))
        }
    }

    @Suppress("DEPRECATION")
    private fun installedInfo(): PackageInfo? = runCatching {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        context.packageManager.getPackageInfo(context.packageName, flags)
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun archiveInfo(file: File): PackageInfo? = runCatching {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        context.packageManager.getPackageArchiveInfo(file.path, flags)
    }.getOrNull()

    /** [info] as an identity: an APK's whole signing lineage, or the installed app's current signers. */
    @Suppress("DEPRECATION")
    private fun identity(info: PackageInfo?, lineage: Boolean): ApkIdentity? {
        info ?: return null
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return null
            when {
                signing.hasMultipleSigners() -> signing.apkContentsSigners
                lineage -> signing.signingCertificateHistory
                else -> signing.signingCertificateHistory?.takeLast(1)?.toTypedArray()
            }
        } else {
            info.signatures
        } ?: return null
        val digest = { bytes: ByteArray -> MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } }
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        return ApkIdentity(info.packageName, versionCode, signatures.map { digest(it.toByteArray()) }.toSet())
    }
}

/** What the package installer says of a session: confirm, done or failed. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = (context.applicationContext as? ShellRSApplication)?.model?.updates as? DirectUpdates ?: return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                updates.confirm(confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> updates.updater.installEnded(null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> updates.updater.installEnded(Words.get(R.string.update_failure_cancelled))
            else -> updates.updater.installEnded(
                Words.get(R.string.update_failure_install, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: status.toString()),
            )
        }
    }
}

/** What the updater keeps, in this device's preferences: never synced. */
private class PrefsUpdateSettings(context: Context) : UpdateSettings {
    private val preferences = context.getSharedPreferences("update", Context.MODE_PRIVATE)

    override var draw: Double
        get() = preferences.getString("draw", null)?.toDoubleOrNull() ?: Double.NaN
        set(value) = preferences.edit { putString("draw", value.toString()) }

    override var lastCheck: Long
        get() = preferences.getLong("lastCheck", 0)
        set(value) = preferences.edit { putLong("lastCheck", value) }

    override var dismissed: String?
        get() = preferences.getString("dismissed", null)
        set(value) = preferences.edit { putString("dismissed", value) }
}
