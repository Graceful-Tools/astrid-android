package com.gracefultools.astrid.ui.lists

/**
 * Whether the list header offers List Settings for the list being shown.
 *
 * A saved filter opens them too (ADEV-699). With a list default view (core ADEV-694) a member sees
 * the filter's default, so people can be added to one, and its members live here. Only lists with
 * no list row have none: My Tasks, a board's synthesised columns (core
 * `TaskList::is_synthesised_id`, all `virtual:` ids), and a featured list the reader is not in.
 */
object ListSettingsEntry {
    fun opens(listId: String, isMyTasks: Boolean, isFeatured: Boolean): Boolean =
        !isMyTasks && !isFeatured && !listId.startsWith(SYNTHESISED_PREFIX)

    private const val SYNTHESISED_PREFIX = "virtual:"
}
