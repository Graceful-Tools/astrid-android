package com.gracefultools.astrid.ui.filters

import com.gracefultools.astrid.FakeCore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FiltersViewModelTest {
    private val options = """{"listId":"virtual:my-tasks","isFiltered":true,"groups":[
        {"field":"filterDueDate","titleKey":"filter.due","picks":[
            {"field":"filterDueDate","value":"all","titleKey":"filter.any","isSelected":false},
            {"field":"filterDueDate","value":"today","titleKey":"filter.due.today","isSelected":true}]},
        {"field":"sortBy","titleKey":"sort","picks":[
            {"field":"sortBy","value":"auto","titleKey":"sort.auto","isSelected":false},
            {"field":"sortBy","value":"priority","titleKey":"sort.priority","isSelected":true}]}]}"""

    @Test
    fun `AATD-41 the sheet is the core's groups, and a pick is the core's setFilter`() = runTest {
        val core = FakeCore().apply { answer("filterOptions", options) }
        val vm = FiltersViewModel(core, "virtual:my-tasks", UnconfinedTestDispatcher())
        assertEquals(listOf("filterDueDate", "sortBy"), vm.state.value.groups.map { it.field })
        vm.pick("filterDueDate", "this_week")
        val sent = core.last("setFilter")!!
        assertEquals(JsonPrimitive("virtual:my-tasks"), sent["listId"])
        assertEquals(JsonPrimitive("filterDueDate"), sent["field"])
        assertEquals(JsonPrimitive("this_week"), sent["value"])
    }

    @Test
    fun `AATD-41 Clear All Filters puts every filter back to its first choice and leaves the sort alone`() = runTest {
        val core = FakeCore().apply { answer("filterOptions", options) }
        val vm = FiltersViewModel(core, "virtual:my-tasks", UnconfinedTestDispatcher())
        vm.clearAll()
        val sets = core.sent.filter { (it["kind"] as JsonPrimitive).content == "setFilter" }
        assertEquals(listOf("filterDueDate" to "all"), sets.map { (it["field"] as JsonPrimitive).content to (it["value"] as JsonPrimitive).content })
        assertTrue(core.kinds().count { it == "filterOptions" } >= 2)
    }

    private fun listOptions(canSet: Boolean) = """{"listId":"l1","isFiltered":true,"canSetDefaultView":$canSet,"followsDefaultView":false,"groups":[
        {"field":"filterDueDate","titleKey":"filter.due","picks":[
            {"field":"filterDueDate","value":"all","titleKey":"filter.any","isSelected":false},
            {"field":"filterDueDate","value":"today","titleKey":"filter.due.today","isSelected":true}]}]}"""

    @Test
    fun `ADEV-699 an admin with a view of their own is offered make-default, which is the core's setListDefaultView`() = runTest {
        val core = FakeCore().apply {
            answer("filterOptions", listOptions(canSet = true))
            answer("list", """{"id":"l1","name":"Home","followsDefaultView":false}""")
        }
        val vm = FiltersViewModel(core, "l1", UnconfinedTestDispatcher())
        assertTrue(vm.state.value.offersMakeDefault)
        vm.makeDefault()
        assertEquals(JsonPrimitive("l1"), core.last("setListDefaultView")!!["listId"])
    }

    @Test
    fun `ADEV-699 make-default is not offered to a member, nor to someone already following the default`() = runTest {
        val member = FakeCore().apply {
            answer("filterOptions", listOptions(canSet = false))
            answer("list", """{"id":"l1","name":"Home","followsDefaultView":false}""")
        }
        assertFalse(FiltersViewModel(member, "l1", UnconfinedTestDispatcher()).state.value.offersMakeDefault)

        val following = FakeCore().apply {
            answer("filterOptions", listOptions(canSet = true).replace("\"followsDefaultView\":false", "\"followsDefaultView\":true"))
            answer("list", """{"id":"l1","name":"Home","followsDefaultView":true}""")
        }
        assertFalse(FiltersViewModel(following, "l1", UnconfinedTestDispatcher()).state.value.offersMakeDefault)
    }

    @Test
    fun `ADEV-699 Clear All Filters returns to the list's default when the list knows one`() = runTest {
        val core = FakeCore().apply {
            answer("filterOptions", listOptions(canSet = false))
            answer("list", """{"id":"l1","name":"Home","followsDefaultView":false}""")
        }
        val vm = FiltersViewModel(core, "l1", UnconfinedTestDispatcher())
        vm.clearAll()
        assertEquals(JsonPrimitive("l1"), core.last("returnToListDefaultView")!!["listId"])
        assertNull(core.last("setFilter"))
    }

    @Test
    fun `ADEV-699 a view of one's own with no filters can still be cleared back to the default`() = runTest {
        val core = FakeCore().apply {
            answer("filterOptions", listOptions(canSet = false).replace("\"isFiltered\":true", "\"isFiltered\":false"))
            answer("list", """{"id":"l1","name":"Home","followsDefaultView":false}""")
        }
        assertTrue(FiltersViewModel(core, "l1", UnconfinedTestDispatcher()).state.value.canClear)
    }

    @Test
    fun `ADEV-699 Clear All Filters clears as before when the server never said whether there is a default`() = runTest {
        val core = FakeCore().apply {
            answer("filterOptions", listOptions(canSet = false))
            answer("list", """{"id":"l1","name":"Home"}""")
        }
        val vm = FiltersViewModel(core, "l1", UnconfinedTestDispatcher())
        vm.clearAll()
        assertNull(core.last("returnToListDefaultView"))
        assertEquals(JsonPrimitive("all"), core.last("setFilter")!!["value"])
    }

    @Test
    fun `ADEV-718 the screen shows the default once the server has answered Clear All Filters`() = runTest {
        // The core keeps the old view until the write's answer brings the default's values.
        val core = FakeCore().apply {
            answer("filterOptions", listOptions(canSet = false))
            answer("list", """{"id":"l1","name":"Home","followsDefaultView":false}""")
        }
        val vm = FiltersViewModel(core, "l1", UnconfinedTestDispatcher())
        vm.clearAll()
        core.answer("filterOptions", """{"listId":"l1","isFiltered":true,"followsDefaultView":true,"groups":[
            {"field":"filterDueDate","titleKey":"filter.due","picks":[
                {"field":"filterDueDate","value":"overdue","titleKey":"filter.due.overdue","isSelected":true}]}]}""")
        core.emit("delivered")
        assertEquals("overdue", vm.state.value.groups.single().picks.single { it.isSelected }.value)
        assertTrue(vm.state.value.followsDefaultView)
    }
}
