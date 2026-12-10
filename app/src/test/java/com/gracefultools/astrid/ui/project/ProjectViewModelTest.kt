package com.gracefultools.astrid.ui.project

import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.ui.tasks.ViewMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ADEV-712 (task 785740dd): a project opens like a list of its lists' tasks (astrid-web
 * docs/specs/PROJECT_VIEW.md, core D78). Everything here is the core's `projectView`; the view model
 * only lays it out and sends what the person did.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProjectViewModelTest {
    private val rows = """[
        {"id":"t1","title":"One","listChips":[{"id":"l1","name":"Web"}]},
        {"id":"t2","title":"Two","listChips":[{"id":"l1","name":"Web"},{"id":"l2","name":"API"},{"id":"x","name":"Elsewhere"}]}]"""

    private val flatList = """{"viewMode":"list","sortBy":null,"grouped":false,"defaultListId":"l1","isFiltered":false,
        "groups":[{"listId":null,"taskIds":["t2","t1"],"columns":[],"chips":{"t1":["l1"],"t2":["l1","l2","x"]}}],
        "rows":$rows}"""

    private val grouped = """{"viewMode":"list","sortBy":"list","grouped":true,"defaultListId":"l1","isFiltered":true,
        "groups":[
          {"listId":"l1","taskIds":["t1","t2"],"columns":[],"chips":{"t1":[],"t2":["l2","x"]}},
          {"listId":"l2","taskIds":["t2"],"columns":[],"chips":{"t2":["l1","x"]}}],
        "rows":$rows}"""

    private val board = """{"viewMode":"board","sortBy":null,"grouped":false,"defaultListId":"l1","isFiltered":false,
        "groups":[{"listId":null,"taskIds":[],"chips":{"t1":["l1"],"t2":["l1","l2"]},"columns":[
          {"id":"todo","name":"To do","kind":"status","taskIds":["t1","t2"]},
          {"id":"done","name":"Done","kind":"done","taskIds":[]}]}],
        "rows":$rows}"""

    private fun vm(core: FakeCore) = ProjectViewModel(core, UnconfinedTestDispatcher())

    @Test
    fun `ADEV-712 a project opens on a phone as the core's project view, not wide`() = runTest {
        val core = FakeCore().apply { answer("projectView", flatList) }
        val vm = vm(core)
        vm.open("p1", mapOf("l1" to "Web", "l2" to "API"))
        val sent = core.last("projectView")!!
        assertEquals(JsonPrimitive("p1"), sent["projectId"])
        assertEquals(JsonPrimitive(false), sent["wide"])
        assertEquals(ViewMode.LIST, vm.mode.value)
        // The flat view is one section with no head, in the core's order.
        val sections = vm.state.value.sections!!
        assertEquals(1, sections.size)
        assertNull(sections[0].title)
        assertEquals(listOf("t2", "t1"), sections[0].rows.map { it.id })
        assertEquals(listOf("t2", "t1"), vm.state.value.rows.map { it.id })
    }

    @Test
    fun `ADEV-712 sorted by List, each list is a section and its own chip is dropped`() = runTest {
        val core = FakeCore().apply { answer("projectView", grouped) }
        val vm = vm(core)
        vm.open("p1", mapOf("l1" to "Web", "l2" to "API"))
        val sections = vm.state.value.sections!!
        assertEquals(listOf("Web", "API"), sections.map { it.title })
        assertEquals(listOf("t1", "t2"), sections[0].rows.map { it.id })
        // A group's chips are the core's: Web's section shows t2's other lists, not Web.
        assertEquals(listOf("API", "Elsewhere"), sections[0].rows[1].listChips.map { it.name })
        assertEquals(emptyList<String>(), sections[0].rows[0].listChips.map { it.name })
        assertEquals(listOf("Web", "Elsewhere"), sections[1].rows[0].listChips.map { it.name })
        // A task in two lists is one row in the flat row list (empty states, counts).
        assertEquals(listOf("t1", "t2"), vm.state.value.rows.map { it.id })
        assertTrue(vm.state.value.filtersOn)
    }

    @Test
    fun `ADEV-712 the board is the core's columns, its cards the core's rows with the group's chips`() = runTest {
        val core = FakeCore().apply { answer("projectView", board) }
        val vm = vm(core)
        vm.open("p1", emptyMap())
        assertEquals(ViewMode.BOARD, vm.mode.value)
        val columns = vm.board.value.board!!.columns
        assertEquals(listOf("To do", "Done"), columns.map { it.name })
        assertEquals(listOf("t1", "t2"), columns[0].cards.map { it.id })
        assertEquals(2, columns[0].total)
        assertEquals(listOf("Web", "API"), columns[0].cards[1].listChips.map { it.name })
    }

    @Test
    fun `ADEV-712 the list-board switch asks for that mode and saves it for this person`() = runTest {
        val core = FakeCore().apply { answer("projectView", flatList) }
        val vm = vm(core)
        vm.open("p1", emptyMap())
        core.answer("projectView", board)
        vm.setMode(ViewMode.BOARD)
        val saved = core.last("saveProjectBoardRows")!!
        assertEquals(JsonPrimitive("p1"), saved["projectId"])
        assertEquals(JsonPrimitive("board"), (saved["view"] as JsonObject)["viewMode"])
        assertEquals(JsonPrimitive("board"), core.last("projectView")!!["viewMode"])
        assertEquals(ViewMode.BOARD, vm.mode.value)
    }

    @Test
    fun `ADEV-712 a quick-added task goes where the core says, into one list`() = runTest {
        val core = FakeCore().apply {
            answer("projectView", flatList)
            answer("projectViewNewTaskList", """{"listId":"l2"}""")
            answer("createTask", """{"id":"new"}""")
        }
        val vm = vm(core)
        vm.open("p1", emptyMap())
        assertEquals("new", vm.create("Write it"))
        assertEquals(JsonPrimitive("p1"), core.last("projectViewNewTaskList")!!["projectId"])
        val created = core.last("createTask")!!
        assertEquals(JsonArray(listOf(JsonPrimitive("l2"))), created["listIds"])
        assertEquals(JsonPrimitive("Write it"), created["title"])
    }

    @Test
    fun `ADEV-712 a card dropped on the flat board is the core's moveProjectViewCard`() = runTest {
        val core = FakeCore().apply { answer("projectView", board) }
        val vm = vm(core)
        vm.open("p1", emptyMap())
        vm.drop("t1", "done", 0)
        val sent = core.last("moveProjectViewCard")!!
        assertEquals(JsonPrimitive("p1"), sent["projectId"])
        assertEquals(JsonPrimitive("t1"), sent["taskId"])
        assertEquals(JsonPrimitive("done"), sent["column"])
        assertEquals(JsonPrimitive(0), sent["index"])
    }

    @Test
    fun `ADEV-712 a task change in one of the project's lists re-reads the view, another list's does not`() = runTest {
        val core = FakeCore().apply { answer("projectView", flatList) }
        val vm = vm(core)
        vm.open("p1", mapOf("l1" to "Web", "l2" to "API"))
        fun reads() = core.kinds().count { it == "projectView" }
        val before = reads()
        core.emit("task", """{"change":"task","id":"t9","listIds":["elsewhere"]}""")
        assertEquals(before, reads())
        core.emit("task", """{"change":"task","id":"t9","listIds":["l2"]}""")
        assertEquals(before + 1, reads())
    }
}
