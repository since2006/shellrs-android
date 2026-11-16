package com.shellrs.android.sync

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.shellrs.android.R
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.FormSection
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.sync
import com.shellrs.core.checkSyncSetupCode
import com.shellrs.core.isSyncSetupCode
import kotlinx.coroutines.CoroutineScope

/** Whether the camera may be used: not asked yet (or being asked), allowed, refused. */
private enum class CameraAccess { ASKING, ALLOWED, REFUSED }

/**
 * 用配置码加入同步: a setup code scanned or pasted, then only the sync password. A QR code that is
 * not a setup code is not even mentioned; one that is but cannot be used (cut short, from a newer
 * ShellRS) says why under the paste button, as anything pasted does. The camera ends with the page,
 * or once the code is in. As iOS's `SyncCodeScanView`.
 */
@Composable
fun SyncCodeScan(sync: SyncModel, scope: CoroutineScope, close: () -> Unit) {
    val context = LocalContext.current
    var next by remember { mutableStateOf<PasswordStep?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val camera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var access by remember { mutableStateOf(if (allowed(context)) CameraAccess.ALLOWED else CameraAccess.ASKING) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        access = if (granted) CameraAccess.ALLOWED else CameraAccess.REFUSED
    }
    LaunchedEffect(Unit) {
        if (camera && access == CameraAccess.ASKING) {
            ask.launch(Manifest.permission.CAMERA)
        }
    }
    // Back from the system's settings, where it may have been allowed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (access == CameraAccess.REFUSED && allowed(context)) {
            access = CameraAccess.ALLOWED
        }
    }

    /** A code to join with, once it is one that can be: [scanned], anything else is not a word. */
    fun use(text: String, scanned: Boolean) {
        if (scanned && !isSyncSetupCode(text)) {
            return
        }
        try {
            checkSyncSetupCode(text)
        } catch (e: Exception) {
            problem = Describe.sync(e)
            return
        }
        problem = null
        next = PasswordStep(PasswordStep.Purpose.Code(text), null, null)
    }

    FormDialog(stringResource(R.string.sync_code_join_title), confirm = null, onCancel = close) {
        FormSection(stringResource(R.string.sync_code_scan))
        when {
            !camera -> FormNote(stringResource(R.string.sync_code_no_camera))
            access == CameraAccess.REFUSED -> {
                FormNote(stringResource(R.string.sync_code_no_permission))
                TextButton(onClick = { openAppSettings(context) }) { Text(stringResource(R.string.sync_code_open_settings)) }
            }
            else -> {
                val viewfinder = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                if (access == CameraAccess.ALLOWED && next == null) {
                    CodeScanner(viewfinder) { use(it, scanned = true) }
                } else {
                    Box(viewfinder, contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
                FormNote(stringResource(R.string.sync_code_scan_note))
            }
        }
        FormSection(stringResource(R.string.sync_code_paste_title))
        OutlinedButton(onClick = { clipboardText(context)?.let { use(it, scanned = false) } }) {
            Icon(Icons.Outlined.ContentPaste, contentDescription = null, Modifier.size(18.dp))
            Text(stringResource(R.string.sync_code_paste), Modifier.padding(start = 8.dp))
        }
        problem?.let { FormNote(it, error = true) }
        FormNote(stringResource(R.string.sync_code_paste_note))
    }
    next?.let { step ->
        SyncPasswordForm(sync, scope, step, back = { next = null }, close = close)
    }
}

private fun allowed(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** This app's page in the system's settings, where the camera can be allowed. */
private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    runCatching { context.startActivity(intent) }
}

/** The clipboard's text: Android 12 on says it was pasted. */
private fun clipboardText(context: Context): String? {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    return clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
}
