package com.gracefultools.astrid.ui.lists

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListSettingsEntryTest {
    @Test
    fun `ADEV-699 a saved filter opens its settings, so people can be added to it`() {
        assertTrue(ListSettingsEntry.opens(listId = "saved-1", isMyTasks = false, isFeatured = false))
    }

    @Test
    fun `ADEV-699 My Tasks, a board's synthesised column and a featured list still have no settings`() {
        assertFalse(ListSettingsEntry.opens(listId = "virtual:my-tasks", isMyTasks = true, isFeatured = false))
        assertFalse(ListSettingsEntry.opens(listId = "virtual:inbox", isMyTasks = false, isFeatured = false))
        assertFalse(ListSettingsEntry.opens(listId = "public-1", isMyTasks = false, isFeatured = true))
    }
}
