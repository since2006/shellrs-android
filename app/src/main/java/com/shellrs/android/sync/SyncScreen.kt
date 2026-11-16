package com.shellrs.android.sync

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.Footer
import com.shellrs.android.app.MenuItem
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SettingsHeader
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.android.describe.attention
import com.shellrs.android.describe.platform
import com.shellrs.android.describe.sync
import com.shellrs.core.Attention
import com.shellrs.core.SyncDevice
import com.shellrs.core.SyncLocation
import kotlinx.coroutines.launch

/** What opens over the page. */
private sealed interface SyncSheet {
    data class SetUp(val kind: RemoteKind) : SyncSheet

    data class SignIn(val location: SyncLocation) : SyncSheet

    class Password(val step: PasswordStep) : SyncSheet

    /** 同步配置码: this sync's, to join another device with. */
    data object ShowCode : SyncSheet

    /** 用配置码加入同步: scanned or pasted, then the sync password. */
    data object JoinWithCode : SyncSheet
}

/** A job that failed, in words. */
private class Trouble(val title: String, val reason: String)

/**
 * 云同步: how to turn it on while it is off; this device, where sync goes, the other devices, the
 * sync password and turning it off while it is on. Errors only show here, as on the desktop.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(model: AppModel, onBack: () -> Unit) {
    val sync = model.sync
    var sheet by remember { mutableStateOf<SyncSheet?>(null) }
    var confirmingRejoin by remember { mutableStateOf(false) }
    var massDelete by remember { mutableStateOf<Attention.MassDelete?>(null) }
    var removing by remember { mutableStateOf<SyncDevice?>(null) }
    var turningOff by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    val removeFailed = stringResource(R.string.sync_remove_failed)
    val turnOffFailed = stringResource(R.string.sync_turn_off_failed)

    /** Settle what sync waits for. */
    fun review() {
        val attention = sync.attention ?: return
        val location = sync.location ?: return
        when (attention) {
            is Attention.NeedsPassword ->
                sheet = SyncSheet.Password(PasswordStep(PasswordStep.Purpose.Join(JoinReason.NEW_PASSWORD), location, null))
            is Attention.VaultReplaced ->
                sheet = SyncSheet.Password(PasswordStep(PasswordStep.Purpose.Join(JoinReason.RESET), location, null))
            is Attention.Removed -> confirmingRejoin = true
            is Attention.MassDelete -> massDelete = attention
            is Attention.LoginRefused -> sheet = SyncSheet.SignIn(location)
        }
    }

    fun remove(device: SyncDevice) {
        model.scope.launch {
            try {
                sync.removeDevice(device)
            } catch (e: Exception) {
                trouble = Trouble(removeFailed, Describe.sync(e))
            }
        }
    }

    fun turnOff(deleteFile: Boolean) {
        model.scope.launch {
            try {
                sync.turnOff(deleteFile)
            } catch (e: Exception) {
                trouble = Trouble(turnOffFailed, Describe.sync(e))
            }
        }
    }

    DisposableEffect(Unit) {
        sync.pageShown = true
        sync.notice = null
        onDispose { sync.pageShown = false }
    }
    LaunchedEffect(sync.reviewRequested) {
        if (sync.reviewRequested) {
            sync.reviewRequested = false
            review()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = { Text(stringResource(R.string.sync_title)) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            val location = sync.location
            if (location == null) {
                SetUp { sheet = SyncSheet.SetUp(it) }
                // A group of its own, not among the ways to set sync up (as the desktop has it).
                HorizontalDivider(Modifier.padding(top = 8.dp))
                SettingsHeader(stringResource(R.string.sync_setup_code))
                OptionRow(
                    stringResource(R.string.sync_code_join),
                    stringResource(R.string.sync_code_join_detail),
                    Icons.Outlined.QrCodeScanner,
                ) { sheet = SyncSheet.JoinWithCode }
            } else {
                ThisDevice(sync, ::review)
                HorizontalDivider()
                Place(sync, location) { sheet = SyncSheet.SignIn(location) }
                HorizontalDivider()
                // Its own group, not with where sync goes (as the desktop has it).
                SettingsHeader(stringResource(R.string.sync_setup_code))
                ActionRow(stringResource(R.string.sync_code_show), enabled = true) { sheet = SyncSheet.ShowCode }
                Footer(stringResource(R.string.sync_code_show_note))
                HorizontalDivider(Modifier.padding(top = 8.dp))
                Others(sync) { removing = it }
                HorizontalDivider()
                SettingsHeader(stringResource(R.string.sync_password))
                ActionRow(stringResource(R.string.sync_change_password), enabled = !sync.jobRunning) {
                    sheet = SyncSheet.Password(PasswordStep(PasswordStep.Purpose.Change, null, null))
                }
                Footer(stringResource(R.string.sync_change_password_note))
                HorizontalDivider(Modifier.padding(top = 8.dp))
                ActionRow(stringResource(R.string.sync_turn_off), enabled = !sync.jobRunning, destructive = true) {
                    turningOff = true
                }
                Footer(stringResource(R.string.sync_turn_off_note))
            }
        }
    }

    val close = { sheet = null }
    when (val shown = sheet) {
        is SyncSheet.SetUp -> SyncLoginDialog(sync, model.scope, shown.kind, null, close)
        is SyncSheet.SignIn -> SyncLoginDialog(sync, model.scope, RemoteKind.of(shown.location), shown.location, close)
        is SyncSheet.Password -> SyncPasswordForm(sync, model.scope, shown.step, back = null, close = close)
        SyncSheet.ShowCode -> SyncCodeShow(sync, close)
        SyncSheet.JoinWithCode -> SyncCodeScan(sync, model.scope, close)
        null -> {}
    }
    if (confirmingRejoin) {
        ConfirmDialog(
            title = stringResource(R.string.sync_rejoin_title),
            message = stringResource(R.string.sync_rejoin_message),
            confirm = stringResource(R.string.sync_rejoin),
            onConfirm = sync::rejoin,
            onDismiss = { confirmingRejoin = false },
            destructive = false,
        )
    }
    massDelete?.let { deletes ->
        ConfirmDialog(
            title = pluralStringResource(R.plurals.sync_mass_delete_title, deletes.count.toInt(), deletes.count.toInt()),
            message = pluralStringResource(R.plurals.sync_mass_delete_message, deletes.of.toInt(), deletes.of.toInt()),
            confirm = stringResource(R.string.delete),
            onConfirm = sync::allowMassDeletes,
            onDismiss = { massDelete = null },
        )
    }
    removing?.let { device ->
        ConfirmDialog(
            title = stringResource(R.string.sync_remove_title, device.name),
            message = stringResource(R.string.sync_remove_message),
            confirm = stringResource(R.string.remove),
            onConfirm = { remove(device) },
            onDismiss = { removing = null },
        )
    }
    if (turningOff) {
        TurnOffDialog(
            onTurnOff = {
                turningOff = false
                turnOff(it)
            },
            onDismiss = { turningOff = false },
        )
    }
    trouble?.let { ProblemDialog(it.reason, title = it.title) { trouble = null } }
}

// Off

@Composable
private fun SetUp(choose: (RemoteKind) -> Unit) {
    SettingsHeader(stringResource(R.string.sync_set_up))
    OptionRow(stringResource(R.string.sync_webdav), stringResource(R.string.sync_webdav_detail), Icons.Outlined.Dns) {
        choose(RemoteKind.WEBDAV)
    }
    OptionRow(stringResource(R.string.sync_s3), stringResource(R.string.sync_s3_detail), Icons.Outlined.Inventory2) {
        choose(RemoteKind.S3)
    }
    Footer(stringResource(R.string.sync_set_up_note))
}

/** A way to sync, with what it is. */
@Composable
private fun OptionRow(title: String, detail: String, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

// On

@Composable
private fun ThisDevice(sync: SyncModel, review: () -> Unit) {
    SettingsHeader(stringResource(R.string.sync_this_device))
    ListItem(
        headlineContent = { Text(stringResource(R.string.sync_status)) },
        trailingContent = { Status(sync) },
    )
    val phase = sync.phase
    if (!sync.syncing && phase is SyncModel.Phase.Failed) {
        Footer(phase.reason)
    }
    sync.attention?.let { attention ->
        ListItem(
            headlineContent = { Text(Describe.attention(attention)) },
            leadingContent = { Icon(Icons.Outlined.Warning, contentDescription = null, tint = warningColor()) },
        )
        ActionRow(stringResource(reviewLabel(attention)), enabled = !sync.busy, onClick = review)
    }
    ListItem(
        headlineContent = {
            Text(
                stringResource(R.string.sync_now),
                color = if (sync.busy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            )
        },
        trailingContent = if (sync.syncing) {
            { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
        } else {
            null
        },
        modifier = Modifier.clickable(enabled = !sync.busy, onClick = sync::syncNow),
    )
    Footer(stringResource(R.string.sync_shown_as, sync.deviceName))
}

@Composable
private fun Status(sync: SyncModel) {
    if (sync.syncing) {
        Text(stringResource(R.string.sync_syncing))
        return
    }
    when (val phase = sync.phase) {
        SyncModel.Phase.Off, SyncModel.Phase.Waiting -> Text(stringResource(R.string.sync_not_yet))
        is SyncModel.Phase.Synced -> Text(stringResource(R.string.sync_last, Format.date(phase.at / 1000)))
        is SyncModel.Phase.Failed -> Text(stringResource(R.string.sync_failed), color = MaterialTheme.colorScheme.error)
    }
}

private fun reviewLabel(attention: Attention): Int = when (attention) {
    is Attention.NeedsPassword -> R.string.sync_review_password
    is Attention.VaultReplaced, is Attention.Removed -> R.string.sync_review_rejoin
    is Attention.MassDelete -> R.string.sync_review_mass_delete
    is Attention.LoginRefused -> R.string.sync_review_login
}

/** Where sync goes, and the login to change. */
@Composable
private fun Place(sync: SyncModel, location: SyncLocation, signIn: () -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        when (location) {
            is SyncLocation.Folder -> DetailRow(stringResource(R.string.sync_folder), location.path)
            is SyncLocation.WebDav -> {
                DetailRow(stringResource(R.string.sync_webdav_address), location.url)
                DetailRow(stringResource(R.string.sync_webdav_account), location.username, sync, signIn)
            }
            is SyncLocation.S3 -> {
                val place = if (location.prefix.isEmpty()) location.bucket else "${location.bucket}/${location.prefix}"
                DetailRow(stringResource(R.string.sync_s3_place), "$place · ${location.endpoint}")
                DetailRow(stringResource(R.string.sync_s3_key), location.accessKey, sync, signIn)
            }
        }
    }
}

/** A title over a value too long to sit beside it, such as an address; with [signIn], 更换… beside it. */
@Composable
private fun DetailRow(title: String, value: String, sync: SyncModel? = null, signIn: (() -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { SelectionContainer { Text(value) } },
        trailingContent = signIn?.let {
            { TextButton(onClick = it, enabled = sync?.jobRunning != true) { Text(stringResource(R.string.sync_change_login)) } }
        },
    )
}

@Composable
private fun Others(sync: SyncModel, remove: (SyncDevice) -> Unit) {
    SettingsHeader(stringResource(R.string.sync_others))
    if (sync.devices.isEmpty()) {
        Footer(stringResource(R.string.sync_others_empty))
    }
    for (device in sync.devices) {
        SwipeRow(onDelete = { remove(device) }) {
            DeviceRow(device) { remove(device) }
        }
    }
    Footer(stringResource(R.string.sync_others_note))
}

/** Another device in sync: what it is and when it last synced; held, 移除…. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeviceRow(device: SyncDevice, remove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(device.name) },
            supportingContent = {
                Text(
                    // Joined and never written since: no time to say, not 1970.
                    if (device.lastWriteMs == 0uL) {
                        stringResource(R.string.sync_device_detail_never, Describe.platform(device.platform), device.appVersion)
                    } else {
                        stringResource(
                            R.string.sync_device_detail,
                            Describe.platform(device.platform),
                            device.appVersion,
                            Format.date((device.lastWriteMs / 1000uL).toLong()),
                        )
                    },
                )
            },
            modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true }),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            MenuItem(R.string.sync_remove_device, Icons.Outlined.RemoveCircleOutline, destructive = true) {
                menu = false
                remove()
            }
        }
    }
}

/** A button that is a row, as iOS's in a form. */
@Composable
private fun ActionRow(text: String, enabled: Boolean, destructive: Boolean = false, onClick: () -> Unit) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    ListItem(
        headlineContent = { Text(text, color = color) },
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    )
}

/** 关闭同步, keeping this device's file there or deleting it. */
@Composable
private fun TurnOffDialog(onTurnOff: (deleteFile: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_turn_off_title)) },
        text = { Text(stringResource(R.string.sync_turn_off_note)) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { onTurnOff(false) }) {
                    Text(stringResource(R.string.sync_turn_off_keep), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = { onTurnOff(true) }) {
                    Text(stringResource(R.string.sync_turn_off_delete), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
