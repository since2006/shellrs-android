package com.shellrs.android.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import com.shellrs.android.R
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.ScrollEdge
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.WaitingPage
import com.shellrs.android.tools.ToolBar
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A file on this device looked at here, as a picture or as text, with the ways to hand it on. */
@Composable
fun PreviewPage(file: File, viewing: Viewing, onBack: () -> Unit) {
    val context = LocalContext.current
    var noApp by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ToolBar(file.name, lead = { BackAction(onBack) }) {
            IconAction(Lucide.SHARE, stringResource(R.string.downloads_share), { Opening.share(context, file) }, size = Dimens.icon)
            IconAction(
                Lucide.SQUARE_ARROW_OUT_UP_RIGHT,
                stringResource(R.string.downloads_open_with),
                { noApp = !Opening.openElsewhere(context, file) },
                size = Dimens.icon,
            )
        }
        ScrollEdge(true)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(Theme.colors.bg)) {
            when (viewing) {
                Viewing.IMAGE -> Picture(file)
                Viewing.TEXT -> Lines(file)
                Viewing.ELSEWHERE -> {}
            }
        }
    }
    if (noApp) {
        ProblemDialog(stringResource(R.string.downloads_no_app), title = file.name) { noApp = false }
    }
}

/** A picture, fitted to the screen: pinch to zoom in, drag to move, tap twice to fit again. */
@Composable
private fun Picture(file: File) {
    val window = LocalWindowInfo.current.containerSize
    // Decoded no larger than the screen needs: a camera's photo in full would not fit the memory an app has.
    val bitmap by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { decode(file, maxOf(window.width, window.height, 1) * 2) }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val image = bitmap
    if (image == null) {
        WaitingPage(stringResource(R.string.preview_opening))
        return
    }
    Image(
        image.asImageBitmap(),
        contentDescription = file.name,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    scale = 1f
                    offset = Offset.Zero
                })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 8f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

/** [file] decoded at most [longest] pixels on its longer side, by a power of two. */
private fun decode(file: File, longest: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= longest) {
        sample *= 2
    }
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** Text, a line at a time, in the terminal's typeface; long lines wrap. */
@Composable
private fun Lines(file: File) {
    val lines by produceState<List<String>?>(null, file) {
        value = withContext(Dispatchers.IO) { Opening.readText(file)?.lines().orEmpty() }
    }
    val shown = lines
    if (shown == null) {
        WaitingPage(stringResource(R.string.preview_opening))
        return
    }
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = Space.x12)) {
            items(shown) { line ->
                Text(
                    line,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.x16),
                    style = Type.code,
                    color = Theme.colors.text,
                )
            }
            item { PageFoot(Space.x16) }
        }
    }
}
