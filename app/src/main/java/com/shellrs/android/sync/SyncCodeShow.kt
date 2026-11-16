package com.shellrs.android.sync

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.google.zxing.common.BitMatrix
import com.shellrs.android.R
import com.shellrs.android.app.FormDialog
import com.shellrs.android.app.FormNote
import com.shellrs.android.app.copyText
import com.shellrs.android.app.shareText
import com.shellrs.android.app.warningColor
import com.shellrs.android.describe.Describe
import com.shellrs.android.describe.sync
import kotlinx.coroutines.CancellationException

/** What the page shows. Not data classes: the code is the login to one who knows the password, and is printed nowhere. */
private sealed interface Shown {
    /** The code is being made: the place is read once for it. */
    data object Making : Shown

    class Made(val code: String) : Shown

    class Failed(val reason: String) : Shown
}

/**
 * 同步配置码: this sync's setup code as a QR code another device scans, and as text to copy or
 * share. The code holds where sync goes and the login to it, sealed with the sync password, which
 * the other device asks for. As iOS's `SyncCodeShowView`.
 */
@Composable
fun SyncCodeShow(sync: SyncModel, close: () -> Unit) {
    var shown by remember { mutableStateOf<Shown>(Shown.Making) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries) {
        shown = Shown.Making
        shown = try {
            Shown.Made(sync.setupCode())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Shown.Failed(Describe.sync(e))
        }
    }
    FormDialog(stringResource(R.string.sync_code_title), confirm = stringResource(R.string.done), onCancel = close, onConfirm = close) {
        when (val now = shown) {
            Shown.Making -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.sync_code_making), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is Shown.Failed -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.sync_code_failed, now.reason), color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(onClick = { tries++ }) { Text(stringResource(R.string.sync_code_retry)) }
            }
            is Shown.Made -> Made(now.code)
        }
    }
}

@Composable
private fun Made(code: String) {
    val context = LocalContext.current
    var copied by remember(code) { mutableStateOf(false) }
    val image = remember(code) { QrCode.encode(code).toImageBitmap() }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // On white with the blank border a reader needs, in every appearance: the colours are the data a camera reads.
        Image(
            image,
            contentDescription = stringResource(R.string.sync_code_qr),
            filterQuality = FilterQuality.None,
            modifier = Modifier
                .widthIn(max = 280.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Color.White, RoundedCornerShape(12.dp))
                .padding(8.dp),
        )
    }
    FormNote(stringResource(R.string.sync_code_qr_note))
    CodeText(code)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = {
            copyText(context, code, sensitive = true)
            copied = true
        }) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, Modifier.size(18.dp))
            Text(stringResource(if (copied) R.string.sync_code_copied else R.string.sync_code_copy), Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = { shareText(context, code) }) {
            Icon(Icons.Outlined.Share, contentDescription = null, Modifier.size(18.dp))
            Text(stringResource(R.string.sync_code_share), Modifier.padding(start = 8.dp))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.Warning, contentDescription = null, tint = warningColor())
        Text(stringResource(R.string.sync_code_warning), style = MaterialTheme.typography.bodySmall, color = warningColor())
    }
}

/** The code as text, small and monospaced, in at most three lines: its middle left out where it is longer. */
@Composable
private fun CodeText(code: String) {
    val style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val character = measurer.measure("0", style).size.width.coerceAtLeast(1)
        val capacity = (constraints.maxWidth / character) * 3
        val shown = if (capacity in 3 until code.length) {
            val head = (capacity - 1) / 2
            code.take(head) + "…" + code.takeLast(capacity - 1 - head)
        } else {
            code
        }
        Text(shown, style = style, maxLines = 3)
    }
}

/** The code's modules as pixels, black on white, to be drawn larger without smoothing. */
private fun BitMatrix.toImageBitmap(): ImageBitmap {
    val pixels = IntArray(width * height) { index ->
        if (get(index % width, index / width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}
