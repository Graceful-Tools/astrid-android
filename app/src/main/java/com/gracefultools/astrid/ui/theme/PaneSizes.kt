package com.gracefultools.astrid.ui.theme

import androidx.compose.ui.unit.dp
import com.astrid.design.AstridTokens

/**
 * The fixed widths of the app's panes (ADEV-196). iOS sets each by hand and core's tokens have no
 * pane scale yet, so they are named here after the iOS values they match.
 */
object PaneWidth {
    /** iOS messagesRailWidth: what a hidden messages pane leaves, room for its show button. */
    val rail = 48.dp
    /** iOS messagesWidthBesideBoard: narrow beside a board, so its columns get the room. */
    val messagesBesideBoard = 320.dp
    /** The sidebar drawer is about 85% of a phone's width, but never wider than this. */
    val sidebarMax = 360.dp
}

/**
 * The window widths the layout changes at, the same on every client (ADEV-1093; Jon, 2026-12-23):
 * astrid-core `docs/CONTRACTS.md`, "The one size-class definition", read from the iPad.
 */
object SizeClass {
    /**
     * Core's `layout.size-class-regular-min-width`: the narrowest iPad. The pinned core is older than
     * that token, so it is written here until the pin moves (ADEV-1055); SizeClassTokensTest then fails.
     */
    val regularMinWidth = 744.dp
    /** Core's `layout.size-class-wide-min-width`, by the older name it keeps as an alias. */
    val wideMinWidth = AstridTokens.Layout.threeColumnBreakpoint
}
