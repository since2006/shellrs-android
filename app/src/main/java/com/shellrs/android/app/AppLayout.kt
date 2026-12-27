package com.shellrs.android.app

/**
 * The window's room, in dp: the layout belongs to it, never to a device's name or kind. A wide one
 * has a sidebar of pages and the page chosen beside it, as an admin console; a narrow one the
 * phone's tabs and the terminal over them. As iOS's `AppLayout`.
 *
 * Wide takes room for the sidebar and a terminal beside it, and a window not too low as well: a
 * phone on its side keeps its tabs, as most iPhones do (compact there), while a tablet, an unfolded
 * foldable and a desktop window are wide.
 */
data class AppLayout(val width: Float, val height: Float) {
    val isWide: Boolean
        get() = width >= SIDEBAR + TERMINAL + DIVIDER && height >= LOWEST_WIDE

    /** The sidebar, a terminal and its files side by side. */
    val fitsThreeColumns: Boolean
        get() = fitsThreeColumns(FILES)

    /** A terminal and its files side by side, the sidebar put away. */
    val fitsFilesBesideTerminal: Boolean
        get() = fitsBesideTerminal(FILES)

    /** The sidebar, a terminal and a pane [pane] wide beside it, side by side. */
    fun fitsThreeColumns(pane: Float): Boolean = isWide && width >= SIDEBAR + TERMINAL + pane + 2 * DIVIDER

    /** A terminal and a pane [pane] wide beside it, the sidebar put away. */
    fun fitsBesideTerminal(pane: Float): Boolean = isWide && width >= TERMINAL + pane + DIVIDER

    /** Whether the sidebar shows: asked for, and with room for it beside the pane [pane] wide that shows, if one does. */
    fun showsSidebar(requested: Boolean, pane: Float?): Boolean =
        isWide && requested && (pane == null || fitsThreeColumns(pane))

    /** A list and the details of what is chosen in it side by side, the sidebar beside them if it [shows][sidebar]. */
    fun fitsDetail(sidebar: Boolean): Boolean =
        isWide && width >= (if (sidebar) SIDEBAR + DIVIDER else 0f) + LIST + DIVIDER + DETAIL

    companion object {
        /** A menu of pages, not the host list it once was. */
        const val SIDEBAR = 220f
        const val TERMINAL = 400f
        const val FILES = 320f

        /** AI 助手 beside a terminal: wider than the files, as the desktop's. */
        const val ASSISTANT = 360f

        /** A list with details beside it, and the least those take. */
        const val LIST = 380f
        const val DETAIL = 400f
        const val DIVIDER = 1f

        /** Lower than this, a window keeps the phone's tabs however wide. */
        const val LOWEST_WIDE = 480f

        /** Before the window is measured: the phone's. */
        val COMPACT = AppLayout(0f, 0f)
    }
}
