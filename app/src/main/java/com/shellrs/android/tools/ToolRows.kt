package com.shellrs.android.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shellrs.android.R
import com.shellrs.android.app.HoldBox
import com.shellrs.android.app.ProblemDialog
import com.shellrs.android.design.ActionButton
import com.shellrs.android.design.ButtonKind
import com.shellrs.android.design.CardColumn
import com.shellrs.android.design.CardLine
import com.shellrs.android.design.CopyAction
import com.shellrs.android.design.Cursor
import com.shellrs.android.design.DialogAnswer
import com.shellrs.android.design.Dimens
import com.shellrs.android.design.EmptyPage
import com.shellrs.android.design.FactRow
import com.shellrs.android.design.IconMenu
import com.shellrs.android.design.Lucide
import com.shellrs.android.design.LucideIcon
import com.shellrs.android.design.MenuActions
import com.shellrs.android.design.Notice
import com.shellrs.android.design.NoticeKind
import com.shellrs.android.design.Opacity
import com.shellrs.android.design.PageFoot
import com.shellrs.android.design.QuestionDialog
import com.shellrs.android.design.Radius
import com.shellrs.android.design.RowAction
import com.shellrs.android.design.SectionTitle
import com.shellrs.android.design.Space
import com.shellrs.android.design.Theme
import com.shellrs.android.design.Type
import com.shellrs.android.design.WaitingPage
import com.shellrs.android.design.Weight
import com.shellrs.android.design.largeText
import com.shellrs.android.design.pressable
import com.shellrs.android.files.BackAction

/**
 * A row of a tool's list: a name over its [details], with what leads it and what ends it. A tap opens
 * or does the usual; held, or from its 更多, it has a menu of [actions].
 */
@Composable
fun ToolRow(
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    details: String = "",
    /** The details are a machine's: a command, an address. */
    mono: Boolean = false,
    /** The user is in it now. */
    here: Boolean = false,
    /** Something is being done to it. */
    busy: Boolean = false,
    enabled: Boolean = true,
    /** The menu is a button's too, not only the finger's that holds the row. */
    more: Boolean = true,
    actions: List<RowAction> = emptyList(),
    lead: (@Composable () -> Unit)? = null,
    tail: (@Composable () -> Unit)? = null,
) {
    val colors = Theme.colors
    var menu by remember { mutableStateOf(false) }
    HoldBox {
        Row(modifier.alpha(if (enabled) 1f else Opacity.disabled), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .semantics { selected = here }
                    .pressable(
                        resting = if (menu) colors.selected else Color.Unspecified,
                        enabled = enabled,
                        onHold = if (actions.isEmpty()) null else ({ menu = true }),
                        onClick = onClick,
                    )
                    .heightIn(min = Dimens.row)
                    .padding(horizontal = Space.x12, vertical = Space.x6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x12),
            ) {
                lead?.invoke()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x6)) {
                        Text(
                            name,
                            Modifier.weight(1f, fill = false),
                            style = Type.item,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                        )
                        if (here) {
                            Cursor()
                        }
                    }
                    if (details.isNotEmpty()) {
                        Text(
                            details,
                            style = if (mono) Type.data else Type.note,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                tail?.invoke()
            }
            if (busy) {
                BusyMark()
            } else if (more && actions.isNotEmpty()) {
                IconMenu(Lucide.ELLIPSIS, stringResource(R.string.terminal_more), enabled = enabled) { dismiss -> MenuActions(actions, dismiss) }
            }
        }
        HoldMenu(expanded = menu, onDismissRequest = { menu = false }) { MenuActions(actions) { menu = false } }
    }
}

/** How a row's subject does, at its end. */
@Composable
fun RowState(text: String, bad: Boolean = false) {
    Text(text, style = Type.note, color = if (bad) Theme.colors.danger else Theme.colors.textMuted, maxLines = 1)
}

/** What the rows under it are, and how many. */
@Composable
fun ToolHeading(text: String, count: Int? = null) {
    Text(
        if (count != null) "$text $count" else text,
        Modifier
            .semantics { heading() }
            .fillMaxWidth()
            .padding(start = Space.x12, end = Space.x12, top = Space.x12, bottom = Space.x4),
        style = Type.section,
        color = Theme.colors.textMuted,
    )
}

/** A line of a list about all of it, or for want of anything in it. */
@Composable
fun ToolNote(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = Space.x12, vertical = Space.x8), style = Type.note, color = Theme.colors.textMuted)
}

/** A search that found nothing, and the way back to everything. */
@Composable
fun NothingFound(query: String, onClear: () -> Unit) {
    EmptyPage(stringResource(R.string.tools_not_found, query.trim())) {
        ActionButton(stringResource(R.string.hosts_clear_search), onClear, kind = ButtonKind.PLAIN)
    }
}

// Details.

/** Cards of one kind under their name. */
@Composable
fun CardSection(title: String, cards: @Composable () -> Unit) {
    Column {
        SectionTitle(title)
        cards()
    }
}

/** A fact of a [FactCard]; one without a value is not there. */
class Fact(val label: String, val value: String?, val mono: Boolean = false)

/** A card of facts, those there are, a line between each two. */
@Composable
fun FactCard(facts: List<Fact>) {
    CardColumn {
        facts.filter { !it.value.isNullOrEmpty() }.forEachIndexed { index, fact ->
            if (index > 0) CardLine()
            FactRow(fact.label, fact.value.orEmpty(), mono = fact.mono, copies = true, long = true)
        }
    }
}

/** What can be done with what a page is about, side by side; one under another when the text is large. An odd last one has a line of its own. */
@Composable
fun ActionGrid(actions: List<RowAction>) {
    val columns = if (largeText()) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(Space.x8)) {
        for (row in actions.chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x12)) {
                for (each in row) {
                    ActionButton(each.text, each.run, Modifier.weight(1f), ButtonKind.SECONDARY, each.icon, enabled = each.enabled)
                }
            }
        }
    }
}

/** The ground of what a program printed. */
@Composable
private fun Modifier.printed(): Modifier {
    val shape = RoundedCornerShape(Radius.lg)
    return fillMaxWidth().clip(shape).background(Theme.colors.bg).border(1.dp, Theme.colors.line, shape)
}

/** What a program printed, in a card, to select from. */
@Composable
fun PrintedCard(text: String) {
    Box(Modifier.printed().padding(Space.x12)) {
        SelectionContainer { Text(text, style = Type.code, color = Theme.colors.text) }
    }
}

/** How many lines of a log its card shows. */
private const val LAST_LINES = 6

/** The last lines of a log, [read] or why not; a tap opens all of it. */
@Composable
fun LogCard(read: Result<String>?, onOpen: () -> Unit) {
    val colors = Theme.colors
    val log = read?.getOrNull()
    when {
        read == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BusyMark() }
        log == null -> CardColumn {
            Text(read.exceptionOrNull()?.message.orEmpty(), Modifier.padding(Space.x16), style = Type.note, color = colors.textMuted)
        }
        else -> {
            val all = stringResource(R.string.tools_all_log)
            Column(Modifier.printed().pressable(radius = 0.dp, clickLabel = all, onClick = onOpen)) {
                // Cut at the card's end, as a terminal would.
                Text(
                    log.lines().takeLast(LAST_LINES).joinToString("\n"),
                    Modifier.padding(Space.x12),
                    style = Type.code,
                    color = colors.text,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
                CardLine()
                Row(
                    Modifier.fillMaxWidth().background(colors.chrome).heightIn(min = Dimens.rowSetting).padding(horizontal = Space.x16),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.x12),
                ) {
                    Text(all, Modifier.weight(1f), style = Type.body, color = colors.text)
                    LucideIcon(Lucide.CHEVRON_RIGHT, null, size = 18.dp, tint = colors.textMuted, weight = Weight.STRONG)
                }
            }
        }
    }
}

/** A log in full, read as it opens: from its newest lines, the last. */
@Composable
fun LogPage(title: String, subtitle: String, onBack: () -> Unit, load: suspend () -> Result<String>) {
    var read by remember { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(Unit) { read = load() }
    val log = read?.getOrNull()
    Column(Modifier.fillMaxSize()) {
        ToolBar(title, subtitle, mono = true, lead = { BackAction(onBack) }) {
            CopyAction(stringResource(R.string.docker_copy_logs), log)
        }
        when {
            read == null -> WaitingPage(stringResource(R.string.tools_reading))
            log == null -> EmptyPage(read?.exceptionOrNull()?.message.orEmpty())
            else -> {
                val scroll = rememberScrollState()
                LaunchedEffect(Unit) {
                    // Once laid out: before that there is nowhere to scroll to.
                    withFrameNanos {}
                    scroll.scrollTo(scroll.maxValue)
                }
                CardLine()
                Column(Modifier.fillMaxSize().background(Theme.colors.bg).verticalScroll(scroll).padding(horizontal = Space.x16, vertical = Space.x12)) {
                    SelectionContainer { Text(log, style = Type.code, color = Theme.colors.text) }
                    PageFoot(0.dp)
                }
            }
        }
    }
}

/** What is [read] in full, why it could not be, or that it is on its way. */
@Composable
fun <T> ReadDetails(read: Result<T>?, content: @Composable (T) -> Unit) {
    when {
        read == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BusyMark() }
        else -> read.fold(onSuccess = { content(it) }, onFailure = { Notice(it.message.orEmpty(), NoticeKind.BAD) })
    }
}

// Asking.

/** Something that takes something away, done once the user agrees. */
class Asked(
    val title: String,
    val message: String,
    val button: String,
    /** It deletes, and not only stops for a while. */
    val danger: Boolean = false,
    val run: () -> Unit,
)

/** What a tool asks now: about [asked], else to have seen what a command could not do. */
@Composable
fun ToolPrompts(asked: Asked?, onAsked: (Asked?) -> Unit, problem: String? = null, onProblem: () -> Unit = {}) {
    if (asked == null) {
        ProblemDialog(problem) { onProblem() }
        return
    }
    val cancel = DialogAnswer(stringResource(R.string.cancel), ButtonKind.SECONDARY) { onAsked(null) }
    val agree = DialogAnswer(asked.button, if (asked.danger) ButtonKind.DANGER else ButtonKind.PRIMARY) {
        onAsked(null)
        asked.run()
    }
    // Too long for half the card.
    val stacked = asked.button.sumOf { if (it.code < 128) 1 else 2.toInt() } > 13
    QuestionDialog(asked.title, asked.message, if (stacked) listOf(agree, cancel) else listOf(cancel, agree), cancel.onClick, stacked)
}
