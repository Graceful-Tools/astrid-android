package com.gracefultools.astrid.ui.project

import com.gracefultools.astrid.FakeCore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ADEV-787 (task 7b8c9661), the ADEV-712 follow-up: the project board sorted by List draws each
 * list as a section inside the column, a drop there is that list's reorder (spec rule 6,
 * `moveProjectViewCard { groupListId, index }`), and the composer says where a new task goes
 * (rule 7, `projectViewNewTaskList`). astrid-web docs/specs/PROJECT_VIEW.md, core D78.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProjectViewSectionsTest {
    private val rows = """[
        {"id":"t1","title":"One","listChips":[{"id":"l1","name":"Web"}]},
        {"id":"t2","title":"Two","listChips":[{"id":"l1","name":"Web"},{"id":"l2","name":"API"}]},
        {"id":"t3","title":"Three","listChips":[{"id":"l2","name":"API"}]},
        {"id":"t4","title":"Four","listChips":[{"id":"l2","name":"API"}]}]"""

    // Sorted by List: Web holds t1, t2; API holds t2 (again), t3, t4. All but t4 are to do.
    private val groupedBoard = """{"viewMode":"board","sortBy":"list","grouped":true,"defaultListId":"l1","isFiltered":false,
        "groups":[
          {"listId":"l1","taskIds":["t1","t2"],"chips":{"t1":[],"t2":["l2"]},"columns":[
            {"id":"todo","name":"To do","kind":"status","taskIds":["t1","t2"]},
            {"id":"done","name":"Done","kind":"done","taskIds":[]}]},
          {"listId":"l2","taskIds":["t2","t3","t4"],"chips":{"t2":["l1"],"t3":[],"t4":[]},"columns":[
            {"id":"todo","name":"To do","kind":"status","taskIds":["t2","t3"]},
            {"id":"done","name":"Done","kind":"done","taskIds":["t4"]}]}],
        "rows":$rows}"""

    private val flatBoard = """{"viewMode":"board","sortBy":null,"grouped":false,"defaultListId":"l1","isFiltered":false,
        "groups":[{"listId":null,"taskIds":[],"chips":{},"columns":[
          {"id":"todo","name":"To do","kind":"status","taskIds":["t1","t3"]},
          {"id":"done","name":"Done","kind":"done","taskIds":[]}]}],
        "rows":$rows}"""

    private val names = mapOf("l1" to "Web", "l2" to "API")

    private fun vm(core: FakeCore) = ProjectViewModel(core, UnconfinedTestDispatcher())

    @Test
    fun `ADEV-787 sorted by List, a board column draws each list as a section with its name`() = runTest {
        val core = FakeCore().apply { answer("projectView", groupedBoard) }
        val vm = vm(core)
        vm.open("p1", names)
        val todo = vm.board.value.board!!.columns.first { it.id == "todo" }
        assertEquals(listOf("Web", "API"), todo.sections.map { it.title })
        assertEquals(listOf("l1", "l2"), todo.sections.map { it.listId })
        // A card once (Compose keys it by id): t2 stays under the first list it is in.
        assertEquals(listOf("t1", "t2"), todo.sections[0].taskIds)
        assertEquals(listOf("t3"), todo.sections[1].taskIds)
        assertEquals(listOf("t1", "t2", "t3"), todo.cards.map { it.id })
        // A list with no card in a column has no head there.
        val done = vm.board.value.board!!.columns.first { it.id == "done" }
        assertEquals(listOf("API"), done.sections.map { it.title })
    }

    @Test
    fun `ADEV-787 the flat board has no sections`() = runTest {
        val core = FakeCore().apply { answer("projectView", flatBoard) }
        val vm = vm(core)
        vm.open("p1", names)
        assertTrue(vm.board.value.board!!.columns.all { it.sections.isEmpty() })
    }

    @Test
    fun `ADEV-787 a drop inside a section is that list's reorder, at its place among that list's cards`() = runTest {
        val core = FakeCore().apply { answer("projectView", groupedBoard) }
        val vm = vm(core)
        vm.open("p1", names)
        // t3 lifted, dropped at the top of the column (before t1): first among API's cards there.
        vm.drop("t3", "todo", 0)
        val sent = core.last("moveProjectViewCard")!!
        assertEquals(JsonPrimitive("l2"), sent["groupListId"])
        assertEquals(JsonPrimitive("todo"), sent["column"])
        assertEquals(JsonPrimitive(0), sent["index"])
        // t1 lifted, dropped after t2 (the column without t1 is t2, t3; index 1): second in Web.
        vm.drop("t1", "todo", 1)
        val again = core.last("moveProjectViewCard")!!
        assertEquals(JsonPrimitive("l1"), again["groupListId"])
        assertEquals(JsonPrimitive(1), again["index"])
    }

    @Test
    fun `ADEV-787 a drop on another column keeps the card in its own list's section`() = runTest {
        val core = FakeCore().apply { answer("projectView", groupedBoard) }
        val vm = vm(core)
        vm.open("p1", names)
        // t1 (Web) onto Done below t4 (API): Web has no card in Done, so it is Web's first there.
        vm.drop("t1", "done", 1)
        val sent = core.last("moveProjectViewCard")!!
        assertEquals(JsonPrimitive("l1"), sent["groupListId"])
        assertEquals(JsonPrimitive("done"), sent["column"])
        assertEquals(JsonPrimitive(0), sent["index"])
    }

    @Test
    fun `ADEV-787 a drop on the flat board sends no group, as before`() = runTest {
        val core = FakeCore().apply { answer("projectView", flatBoard) }
        val vm = vm(core)
        vm.open("p1", names)
        vm.drop("t3", "todo", 0)
        val sent = core.last("moveProjectViewCard")!!
        assertTrue(sent["groupListId"] == null || sent["groupListId"] == JsonNull)
        assertEquals(JsonPrimitive(0), sent["index"])
    }

    @Test
    fun `ADEV-787 the composer names the list a new task goes to`() = runTest {
        val core = FakeCore().apply {
            answer("projectView", flatBoard)
            answer("projectViewNewTaskList", """{"listId":"l2"}""")
        }
        val vm = vm(core)
        vm.open("p1", names)
        assertEquals("API", vm.state.value.newTaskListName)
        assertEquals(JsonPrimitive("p1"), core.last("projectViewNewTaskList")!!["projectId"])
    }

    @Test
    fun `ADEV-787 with no list to add to, the composer keeps its plain words`() = runTest {
        val core = FakeCore().apply {
            answer("projectView", flatBoard)
            answer("projectViewNewTaskList", """{"listId":null}""")
        }
        val vm = vm(core)
        vm.open("p1", names)
        assertNull(vm.state.value.newTaskListName)
    }
}
