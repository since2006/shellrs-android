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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.shellrs.android.app.FormPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Hint
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Wheel
import kotlinx.coroutines.launch

/** Whether the camera may be used: not asked yet (or being asked), allowed, refused. */
private enum class CameraAccess { ASKING, ALLOWED, REFUSED }

/** 扫描二维码: the camera, which ends with the page or once the code is in; or a code pasted, for want of one. */
@Composable
internal fun SyncScanPage(slot: FormSlot, form: SyncScanForm, place: FormPlace) {
    val context = LocalContext.current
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
    FormPage(slot, form, place, stringResource(R.string.sync_code_scan)) {
        FormSection {
            when {
                !camera -> Notice(stringResource(R.string.sync_code_no_camera), NoticeKind.WARN)
                access == CameraAccess.REFUSED -> {
                    Notice(stringResource(R.string.sync_code_no_permission), NoticeKind.WARN)
                    ActionButton(stringResource(R.string.sync_code_open_settings), { openAppSettings(context) }, Modifier.fillMaxWidth(), ButtonKind.SECONDARY)
                }
                else -> {
                    val shape = RoundedCornerShape(Radius.lg)
                    Box(
                        Modifier.align(Alignment.CenterHorizontally).widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f).clip(shape).background(Color.Black),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (access == CameraAccess.ALLOWED) {
                            CodeScanner(Modifier.fillMaxSize()) { form.use(slot, it, scanned = true) }
                        } else {
                            Wheel(color = Color.White)
                        }
                    }
                    Hint(stringResource(R.string.sync_code_scan_note))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
                ActionButton(
                    stringResource(R.string.sync_code_paste),
                    { form.use(slot, clipboardText(context).orEmpty(), scanned = false) },
                    Modifier.fillMaxWidth(),
                    ButtonKind.SECONDARY,
                    Lucide.CLIPBOARD_PASTE,
                )
                form.problem?.let { Notice(it, NoticeKind.BAD) }
            }
        }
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
internal fun clipboardText(context: Context): String? {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    return clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
}
