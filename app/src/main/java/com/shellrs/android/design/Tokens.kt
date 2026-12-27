package com.shellrs.android.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Written by shell-rs's design/mobile/generate.py from its tokens.json: change that, not this.

/** The colours of one appearance: [LightPalette] or [DarkPalette]. */
@Immutable
class Palette(
    val isDark: Boolean,
    val bg: Color,
    val chrome: Color,
    val surface: Color,
    val selected: Color,
    val line: Color,
    val control: Color,
    val track: Color,
    val scrim: Color,
    val text: Color,
    val textSoft: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val ok: Color,
    val warn: Color,
    val danger: Color,
    val dangerFill: Color,
    val onDanger: Color,
    val okMark: Color,
    val warnMark: Color,
    val dangerMark: Color,
    val folder: Color,
    val folderLine: Color,
    val chartIn: Color,
    val chartOut: Color,
    val brandNavy: Color,
    val brandCream: Color,
    val brandCyan: Color,
    val termBg: Color,
    val termText: Color,
    val ansi0: Color,
    val ansi1: Color,
    val ansi2: Color,
    val ansi3: Color,
    val ansi4: Color,
    val ansi5: Color,
    val ansi6: Color,
    val ansi7: Color,
    val ansi8: Color,
    val ansi9: Color,
    val ansi10: Color,
    val ansi11: Color,
    val ansi12: Color,
    val ansi13: Color,
    val ansi14: Color,
    val ansi15: Color,
)

val LightPalette = Palette(
    isDark = false,
    bg = Color(0xFFFFFFFF),
    chrome = Color(0xFFF6F6F7),
    surface = Color(0xFFF1F1F3),
    selected = Color(0xFFEBEBEE),
    line = Color(0xFFE2E2E5),
    control = Color(0xFF85858C),
    track = Color(0xFFDCDCE0),
    scrim = Color(0x52000000),
    text = Color(0xFF1C1C1E),
    textSoft = Color(0xFF4C4C52),
    textMuted = Color(0xFF606067),
    accent = Color(0xFF00756B),
    onAccent = Color(0xFFFFFFFF),
    ok = Color(0xFF19702F),
    warn = Color(0xFF9A4A00),
    danger = Color(0xFFC62828),
    dangerFill = Color(0xFFC62828),
    onDanger = Color(0xFFFFFFFF),
    okMark = Color(0xFF22964A),
    warnMark = Color(0xFFD26900),
    dangerMark = Color(0xFFDC3A32),
    folder = Color(0xFFFFCA28),
    folderLine = Color(0xFFA87900),
    chartIn = Color(0xFF2A78D6),
    chartOut = Color(0xFFD95926),
    brandNavy = Color(0xFF082F63),
    brandCream = Color(0xFFFFF9EB),
    brandCyan = Color(0xFF00D9C5),
    termBg = Color(0xFF1E1E1F),
    termText = Color(0xFFE0E0E4),
    ansi0 = Color(0xFF3B3B3D),
    ansi1 = Color(0xFFF87171),
    ansi2 = Color(0xFF4ADE80),
    ansi3 = Color(0xFFFACC15),
    ansi4 = Color(0xFF60A5FA),
    ansi5 = Color(0xFFE879F9),
    ansi6 = Color(0xFF22D3EE),
    ansi7 = Color(0xFFD4D4D4),
    ansi8 = Color(0xFF737373),
    ansi9 = Color(0xFFFCA5A5),
    ansi10 = Color(0xFF86EFAC),
    ansi11 = Color(0xFFFDE047),
    ansi12 = Color(0xFF93C5FD),
    ansi13 = Color(0xFFF0ABFC),
    ansi14 = Color(0xFF67E8F9),
    ansi15 = Color(0xFFFAFAFA),
)

val DarkPalette = Palette(
    isDark = true,
    bg = Color(0xFF1E1E1F),
    chrome = Color(0xFF262628),
    surface = Color(0xFF2C2C2F),
    selected = Color(0xFF3A3A3E),
    line = Color(0xFF38383B),
    control = Color(0xFF8C8C93),
    track = Color(0xFF4A4A4F),
    scrim = Color(0x80000000),
    text = Color(0xFFF2F2F4),
    textSoft = Color(0xFFBCBCC2),
    textMuted = Color(0xFFA8A8AF),
    accent = Color(0xFF00D9C5),
    onAccent = Color(0xFF04201F),
    ok = Color(0xFF4ADE80),
    warn = Color(0xFFFFB74D),
    danger = Color(0xFFFF8A80),
    dangerFill = Color(0xFFC62828),
    onDanger = Color(0xFFFFFFFF),
    okMark = Color(0xFF4ADE80),
    warnMark = Color(0xFFFFB74D),
    dangerMark = Color(0xFFFF8A80),
    folder = Color(0xFFFFCA28),
    folderLine = Color(0xFFFFCA28),
    chartIn = Color(0xFF5B9EF0),
    chartOut = Color(0xFFEB6834),
    brandNavy = Color(0xFF082F63),
    brandCream = Color(0xFFFFF9EB),
    brandCyan = Color(0xFF00D9C5),
    termBg = Color(0xFF1E1E1F),
    termText = Color(0xFFE0E0E4),
    ansi0 = Color(0xFF3B3B3D),
    ansi1 = Color(0xFFF87171),
    ansi2 = Color(0xFF4ADE80),
    ansi3 = Color(0xFFFACC15),
    ansi4 = Color(0xFF60A5FA),
    ansi5 = Color(0xFFE879F9),
    ansi6 = Color(0xFF22D3EE),
    ansi7 = Color(0xFFD4D4D4),
    ansi8 = Color(0xFF737373),
    ansi9 = Color(0xFFFCA5A5),
    ansi10 = Color(0xFF86EFAC),
    ansi11 = Color(0xFFFDE047),
    ansi12 = Color(0xFF93C5FD),
    ansi13 = Color(0xFFF0ABFC),
    ansi14 = Color(0xFF67E8F9),
    ansi15 = Color(0xFFFAFAFA),
)

/** The gaps between things. */
object Space {
    val x2 = 2.dp
    val x4 = 4.dp
    val x6 = 6.dp
    val x8 = 8.dp
    val x12 = 12.dp
    val x16 = 16.dp
    val x20 = 20.dp
    val x24 = 24.dp
    val x32 = 32.dp
}

/** The corners: the larger the thing, the larger. */
object Radius {
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
}

/** The sizes of controls, rows and panes. */
object Dimens {
    val touch = 44.dp
    val row = 56.dp
    val rowCompact = 44.dp
    val rowSetting = 48.dp
    val header = 56.dp
    val tabBar = 56.dp
    val keyBar = 52.dp
    val key = 40.dp
    val toolStrip = 44.dp
    val sidebar = 220.dp
    val rail = 64.dp
    val listPane = 380.dp
    val toolPane = 320.dp
    val assistantPane = 360.dp
    val terminalMin = 400.dp
    val cursor = 3.dp
    val icon = 20.dp
    val iconLg = 22.dp
    val iconSm = 16.dp
}

object Opacity {
    const val disabled = 0.4f
    const val stale = 0.6f
}

/** The text styles: the system's font for people's words, JetBrains Mono for machines'. */
object Type {
    val pageTitle = style(28, 36, 700)
    val paneTitle = style(24, 32, 700)
    val panelTitle = style(17, 24, 600)
    val item = style(16, 21, 400)
    val itemStrong = style(16, 21, 600)
    val body = style(15, 22, 400)
    val prose = style(15, 24, 400)
    val button = style(15, 20, 600)
    val section = style(13, 18, 600)
    val note = style(13, 18, 400)
    val tab = style(11, 16, 500)
    val dataLg = style(14, 20, 400, mono = true)
    val code = style(13, 20, 400, mono = true)
    val key = style(13, 20, 500, mono = true)
    val data = style(12, 16, 400, mono = true)
    val dataSm = style(11, 14, 400, mono = true)
    val badge = style(11, 18, 700, mono = true)
    val termPhone = style(12, 17, 400, mono = true)
    val termTablet = style(14, 21, 400, mono = true)

    private fun style(size: Int, line: Int, weight: Int, mono: Boolean = false) = TextStyle(
        fontFamily = if (mono) Mono else null,
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = FontWeight(weight),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}
