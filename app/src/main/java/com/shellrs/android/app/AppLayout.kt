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
        get() = isWide && width >= SIDEBAR + TERMINAL + FILES + 2 * DIVIDER

    /** A terminal and its files side by side, the sidebar put away. */
    val fitsFilesBesideTerminal: Boolean
        get() = isWide && width >= TERMINAL + FILES + DIVIDER

    /** Whether the sidebar shows: asked for, and with room for it beside the files where they show. */
    fun showsSidebar(requested: Boolean, filesShown: Boolean): Boolean =
        isWide && requested && (!filesShown || fitsThreeColumns)

    companion object {
        /** A menu of pages, not the host list it once was. */
        const val SIDEBAR = 220f
        const val TERMINAL = 400f
        const val FILES = 320f
        const val DIVIDER = 1f

        /** Lower than this, a window keeps the phone's tabs however wide. */
        const val LOWEST_WIDE = 480f

        /** Before the window is measured: the phone's. */
        val COMPACT = AppLayout(0f, 0f)
    }
}
