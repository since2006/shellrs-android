package com.shellrs.android.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val TOAST_MILLIS = 3000L

/**
 * [content] with [text] along its foot, what came of something: a line that goes by itself after
 * three seconds, or as long as the user has told the system they need, and at a tap; [onDone] then.
 */
@Composable
fun Toasts(text: String?, onDone: () -> Unit, kind: NoticeKind = NoticeKind.GOOD, content: @Composable BoxScope.() -> Unit) {
    val done by rememberUpdatedState(onDone)
    val reads = LocalAccessibilityManager.current
    LaunchedEffect(text) {
        if (text != null) {
            delay(reads?.calculateRecommendedTimeoutMillis(TOAST_MILLIS, containsText = true, containsControls = true) ?: TOAST_MILLIS)
            done()
        }
    }
    Box(Modifier.fillMaxSize()) {
        content()
        // Still said while it fades.
        var said by remember { mutableStateOf(text.orEmpty()) }
        if (text != null) {
            said = text
        }
        AnimatedVisibility(
            visible = text != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(PRESS_MILLIS)),
            exit = fadeOut(tween(PRESS_MILLIS)),
        ) { Toast(said, kind, onClick = onDone) }
    }
}

@Composable
private fun Toast(text: String, kind: NoticeKind, onClick: () -> Unit) {
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.lg)
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(Space.x16)
            .widthIn(max = 420.dp)
            .shadow(8.dp, shape)
            .clip(shape)
            .background(colors.chrome)
            .border(1.dp, colors.line, shape)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = 48.dp)
            .padding(horizontal = Space.x16, vertical = Space.x12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.x12),
    ) {
        LucideIcon(kind.icon, null, size = 20.dp, tint = kind.color, weight = Weight.STRONG)
        Text(text, style = Type.body, color = colors.text)
    }
}
