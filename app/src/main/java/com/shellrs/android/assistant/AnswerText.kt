package com.shellrs.android.assistant

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import com.mikepenz.markdown.model.markdownInlineContent
import com.mikepenz.markdown.model.markdownPadding
import com.mikepenz.markdown.model.rememberMarkdownState
import com.shellrs.android.R
import com.shellrs.android.design.CopyAction
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.IconAction
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.Radius
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type

/** The cursor's place in an answer being written. */
private const val CURSOR = "cursor"

/**
 * Markdown, as the desktop shows answers: no image is loaded, a link asks first, code can be copied
 * or [onInsert]ed on the shell's line. A finished answer is parsed before it is first laid out, so it
 * comes in at its full height: parsed later, it would come in empty and grow, and the list would
 * keep its place near the question. Words still [streaming] are parsed in the background, the last
 * parse shown until the next is ready, a cursor blinking at their end.
 */
@Composable
internal fun AnswerText(text: String, streaming: Boolean = false, onInsert: (String) -> Unit) {
    val colors = Theme.colors
    val prose = Type.prose.copy(color = colors.text)
    val state = rememberMarkdownState(text, retainState = streaming, immediate = !streaming)
    // Models break lines where they mean to.
    val config = markdownAnnotatorConfig(eolAsNewLine = true)
    SelectionContainer {
        Markdown(
            markdownState = state,
            modifier = Modifier.fillMaxWidth(),
            colors = markdownColor(
                text = colors.text,
                codeBackground = colors.bg,
                inlineCodeBackground = colors.selected,
                dividerColor = colors.line,
                tableBackground = colors.bg,
            ),
            typography = markdownTypography(
                h1 = Type.panelTitle,
                h2 = Type.itemStrong,
                h3 = Type.button,
                h4 = Type.button,
                h5 = Type.button,
                h6 = Type.button,
                text = prose,
                code = Type.code,
                inlineCode = Type.code,
                quote = Type.prose.copy(color = colors.textSoft),
                paragraph = prose,
                ordered = prose,
                bullet = prose,
                list = prose,
                textLink = TextLinkStyles(SpanStyle(color = colors.accent)),
                table = Type.note.copy(color = colors.text),
            ),
            padding = markdownPadding(block = Space.x4),
            annotator = if (streaming) {
                markdownAnnotator(config = config) { content, child ->
                    // After the last word, wherever that is.
                    val last = child.children.isEmpty() && child.endOffset == content.trimEnd().length
                    val word = if (last) content.substring(child.startOffset, child.endOffset) else ""
                    val ends = word.isNotBlank() && word.none { it in "*_~`" }
                    if (ends) {
                        append(word)
                        appendInlineContent(CURSOR, " ")
                    }
                    ends
                }
            } else {
                markdownAnnotator(config = config)
            },
            inlineContent = markdownInlineContent(
                mapOf(CURSOR to InlineTextContent(Placeholder(5.sp, 16.sp, PlaceholderVerticalAlign.TextCenter)) { Blinking() }),
            ),
            components = markdownComponents(
                codeFence = { MarkdownCodeFence(it.content, it.node, block = { code, _, _ -> CodeBlock(code, onInsert) }) },
                codeBlock = { MarkdownCodeBlock(it.content, it.node, block = { code, _, _ -> CodeBlock(code, onInsert) }) },
            ),
        )
    }
}

/** A cursor at the end of what is being written, on and off as a terminal's. */
@Composable
private fun Blinking() {
    val alpha by rememberInfiniteTransition("cursor").animateFloat(
        1f,
        1f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 1000
                1f at 0
                1f at 499
                0f at 500
                0f at 999
            },
        ),
        "cursor",
    )
    Cursor(Modifier.padding(start = Space.x2).alpha(alpha))
}

/** A block of code, in the terminal's face, that slides: to put on the shell's line, or to copy. */
@Composable
private fun CodeBlock(code: String, onInsert: (String) -> Unit) {
    val colors = Theme.colors
    val shape = RoundedCornerShape(Radius.sm)
    val shown = remember(code) { code.trimEnd() }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Space.x4)
            .clip(shape)
            .background(colors.bg)
            .border(1.dp, colors.line, shape),
    ) {
        Text(
            shown,
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = Space.x12, vertical = 14.dp),
            style = Type.code,
            color = colors.text,
            softWrap = false,
        )
        Row(Modifier.padding(vertical = Space.x2)) {
            IconAction(Lucide.SQUARE_TERMINAL, stringResource(R.string.assistant_call_insert), { onInsert(shown) }, size = 18.dp)
            CopyAction(stringResource(R.string.assistant_copy), shown, size = 18.dp)
        }
    }
}
