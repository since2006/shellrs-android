package com.shellrs.android.sync

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.AppModel
import com.shellrs.android.app.ConfirmDialog
import com.shellrs.android.app.DetailPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.OpenForm
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.app.SettingsRoute
import com.shellrs.android.app.SwipeRow
import com.shellrs.android.app.Words
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.Format
import com.shellrs.android.describe.attention
import com.shellrs.android.describe.platform
import com.shellrs.android.describe.sync
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ActionRow
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.IconMenu
import com.shellrs.android.design.LinkRow
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.MenuAction
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.core.Attention
import com.shellrs.core.SyncDevice
import com.shellrs.core.SyncLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 云同步: how to turn it on while it is off; this device, where sync goes, the other devices, the
 * sync password and turning it off while it is on. What takes typing has a page of its own over
 * it. Errors only show here, as on the desktop.
 */
@Composable
fun SyncScreen(model: AppModel, pages: SaveableStateHolder, onBack: (() -> Unit)?) {
    val sync = model.sync
    DisposableEffect(Unit) {
        sync.pageShown = true
        sync.notice = null
        onDispose { sync.pageShown = false }
    }
    val form = model.settingsForms.form
    if (form == null) {
        // Where it was read is kept under a form.
        pages.SaveableStateProvider(SettingsRoute.SYNC) { SyncPage(model, onBack) }
        return
    }
    val place = if (model.isWide) FormPlace.PANE else FormPlace.PAGE
    key(form) {
        when (form) {
            is SyncLoginForm -> SyncLoginPage(model.settingsForms, form, place)
            is SyncPasswordForm -> SyncPasswordPage(model.settingsForms, form, place)
            is SyncScanForm -> SyncScanPage(model.settingsForms, form, place)
            is SyncCodeForm -> SyncCodePage(model.settingsForms, form, place)
        }
    }
}

@Composable
private fun SyncPage(model: AppModel, onBack: (() -> Unit)?) {
    val sync = model.sync
    val slot = model.settingsForms
    var confirmingRejoin by remember { mutableStateOf(false) }
    var massDelete by remember { mutableStateOf<Attention.MassDelete?>(null) }
    var removing by remember { mutableStateOf<SyncDevice?>(null) }
    var turningOff by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf<OpenForm.Trouble?>(null) }

    fun ask(purpose: PasswordStep.Purpose, location: SyncLocation?) =
        slot.open(SyncPasswordForm(sync, model.scope, PasswordStep(purpose, location, null)))

    fun signIn(location: SyncLocation) = slot.open(SyncLoginForm(sync, model.scope, RemoteKind.of(location), location))

    /** Settle what sync waits for. */
    fun review() {
        val attention = sync.attention ?: return
        val location = sync.location ?: return
        when (attention) {
            is Attention.NeedsPassword -> ask(PasswordStep.Purpose.Join(JoinReason.NEW_PASSWORD), location)
            is Attention.VaultReplaced -> ask(PasswordStep.Purpose.Join(JoinReason.RESET), location)
            is Attention.Removed -> confirmingRejoin = true
            is Attention.MassDelete -> massDelete = attention
            is Attention.LoginRefused -> signIn(location)
        }
    }

    fun attempt(@StringRes failed: Int, work: suspend () -> Unit) {
        model.scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                trouble = OpenForm.Trouble(Words.get(failed), Describe.sync(e))
            }
        }
    }

    LaunchedEffect(sync.reviewRequested) {
        if (sync.reviewRequested) {
            sync.reviewRequested = false
            review()
        }
    }

    DetailPage(stringResource(R.string.sync_title), wide = model.isWide, onBack = onBack) {
        val location = sync.location
        if (location == null) {
            Join(model)
            SetUp { slot.open(SyncLoginForm(sync, model.scope, it, null)) }
        } else {
            ThisDevice(sync, ::review)
            Place(sync, location) { signIn(location) }
            FormSection(stringResource(R.string.sync_setup_code), stringResource(R.string.sync_code_show_note)) {
                CardColumn {
                    LinkRow(stringResource(R.string.sync_code_show), { slot.open(SyncCodeForm(sync, model.scope)) }, icon = Lucide.QR_CODE)
                }
            }
            Others(sync) { removing = it }
            FormSection(stringResource(R.string.sync_password), stringResource(R.string.sync_change_password_note)) {
                CardColumn {
                    LinkRow(stringResource(R.string.sync_change_password), { ask(PasswordStep.Purpose.Change, null) }, enabled = !sync.jobRunning)
                }
            }
            FormSection(note = stringResource(R.string.sync_turn_off_note)) {
                CardColumn {
                    ActionRow(stringResource(R.string.sync_turn_off), danger = true, enabled = !sync.jobRunning) { turningOff = true }
                }
            }
        }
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
            onConfirm = { attempt(R.string.sync_remove_failed) { sync.removeDevice(device) } },
            onDismiss = { removing = null },
        )
    }
    if (turningOff) {
        TurnOffDialog(
            onTurnOff = {
                turningOff = false
                attempt(R.string.sync_turn_off_failed) { sync.turnOff(it) }
            },
            onDismiss = { turningOff = false },
        )
    }
    trouble?.let { ProblemDialog(it.reason, title = it.title) { trouble = null } }
}

// Off

/** With another device's setup code, scanned or pasted, only the sync password is left to type. */
@Composable
private fun Join(model: AppModel) {
    val context = LocalContext.current
    val slot = model.settingsForms
    var problem by remember { mutableStateOf<String?>(null) }
    FormSection(stringResource(R.string.sync_code_join), stringResource(R.string.sync_code_join_detail)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
            CardColumn {
                LinkRow(
                    stringResource(R.string.sync_code_scan),
                    {
                        problem = null
                        slot.open(SyncScanForm(model.sync, model.scope))
                    },
                    icon = Lucide.SCAN_QR_CODE,
                )
                CardLine()
                LinkRow(
                    stringResource(R.string.sync_code_paste),
                    {
                        val code = clipboardText(context).orEmpty()
                        problem = codeProblem(code)
                        if (problem == null) {
                            slot.open(SyncPasswordForm(model.sync, model.scope, PasswordStep(PasswordStep.Purpose.Code(code), null, null)))
                        }
                    },
                    icon = Lucide.CLIPBOARD_PASTE,
                )
            }
            problem?.let { Notice(it, NoticeKind.BAD) }
        }
    }
}

@Composable
private fun SetUp(choose: (RemoteKind) -> Unit) {
    FormSection(stringResource(R.string.sync_set_up), stringResource(R.string.sync_set_up_note)) {
        CardColumn {
            LinkRow(stringResource(R.string.sync_webdav), { choose(RemoteKind.WEBDAV) }, note = stringResource(R.string.sync_webdav_detail))
            CardLine()
            LinkRow(stringResource(R.string.sync_s3), { choose(RemoteKind.S3) }, note = stringResource(R.string.sync_s3_detail))
        }
    }
}

// On

@Composable
private fun ThisDevice(sync: SyncModel, review: () -> Unit) {
    FormSection(stringResource(R.string.sync_this_device), stringResource(R.string.sync_shown_as, sync.deviceName)) {
        CardColumn {
            Status(sync)
            sync.attention?.let { attention ->
                CardLine()
                Notice(Describe.attention(attention), NoticeKind.WARN, Modifier.padding(horizontal = Space.x16, vertical = Space.x12))
                CardLine()
                ActionRow(stringResource(reviewLabel(attention)), enabled = !sync.busy, onClick = review)
            }
            CardLine()
            ActionRow(stringResource(R.string.sync_now), enabled = !sync.busy, busy = sync.syncing, onClick = sync::syncNow)
        }
    }
}

/** How the last round went, and why it did not. */
@Composable
private fun Status(sync: SyncModel) {
    val colors = Theme.colors
    val phase = sync.phase
    val (said, dot) = when {
        sync.syncing -> stringResource(R.string.sync_syncing) to null
        phase is SyncModel.Phase.Synced -> stringResource(R.string.sync_last, Format.date(phase.at / 1000)) to colors.ok
        phase is SyncModel.Phase.Failed -> stringResource(R.string.sync_failed) to colors.danger
        else -> stringResource(R.string.sync_not_yet) to null
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = Dimens.rowSetting).padding(horizontal = Space.x16, vertical = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        Text(stringResource(R.string.sync_status), style = Type.body, color = colors.text)
        Row(Modifier.weight(1f), Arrangement.spacedBy(Space.x8, Alignment.End), Alignment.CenterVertically) {
            if (dot != null) {
                Box(Modifier.size(8.dp).background(dot, CircleShape))
            }
            Text(said, Modifier.weight(1f, fill = false), style = Type.body, color = colors.textMuted, textAlign = TextAlign.End)
        }
    }
    if (!sync.syncing && phase is SyncModel.Phase.Failed) {
        Notice(phase.reason, NoticeKind.BAD, Modifier.padding(start = Space.x16, end = Space.x16, bottom = Space.x12), copies = true)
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
    FormSection(stringResource(R.string.sync_folder)) {
        CardColumn {
            when (location) {
                is SyncLocation.Folder -> PlaceRow(stringResource(R.string.sync_folder), location.path)
                is SyncLocation.WebDav -> {
                    PlaceRow(stringResource(R.string.sync_webdav_address), location.url)
                    CardLine()
                    PlaceRow(stringResource(R.string.sync_webdav_account), location.username, sync, signIn)
                }
                is SyncLocation.S3 -> {
                    val place = if (location.prefix.isEmpty()) location.bucket else "${location.bucket}/${location.prefix}"
                    PlaceRow(stringResource(R.string.sync_s3_place), "$place · ${location.endpoint}")
                    CardLine()
                    PlaceRow(stringResource(R.string.sync_s3_key), location.accessKey, sync, signIn)
                }
            }
        }
    }
}

/** A name over a machine's value, too long to sit beside it, such as an address; with [signIn], 更换… beside it. */
@Composable
private fun PlaceRow(label: String, value: String, sync: SyncModel? = null, signIn: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.row).padding(start = Space.x16, end = if (signIn == null) Space.x16 else Space.x4, top = Space.x8, bottom = Space.x8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(label, style = Type.body, color = Theme.colors.text)
            SelectionContainer { Text(value, style = Type.data, color = Theme.colors.textMuted) }
        }
        if (signIn != null) {
            ActionButton(stringResource(R.string.sync_change_login), signIn, kind = ButtonKind.PLAIN, enabled = sync?.jobRunning != true)
        }
    }
}

@Composable
private fun Others(sync: SyncModel, remove: (SyncDevice) -> Unit) {
    FormSection(
        stringResource(R.string.sync_others),
        stringResource(if (sync.devices.isEmpty()) R.string.sync_others_empty else R.string.sync_others_note),
        gap = 0.dp,
    ) {
        if (sync.devices.isNotEmpty()) {
            CardColumn {
                sync.devices.forEachIndexed { index, device ->
                    if (index > 0) {
                        CardLine()
                    }
                    key(device.id) {
                        SwipeRow(onDelete = { remove(device) }) { DeviceRow(device) { remove(device) } }
                    }
                }
            }
        }
    }
}

/** Another device in sync: what it is and when it last synced; 移除… from its 更多, or swept aside. */
@Composable
private fun DeviceRow(device: SyncDevice, remove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Theme.colors.chrome).heightIn(min = Dimens.row).padding(start = Space.x16, end = Space.x4, top = Space.x6, bottom = Space.x6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
            Text(device.name, style = Type.body, color = Theme.colors.text)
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
                style = Type.note,
                color = Theme.colors.textMuted,
            )
        }
        IconMenu(Lucide.ELLIPSIS, stringResource(R.string.folder_more)) { dismiss ->
            MenuAction(stringResource(R.string.sync_remove_device), Lucide.CIRCLE_MINUS, danger = true) {
                dismiss()
                remove()
            }
        }
    }
}

/** 关闭同步, keeping this device's file there or deleting it. */
@Composable
private fun TurnOffDialog(onTurnOff: (deleteFile: Boolean) -> Unit, onDismiss: () -> Unit) {
    QuestionDialog(
        stringResource(R.string.sync_turn_off_title),
        stringResource(R.string.sync_turn_off_note),
        listOf(
            DialogAnswer(stringResource(R.string.sync_turn_off_keep), ButtonKind.DANGER) { onTurnOff(false) },
            DialogAnswer(stringResource(R.string.sync_turn_off_delete), ButtonKind.DANGER) { onTurnOff(true) },
            DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY, onDismiss),
        ),
        onDismiss,
        stacked = true,
    )
}
