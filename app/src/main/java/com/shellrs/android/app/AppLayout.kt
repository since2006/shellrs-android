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

    /** A terminal and its files side by side, the sidebar put away. */
    val fitsFilesBesideTerminal: Boolean
        get() = fitsBesideTerminal(FILES)

    /** A terminal and a pane [pane] wide beside it, the sidebar put away. */
    fun fitsBesideTerminal(pane: Float): Boolean = isWide && width >= TERMINAL + pane + DIVIDER

    /**
     * What of the sidebar shows: as the user has it, [full] or its icons alone; and beside a terminal
     * with a pane [pane] wide, as much of that as they leave room for, down to nothing.
     */
    fun sidebar(full: Boolean, pane: Float?): SidebarSize {
        val asked = if (full) SidebarSize.FULL else SidebarSize.RAIL
        val room = when {
            !isWide -> 0f
            pane == null -> width
            else -> width - TERMINAL - DIVIDER - pane
        }
        return when {
            room >= asked.width + DIVIDER -> asked
            room >= RAIL + DIVIDER -> SidebarSize.RAIL
            else -> SidebarSize.HIDDEN
        }
    }

    /**
     * How wide a list is with the details of what is chosen in it beside it and [sidebar] before it:
     * as designed, or less for the details to have what they need; null where there is not room for both.
     */
    fun listBesideDetail(sidebar: SidebarSize): Float? {
        val before = if (sidebar == SidebarSize.HIDDEN) 0f else sidebar.width + DIVIDER
        val room = width - before - DIVIDER - DETAIL
        return if (isWide && room >= LIST_LEAST) minOf(room, LIST) else null
    }

    companion object {
        /** A menu of pages, not the host list it once was; and that menu's icons alone. */
        const val SIDEBAR = 220f
        const val RAIL = 64f
        const val TERMINAL = 400f
        const val FILES = 320f

        /** AI 助手 beside a terminal: wider than the files, as the desktop's. */
        const val ASSISTANT = 360f

        /** A list with details beside it, the least it makes do with for them, and the least those take. */
        const val LIST = 380f
        const val LIST_LEAST = 320f
        const val DETAIL = 400f
        const val DIVIDER = 1f

        /** Lower than this, a window keeps the phone's tabs however wide. */
        const val LOWEST_WIDE = 480f

        /** Before the window is measured: the phone's. */
        val COMPACT = AppLayout(0f, 0f)
    }
}

/** How much of a wide window's sidebar shows: with the pages' names, their icons alone, or nothing. */
enum class SidebarSize(val width: Float) {
    FULL(AppLayout.SIDEBAR),
    RAIL(AppLayout.RAIL),
    HIDDEN(0f),
}
