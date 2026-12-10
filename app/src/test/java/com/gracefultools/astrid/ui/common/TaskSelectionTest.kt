package com.gracefultools.astrid.ui.common

import com.gracefultools.astrid.FakeCore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ADEV-696 (Android task a272922b): bulk edit by extending the selection. The selection is the
 * core's (`selection` rule); acting on it is one `applySelection`. Touch is Jon's Decision A: a
 * long-press that holds still starts selecting, after which a tap adds or removes.
 */
class TaskSelectionTest {
    private val shown = listOf("a", "b", "c", "d")

    @Test fun `ADEV-696 shift-click extends from the anchor over the displayed rows`() {
        val selection = TaskSelection(FakeCore())
        assertFalse(selection.tap("b", shown))
        assertTrue(selection.tap("d", shown, shift = true))
        assertEquals(listOf("b", "c", "d"), selection.state.value.ids)
        assertEquals("d", selection.state.value.focus)
    }

    @Test fun `ADEV-696 ctrl-click toggles one task in and out`() {
        val selection = TaskSelection(FakeCore())
        selection.tap("a", shown)
        selection.tap("c", shown, ctrl = true)
        assertEquals(listOf("a", "c"), selection.state.value.ids)
        selection.tap("a", shown, ctrl = true)
        assertEquals(listOf("c"), selection.state.value.ids)
    }

    @Test fun `ADEV-696 shift-arrow steps and escape returns to the focused task`() {
        val selection = TaskSelection(FakeCore())
        selection.tap("b", shown)
        selection.step(down = true, displayed = shown)
        assertEquals(listOf("b", "c"), selection.state.value.ids)
        selection.clear()
        assertEquals(listOf("c"), selection.state.value.ids)
        assertFalse(selection.isMulti)
    }

    @Test fun `ADEV-696 a held-still long-press starts touch selecting, then a tap toggles`() {
        val selection = TaskSelection(FakeCore())
        selection.holdStill("b", shown)
        assertTrue(selection.touch.value)
        assertTrue(selection.tap("d", shown))
        assertEquals(listOf("b", "d"), selection.state.value.ids)
        // Taking the last one out ends touch selecting; the next tap opens again.
        selection.tap("b", shown)
        selection.tap("d", shown)
        assertFalse(selection.touch.value)
        assertFalse(selection.tap("a", shown))
    }

    @Test fun `ADEV-696 the targets of an action are the selection only when the task is in it`() {
        val selection = TaskSelection(FakeCore())
        selection.tap("a", shown)
        selection.tap("b", shown, ctrl = true)
        assertEquals(listOf("a", "b"), selection.targetsFor("b"))
        assertEquals(listOf("c"), selection.targetsFor("c"))
    }

    @Test fun `ADEV-696 acting sends one applySelection and keeps the skip notice`() = runTest {
        val core = FakeCore()
        core.answer(
            "applySelection",
            """{"applied":["a"],"skipped":[{"id":"b","reason":"cannotEdit"}],"failed":[],
               "notice":{"skipped":1,"reasons":[{"reason":"cannotEdit","count":1}]}}""",
        )
        val selection = TaskSelection(core)
        selection.apply(listOf("a", "b"), SelectionActions.priority(3))
        val sent = core.last("applySelection")!!
        assertEquals(JsonArray(listOf(JsonPrimitive("a"), JsonPrimitive("b"))), sent["taskIds"])
        val action = sent["action"] as JsonObject
        assertEquals(JsonPrimitive("setPriority"), action["kind"])
        assertEquals(JsonPrimitive(3), action["priority"])
        val notice = selection.notice.value!!
        assertEquals(1, notice.skipped)
        assertEquals(listOf(SelectionReason("cannotEdit", 1)), notice.reasons)
        selection.dismissNotice()
        assertNull(selection.notice.value)
    }

    @Test fun `ADEV-696 a failed write counts in the notice`() = runTest {
        val core = FakeCore()
        core.answer("applySelection", """{"applied":["a"],"skipped":[],"failed":[{"id":"b","error":{"kind":"refused"}}],"notice":null}""")
        val selection = TaskSelection(core)
        selection.apply(listOf("a", "b"), SelectionActions.DELETE)
        assertEquals(SelectionNotice(1, listOf(SelectionReason("failed", 1))), selection.notice.value)
    }

    @Test fun `ADEV-696 a move to Waiting tells the core the column is Waiting`() = runTest {
        val core = FakeCore()
        val selection = TaskSelection(core)
        selection.apply(listOf("a", "b"), SelectionActions.moveToColumn("col-w", waiting = true))
        val action = core.last("applySelection")!!["action"] as JsonObject
        assertEquals(JsonPrimitive("moveToColumn"), action["kind"])
        assertEquals(JsonPrimitive("col-w"), action["columnId"])
        assertEquals(JsonPrimitive(true), action["waiting"])
        assertNull(selection.notice.value)
    }

    @Test fun `ADEV-696 a refresh drops what left the view`() {
        val selection = TaskSelection(FakeCore())
        selection.tap("a", shown)
        selection.tap("c", shown, shift = true)
        selection.refresh(listOf("a", "c", "d"))
        assertEquals(listOf("a", "c"), selection.state.value.ids)
    }
}
