package com.shellrs.android.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.shellrs.android.ads.GoogleAdsService
import com.shellrs.android.describe.Describe
import com.shellrs.android.files.DownloadsProvider
import com.shellrs.android.files.FileFolders
import com.shellrs.android.sync.SyncWorker
import com.shellrs.core.Core
import com.shellrs.core.CoreConfig
import com.shellrs.core.Tls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference

/** The core, or why it would not open. */
sealed interface Launch {
    data object Opening : Launch

    class Ready(val model: AppModel) : Launch

    class Failed(val reason: String) : Launch
}

/**
 * The app's one core: a data folder takes one at a time, so it lives here rather than in an
 * activity, which the system may make again.
 */
class ShellRSApplication : Application() {
    val scope = MainScope()
    lateinit var settings: PrefsSettings
        private set

    var launch by mutableStateOf<Launch>(Launch.Opening)
        private set

    /** The model, once the core is open. */
    val model: AppModel?
        get() = (launch as? Launch.Ready)?.model

    /** The activity in front, for what must show over it: the ads' consent form. */
    private var front: WeakReference<Activity>? = null

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(FrontActivity())
        Words.source = ResourceWords(resources)
        settings = PrefsSettings(this)
        Tls.setUp(this)
        scope.launch {
            val opened = withContext(Dispatchers.IO) {
                LocalFolders.files(this@ShellRSApplication).clearLeftovers()
                runCatching { Core(config(), AppKeychain(this@ShellRSApplication)) }
            }
            launch = opened.fold(
                onSuccess = { core -> Launch.Ready(model(core).also(::started)) },
                onFailure = { Launch.Failed(Describe.core(it)) },
            )
        }
    }

    /** Follows which activity is started, and so can show a form over it. */
    private inner class FrontActivity : ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            front = WeakReference(activity)
        }

        override fun onActivityStopped(activity: Activity) {
            if (front?.get() === activity) {
                front = null
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

        override fun onActivityResumed(activity: Activity) {}

        override fun onActivityPaused(activity: Activity) {}

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

        override fun onActivityDestroyed(activity: Activity) {}
    }

    private fun model(core: Core) = AppModel(
        core, settings, scope, LocalFolders.files(this), deviceName(),
        adsService = GoogleAdsService.of(this) { front?.get() },
        // A terminal connected keeps the app running already.
        holdForSync = { if (model?.liveSessions == 0) SyncWorker.hold(this) },
    )

    private fun config() = CoreConfig(
        dataDir = LocalFolders.data(this).path,
        deviceName = deviceName(),
        platform = "android",
        appVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "0",
    )

    /** The name the user gave the device, as other devices list it in sync. */
    private fun deviceName(): String =
        Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    private fun started(model: AppModel) {
        model.updates = AppUpdates.of(this, model)
        Keepalive(this, model, scope)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = model.cameForward()

            override fun onStop(owner: LifecycleOwner) = model.wentToBackground()
        })
        // Another network the connections may not have survived, as the core's README asks.
        val connectivity = getSystemService(ConnectivityManager::class.java)
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            private var last: Network? = null

            override fun onAvailable(network: Network) {
                val changed = last != null && last != network
                last = network
                if (changed) {
                    scope.launch { model.checkAlive() }
                }
            }
        })
    }
}

/** Where the app keeps what it has on the device. */
object LocalFolders {
    /** The core's data: the database, private keys, known hosts and sync state. */
    fun data(context: Context) = File(context.filesDir, "ShellRS")

    /**
     * What the user downloads, which [DownloadsProvider] shows in the system's Files app, and the
     * copies of what is being uploaded, made when picked.
     */
    fun files(context: Context) = FileFolders(File(context.filesDir, "Downloads"), File(context.cacheDir, "Uploads"))
}

/** The settings in the app's own preferences. */
class PrefsSettings(context: Context) : LocalSettings {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override var fontSize: Float
        get() = preferences.getFloat("terminalFontSize", 0f)
        set(value) = preferences.edit { putFloat("terminalFontSize", value) }

    override var askedForNotifications: Boolean
        get() = preferences.getBoolean("askedForNotifications", false)
        set(value) = preferences.edit { putBoolean("askedForNotifications", value) }

    override var showHidden: Boolean
        get() = preferences.getBoolean("filesShowHidden", false)
        set(value) = preferences.edit { putBoolean("filesShowHidden", value) }

    // A copy: the set the preferences give must not be changed.
    override var statusHosts: Set<String>
        get() = preferences.getStringSet("statusHosts", null)?.toSet() ?: emptySet()
        set(value) = preferences.edit { putStringSet("statusHosts", value.toSet()) }

    override var statusShowsLoad: Boolean
        get() = preferences.getBoolean("statusShowsLoad", false)
        set(value) = preferences.edit { putBoolean("statusShowsLoad", value) }

    override var statusShowsSwap: Boolean
        get() = preferences.getBoolean("statusShowsSwap", false)
        set(value) = preferences.edit { putBoolean("statusShowsSwap", value) }

    override var statusShowsDiskBusy: Boolean
        get() = preferences.getBoolean("statusShowsDiskBusy", false)
        set(value) = preferences.edit { putBoolean("statusShowsDiskBusy", value) }

    override var assistantEnabled: Boolean
        get() = preferences.getBoolean("assistantEnabled", false)
        set(value) = preferences.edit { putBoolean("assistantEnabled", value) }

    override var assistantProvider: String?
        get() = preferences.getString("assistantProvider", null)
        set(value) = preferences.edit { putString("assistantProvider", value) }

    override var assistantModel: String?
        get() = preferences.getString("assistantModel", null)
        set(value) = preferences.edit { putString("assistantModel", value) }

    override var assistantApproval: String?
        get() = preferences.getString("assistantApproval", null)
        set(value) = preferences.edit { putString("assistantApproval", value) }

    // The keys in their order, as one string: a set of strings has none.
    override var sideToolOrder: List<String>
        get() = preferences.getString("sideToolOrder", null)?.split(',')?.filter { it.isNotEmpty() } ?: emptyList()
        set(value) = preferences.edit { putString("sideToolOrder", value.joinToString(",")) }

    override var hiddenSideTools: Set<String>
        get() = preferences.getStringSet("hiddenSideTools", null)?.toSet() ?: emptySet()
        set(value) = preferences.edit { putStringSet("hiddenSideTools", value.toSet()) }
}
