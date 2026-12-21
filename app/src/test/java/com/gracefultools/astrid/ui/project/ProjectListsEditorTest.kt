package com.gracefultools.astrid.ui.project

import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
 * ADEV-873 (task 2533c6e9), the ADEV-787 follow-up. astrid-web docs/specs/PROJECT_VIEW.md, core D78.
 *
 * 1. Rule 7: the project's lists are chosen and ordered in a board-rows editor (iOS's
 *    `BoardRowsEditor.swift`), and one is marked as the default list — `saveProjectBoardRows
 *    { view: { defaultListId } }`. Which list IS the default (the chosen one, else the first) is the
 *    core's `projectView.defaultListId`, never worked out here.
 * 2. Rule 6: sorted by List, dragging inside a list view section writes that list's order.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProjectListsEditorTest {
    private val names = mapOf("l1" to "Web", "l2" to "API", "l3" to "Docs")

    private fun rowsAnswer(rows: List<String>, defaultListId: String? = null) =
        """{"projectId":"p1","savedListIds":null,"rowListIds":${rows.map { "\"$it\"" }},
            "candidateListIds":["l3"],"canAddRow":true,
            "view":{"viewMode":null,"sortBy":null,"defaultListId":${defaultListId?.let { "\"$it\"" } ?: "null"}},"fromCache":false}"""

    private fun core(defaultListId: String = "l1") = FakeCore().apply {
        answer("projectBoardRows", rowsAnswer(listOf("l1", "l2")))
        answer("projectView", """{"viewMode":"list","defaultListId":"$defaultListId","groups":[],"rows":[]}""")
    }

    private fun editor(core: FakeCore) = ProjectListsEditor(core, "p1", { names[it] }, UnconfinedTestDispatcher())

    @Test
    fun `ADEV-873 the editor shows the project's lists in order, what could be added, and the core's default`() = runTest {
        val core = core(defaultListId = "l2")
        val editor = editor(core)
        editor.load()
        val state = editor.state.value
        assertEquals(listOf("l1" to "Web", "l2" to "API"), state.rows.map { it.id to it.name })
        assertEquals(listOf("l3" to "Docs"), state.candidates.map { it.id to it.name })
        assertTrue(state.canAdd)
        // The default is the core's resolved one (projectView), not the editor's own guess.
        assertEquals("l2", state.defaultListId)
        assertEquals(JsonPrimitive(false), core.last("projectView")!!["wide"])
    }

    @Test
    fun `ADEV-873 marking a list as the default saves it in the person's project view`() = runTest {
        val core = core()
        val editor = editor(core)
        editor.load()
        core.answer("projectView", """{"viewMode":"list","defaultListId":"l2","groups":[],"rows":[]}""")
        editor.makeDefault("l2")
        val sent = core.last("saveProjectBoardRows")!!
        assertEquals(JsonPrimitive("p1"), sent["projectId"])
        assertEquals(JsonPrimitive("l2"), (sent["view"] as JsonObject)["defaultListId"])
        assertNull(sent["listIds"])
        assertEquals("l2", editor.state.value.defaultListId)
    }

    @Test
    fun `ADEV-873 moving a list down saves the whole new order`() = runTest {
        val core = core()
        val editor = editor(core)
        editor.load()
        editor.move("l1", up = false)
        val sent = core.last("saveProjectBoardRows")!!
        assertEquals(JsonArray(listOf(JsonPrimitive("l2"), JsonPrimitive("l1"))), sent["listIds"])
    }

    @Test
    fun `ADEV-873 adding and removing a list are the core's addListId and removeListId`() = runTest {
        val core = core()
        val editor = editor(core)
        editor.load()
        core.answer("saveProjectBoardRows", rowsAnswer(listOf("l1", "l2", "l3")))
        editor.add("l3")
        assertEquals(JsonPrimitive("l3"), core.last("saveProjectBoardRows")!!["addListId"])
        assertEquals(listOf("l1", "l2", "l3"), editor.state.value.rows.map { it.id })
        editor.remove("l2")
        assertEquals(JsonPrimitive("l2"), core.last("saveProjectBoardRows")!!["removeListId"])
    }

    @Test
    fun `ADEV-873 a save that fails says so, and the rows stay as they were`() = runTest {
        val core = core()
        val editor = editor(core)
        editor.load()
        core.answer("saveProjectBoardRows") { throw CoreFailure(FailureKind.OFFLINE, "no network") }
        editor.makeDefault("l2")
        assertTrue(editor.state.value.saveFailed)
        assertEquals("l1", editor.state.value.defaultListId)
        assertEquals(listOf("l1", "l2"), editor.state.value.rows.map { it.id })
        core.answer("saveProjectBoardRows", rowsAnswer(listOf("l1", "l2")))
        editor.makeDefault("l2")
        assertFalse(editor.state.value.saveFailed)
    }

    // ─── Rule 6 in the list view's sections ───────────────────────────────────────────────────────

    private val grouped = """{"viewMode":"list","sortBy":"list","grouped":true,"defaultListId":"l1","isFiltered":false,
        "groups":[
          {"listId":"l1","taskIds":["t1","t2"],"chips":{},"columns":[]},
          {"listId":"l2","taskIds":["t2","t3","t4"],"chips":{},"columns":[]}],
        "rows":[{"id":"t1","title":"One"},{"id":"t2","title":"Two"},{"id":"t3","title":"Three"},{"id":"t4","title":"Four"}]}"""

    @Test
    fun `ADEV-873 a row dragged inside a list view section writes that list's order`() = runTest {
        val core = FakeCore().apply { answer("projectView", grouped) }
        val vm = ProjectViewModel(core, UnconfinedTestDispatcher())
        vm.open("p1", names)
        // API's section is t2, t3, t4: t4 dropped at the top (index 0 among the others).
        vm.reorderInSection("l2", "t4", 0)
        val sent = core.last("setManualOrder")!!
        assertEquals(JsonPrimitive("l2"), sent["listId"])
        assertEquals(JsonArray(listOf("t4", "t2", "t3").map(::JsonPrimitive)), sent["order"])
        // Never a status change, and never another list.
        assertNull(core.last("moveProjectViewCard"))
    }

    @Test
    fun `ADEV-873 the section order is the section's rows with the carried one at its new place`() {
        val section = com.gracefultools.astrid.ui.tasks.RowSection(
            listId = "l1", title = "Web",
            rows = listOf("a", "b", "c").map { com.gracefultools.astrid.model.TaskRow(id = it) },
        )
        assertEquals(listOf("b", "c", "a"), ProjectViewLayout.sectionOrder(section, "a", 2))
        assertEquals(listOf("c", "a", "b"), ProjectViewLayout.sectionOrder(section, "c", 0))
        // Out of range clamps to the ends; a task not in the section changes nothing.
        assertEquals(listOf("b", "c", "a"), ProjectViewLayout.sectionOrder(section, "a", 9))
        assertNull(ProjectViewLayout.sectionOrder(section, "zz", 0))
    }

    @Test
    fun `ADEV-873 a section with no list (the flat view) has no reorder`() = runTest {
        val core = FakeCore().apply {
            answer("projectView", """{"viewMode":"list","sortBy":null,"grouped":false,"groups":[{"listId":null,"taskIds":["t1","t2"]}],
                "rows":[{"id":"t1","title":"One"},{"id":"t2","title":"Two"}]}""")
        }
        val vm = ProjectViewModel(core, UnconfinedTestDispatcher())
        vm.open("p1", names)
        assertFalse(vm.state.value.sections!!.single().canReorder)
    }
}
