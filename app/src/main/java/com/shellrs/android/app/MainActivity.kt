package com.shellrs.android.app

import android.os.Build
import android.os.Bundle
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R

/**
 * The one window. It is not made again when the device turns, its size changes or the system's
 * language or appearance changes: the screens follow those themselves, and a terminal's view
 * stays where it is.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        noContrastBar(window)
        super.onCreate(savedInstanceState)
        val app = application as ShellRSApplication
        setContent {
            ShellRSTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    when (val launch = app.launch) {
                        Launch.Opening -> Box(Modifier.fillMaxSize())
                        is Launch.Ready -> RootScreen(launch.model, app.settings)
                        is Launch.Failed -> LaunchFailed(launch.reason)
                    }
                }
            }
        }
    }
}

/**
 * No bar of the system's own behind the navigation. Asked to keep its buttons readable, some systems
 * (MIUI under gesture navigation) draw a white one there, below the tab bar. The screens draw their
 * own colour there instead and pick its icons: the tab bar, a form's surface, the terminal's black.
 */
fun noContrastBar(window: Window) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
    }
}

/** The system's colors, the wallpaper's where there are any. */
@Composable
fun ShellRSTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** The data folder would not open: nothing else can work. */
@Composable
private fun LaunchFailed(reason: String) {
    EmptyState(Icons.Default.Warning, stringResource(R.string.launch_failed), body = reason)
}
