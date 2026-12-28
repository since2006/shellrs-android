package com.shellrs.android.sync

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.common.BitMatrix
import com.shellrs.android.R
import com.shellrs.android.app.FormPage
import com.shellrs.android.app.FormPlace
import com.shellrs.android.app.FormSlot
import com.shellrs.android.app.copyText
import com.shellrs.android.app.shareText
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.FormSection
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.Wheel

/**
 * 同步配置码: this sync's setup code as a QR code another device scans, and as text to copy or
 * share. The code holds where sync goes and the login to it, sealed with the sync password, which
 * the other device asks for.
 */
@Composable
internal fun SyncCodePage(slot: FormSlot, form: SyncCodeForm, place: FormPlace) {
    FormPage(slot, form, place, stringResource(R.string.sync_code_title)) {
        val code = form.code
        val problem = form.problem
        when {
            code != null -> Made(code)
            problem != null -> FormSection {
                Notice(stringResource(R.string.sync_code_failed, problem), NoticeKind.BAD, copies = true)
                ActionButton(stringResource(R.string.sync_code_retry), form::make, Modifier.fillMaxWidth(), ButtonKind.SECONDARY)
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                Wheel(18.dp)
                Text(stringResource(R.string.sync_code_making), style = Type.body, color = Theme.colors.textSoft)
            }
        }
    }
}

@Composable
private fun Made(code: String) {
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    val image = remember(code) { QrCode.encode(code).toImageBitmap() }
    FormSection {
        // On white with the blank border a reader needs, in every appearance: the colours are the data a camera reads.
        Image(
            image,
            contentDescription = stringResource(R.string.sync_code_qr),
            filterQuality = FilterQuality.None,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 280.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Color.White, RoundedCornerShape(Radius.lg))
                .padding(Space.x8),
        )
        Text(
            stringResource(R.string.sync_code_qr_note),
            Modifier.fillMaxWidth(),
            style = Type.body,
            color = Theme.colors.textSoft,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
            ActionButton(stringResource(R.string.sync_code_share), { shareText(context, code) }, Modifier.weight(1f), ButtonKind.SECONDARY, Lucide.SHARE)
            ActionButton(
                stringResource(if (copied) R.string.sync_code_copied else R.string.sync_code_copy),
                {
                    copyText(context, code, sensitive = true)
                    copied = true
                },
                Modifier.weight(1f),
                icon = if (copied) Lucide.CHECK else Lucide.COPY,
            )
        }
        Notice(stringResource(R.string.sync_code_warning), NoticeKind.WARN)
    }
}

/** The code's modules as pixels, black on white, to be drawn larger without smoothing. */
private fun BitMatrix.toImageBitmap(): ImageBitmap {
    val pixels = IntArray(width * height) { index ->
        if (get(index % width, index / width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}
