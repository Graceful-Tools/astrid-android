package com.gracefultools.astrid.ui.tasks

import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaskListViewModelTest {
    private val rows = """{"total":2,"offset":0,"rows":[
        {"id":"t1","title":"Water plants","priority":2,"due":{"key":"today"}},
        {"id":"t2","title":"Call mum","completed":false}]}"""

    private fun vm(core: FakeCore) = TaskListViewModel(core, UnconfinedTestDispatcher(), locale = { "en-US" })

    @Test
    fun `AATD-8 opening a list draws the core's rows`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        assertEquals(listOf("t1", "t2"), vm.state.value.rows.map { it.id })
        assertEquals(JsonPrimitive("l1"), core.last("rowsForList")!!["listId"])
    }

    @Test
    fun `AATD-8 completing goes through completeTask, never updateTask`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        vm.setCompleted("t1", true)
        val sent = core.last("completeTask")!!
        assertEquals(JsonPrimitive("t1"), sent["taskId"])
        assertEquals(JsonPrimitive(true), sent["completed"])
        assertFalse(core.kinds().contains("updateTask"))
    }

    @Test
    fun `AATD-8 a refused completion flips back and says why`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("completeTask") { throw CoreFailure(FailureKind.REFUSED, "not allowed") }
        }
        val vm = vm(core)
        vm.open("l1")
        // The reload after the refusal answers the core's truth; make it say "not completed".
        vm.setCompleted("t1", true)
        assertFalse(vm.state.value.rows.first { it.id == "t1" }.completed)
        assertEquals("not allowed", vm.state.value.error)
    }

    @Test
    fun `AATD-8 an offline completion is not an error`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("completeTask") { throw CoreFailure(FailureKind.OFFLINE, "no network") }
        }
        val vm = vm(core)
        vm.open("l1")
        vm.setCompleted("t1", true)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `AATD-8 quick add files into the open list and lets the core parse the words`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        assertNotNull(vm.create("  Call mum tomorrow #home  "))
        val sent = core.last("createTask")!!
        assertEquals(JsonPrimitive("Call mum tomorrow #home"), sent["title"])
        assertEquals(JsonArray(listOf(JsonPrimitive("l1"))), sent["listIds"])
        assertEquals(JsonPrimitive(true), sent["quickAdd"])
        assertEquals(JsonPrimitive("en-US"), sent["locale"])
    }

    @Test
    fun `AATD-8 quick add in My Tasks files into no list, and a blank title makes nothing`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("my-tasks", isVirtual = true)
        assertNull(vm.create("   "))
        assertFalse(core.kinds().contains("createTask"))
        vm.create("Something")
        assertEquals(JsonArray(emptyList()), core.last("createTask")!!["listIds"])
    }

    @Test
    fun `AATD-10 a change from the core re-reads the open list`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        val before = core.kinds().count { it == "rowsForList" }
        core.emit("synced")
        assertEquals(before + 1, core.kinds().count { it == "rowsForList" })
    }

    private fun FakeCore.reads() = kinds().count { it == "rowsForList" }

    private fun filterOptions(listId: String, on: Boolean) = """{"listId":"$listId","isFiltered":$on,"groups":[]}"""

    @Test
    fun `ADEV-739 the header says filters are on when the core's filterOptions says the list is filtered`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("filterOptions", filterOptions("l1", on = true))
        }
        val vm = vm(core)
        vm.open("l1")
        assertTrue(vm.state.value.filtersOn)
        assertEquals(JsonPrimitive("l1"), core.last("filterOptions")!!["listId"])
    }

    @Test
    fun `ADEV-739 an unfiltered list carries no mark, and a list that cannot answer carries none either`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("filterOptions", filterOptions("l1", on = false))
        }
        val vm = vm(core)
        vm.open("l1")
        assertFalse(vm.state.value.filtersOn)
        core.answer("filterOptions") { throw CoreFailure(FailureKind.REFUSED, "no such list") }
        vm.open("l2")
        assertFalse(vm.state.value.filtersOn)
    }

    @Test
    fun `ADEV-739 coming back from list settings re-reads the mark, because a local setFilter raises no change`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("filterOptions", filterOptions("l1", on = false))
        }
        val vm = vm(core)
        vm.open("l1")
        core.answer("filterOptions", filterOptions("l1", on = true))
        vm.refreshFilterMark()
        assertTrue(vm.state.value.filtersOn)
        // …and cleared again
        core.answer("filterOptions", filterOptions("l1", on = false))
        vm.refreshFilterMark()
        assertFalse(vm.state.value.filtersOn)
    }

    @Test
    fun `ADEV-739 a list change re-reads the mark, as when the list's default view is set elsewhere`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("filterOptions", filterOptions("l1", on = false))
        }
        val vm = vm(core)
        vm.open("l1")
        core.answer("filterOptions", filterOptions("l1", on = true))
        core.emit("list", """{"change":"list","id":"l1"}""")
        assertTrue(vm.state.value.filtersOn)
    }

    @Test
    fun `ADEV-739 opening another list drops the last list's mark at once`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("filterOptions", filterOptions("l1", on = true))
        }
        val vm = vm(core)
        vm.open("l1")
        assertTrue(vm.state.value.filtersOn)
        core.answer("filterOptions", "null")
        vm.open("l2")
        assertFalse(vm.state.value.filtersOn)
    }

    @Test
    fun `AATD-113 a task change in another list reads nothing`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        val before = core.reads()
        core.emit("task", """{"change":"task","id":"t9","listIds":["l2","l3"]}""")
        assertEquals(before, core.reads())
    }

    @Test
    fun `AATD-113 a task change naming the open list re-reads it`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        val before = core.reads()
        core.emit("task", """{"change":"task","id":"t9","listIds":["l2","l1"]}""")
        assertEquals(before + 1, core.reads())
    }

    @Test
    fun `AATD-113 a task change naming no list re-reads, because empty means could not say`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        val before = core.reads()
        core.emit("task", """{"change":"task","id":"t9","listIds":[]}""")
        core.emit("task", """{"change":"task","id":"t9"}""")
        assertEquals(before + 2, core.reads())
    }

    @Test
    fun `AATD-113 a virtual list is in no task's listIds, so every task change re-reads it`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("my-tasks", isVirtual = true)
        val before = core.reads()
        core.emit("task", """{"change":"task","id":"t9","listIds":["l2"]}""")
        assertEquals(before + 1, core.reads())
    }

    @Test
    fun `AATD-8 a task added in My Tasks is assigned as the core's quick-add default says, so it stays in My Tasks`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("quickAddDefaults", """{"assigneeId":"u-me","priority":0}""")
        }
        val vm = vm(core)
        vm.open("virtual:my-tasks", isVirtual = true)
        vm.create("Buy milk")
        assertEquals(JsonPrimitive("virtual:my-tasks"), core.last("quickAddDefaults")!!["listId"])
        assertEquals(JsonPrimitive("u-me"), core.last("createTask")!!["assigneeId"])
    }

    @Test
    fun `AATD-8 in a real list the core applies the list's own defaults, so nothing is asserted`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", rows) }
        val vm = vm(core)
        vm.open("l1")
        vm.create("Buy milk")
        // quickAddDefaults is asked for the control's face (AATD-37); the create still says nothing.
        assertNull(core.last("createTask")!!["assigneeId"])
        assertNull(core.last("createTask")!!["priority"])
    }

    @Test
    fun `AATD-37 a priority and an assignee picked in quick add are sent as chosen, the words decide otherwise`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("quickAddDefaults", """{"priority":0,"assigneeId":"u-me","leading":{"kind":"checkbox"},"options":[]}""")
        }
        val vm = vm(core)
        vm.open("l1")
        vm.create("Plain")
        assertNull(core.last("createTask")!!["priority"])
        vm.choosePriority(3)
        vm.chooseAssignee(null)
        assertEquals(JsonPrimitive(3), core.last("quickAddDefaults")!!["priority"])
        vm.create("Urgent")
        val sent = core.last("createTask")!!
        assertEquals(JsonPrimitive(3), sent["priority"])
        assertEquals(JsonPrimitive("unassigned"), sent["assigneeId"])
    }

    @Test
    fun `AATD-37 the plus opens what it made - create answers the new task's id`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("createTask", """{"id":"temp_1","title":"New"}""")
        }
        val vm = vm(core)
        vm.open("l1")
        assertEquals("temp_1", vm.create("New"))
    }

    @Test
    fun `AATD-42 a drop on a row asks the core to nest, and a line drop in manual sort writes the order`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", """{"total":3,"offset":0,"sortBy":"manual","rows":[{"id":"a"},{"id":"b"},{"id":"c"}]}""") }
        val vm = vm(core)
        vm.open("l1")
        vm.drop("c", "row", targetId = "a")
        assertEquals(JsonPrimitive("a"), core.last("nestTask")!!["targetId"])
        assertFalse(core.kinds().contains("setManualOrder"))
        vm.drop("c", "line", insertAt = 0)
        assertEquals(
            JsonArray(listOf("c", "a", "b").map { JsonPrimitive(it) }),
            core.last("setManualOrder")!!["order"],
        )
    }

    @Test
    fun `AATD-42 outside manual sort a line drop only promotes, it never reorders`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", """{"total":2,"offset":0,"sortBy":"auto","rows":[{"id":"a"},{"id":"b"}]}""") }
        val vm = vm(core)
        vm.open("l1")
        vm.drop("b", "line", insertAt = 0)
        assertTrue(core.kinds().contains("nestTask"))
        assertFalse(core.kinds().contains("setManualOrder"))
    }

    @Test
    fun `AATD-37 quick add follows the core's canAddTasks`() = runTest {
        val core = FakeCore().apply { answer("rowsForList", """{"total":0,"offset":0,"rows":[],"canAddTasks":false}""") }
        val vm = vm(core)
        vm.open("l1")
        assertFalse(vm.state.value.canAdd)
    }

    @Test
    fun `AATD-98 picking Waiting from a row's status picker asks for its condition`() = runTest {
        val core = FakeCore().apply {
            answer("taskStatusOptions", """{"current":"doing","columns":[{"id":"doing","name":"Doing","isCurrent":true},{"id":"waiting","name":"Waiting"}]}""")
            answer("setTaskStatus") { _ -> throw com.gracefultools.astrid.core.CoreFailure(com.gracefultools.astrid.core.FailureKind.REFUSED, "Waiting needs a date or a task", code = "WAITING_NEEDS_CONDITION") }
        }
        val vm = vm(core)
        vm.leading(com.gracefultools.astrid.model.TaskRow(id = "t1", title = "Ship", action = "openPicker"))
        vm.pickStatus("waiting")
        assertEquals(null, vm.state.value.error)
        assertEquals("t1", vm.waiting.state.value.request?.taskId)
    }

    @Test
    fun `ADEV-150 the status picker's Mark as done row completes the task it opened on, and closes`() = runTest {
        val core = FakeCore().apply { answer("taskStatusOptions", """{"current":"ready","columns":[]}""") }
        val vm = vm(core)
        vm.leading(com.gracefultools.astrid.model.TaskRow(id = "t9", title = "Theirs", action = "openPicker"))
        vm.completeFromPicker()
        assertEquals(null, vm.state.value.statusPicker)
        assertEquals(kotlinx.serialization.json.JsonPrimitive("t9"), core.last("completeTask")!!["taskId"])
        assertEquals(kotlinx.serialization.json.JsonPrimitive(true), core.last("completeTask")!!["completed"])
    }

    @Test
    fun `ADEV-1383 opening the quick-add picker asks about this list's agents, then reads the options again`() = runTest {
        val core = FakeCore().apply {
            answer("rowsForList", rows)
            answer("quickAddDefaults", """{"assigneeId":"u-me","priority":0}""")
        }
        val vm = vm(core)
        vm.open("l1")
        core.sent.clear()
        vm.openQuickAdd()
        val asked = core.last("searchUsers")!!
        assertEquals(JsonPrimitive(true), asked["includeAgents"])
        assertEquals("""["l1"]""", asked["listIds"].toString())
        assertEquals(listOf("searchUsers", "quickAddDefaults"), core.kinds())
        // My Tasks is no list the server knows: it is asked for the agents of no list in particular.
        vm.open("virtual:my-tasks", isVirtual = true)
        vm.openQuickAdd()
        assertEquals("[]", core.last("searchUsers")!!["listIds"].toString())
    }
}
