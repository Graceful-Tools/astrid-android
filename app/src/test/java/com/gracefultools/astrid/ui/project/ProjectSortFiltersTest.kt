package com.gracefultools.astrid.ui.project

import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.ui.filters.FiltersViewModel
import com.gracefultools.astrid.ui.sidebar.SidebarSections
import com.gracefultools.astrid.ui.sidebar.SidebarViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ADEV-712 (task 785740dd): the project view's Sort & Filters (core ADEV-786) and the sidebar's way in. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProjectSortFiltersTest {
    private val options = """{"projectId":"p1","isFiltered":false,"groups":[
        {"field":"sortBy","titleKey":"filter.sort","picks":[
          {"field":"sortBy","value":"auto","titleKey":"sort.auto","isSelected":true},
          {"field":"sortBy","value":"list","titleKey":"sort.list","isSelected":false}]},
        {"field":"filterPriority","titleKey":"filter.priority","picks":[
          {"field":"filterPriority","value":"all","titleKey":"filter.any","isSelected":false},
          {"field":"filterPriority","value":"3","titleKey":"filter.high","isSelected":true}]}]}"""

    @Test
    fun `ADEV-712 a project's Sort & Filters are the core's projectViewFilterOptions, List among the sorts`() = runTest {
        val core = FakeCore().apply { answer("projectViewFilterOptions", options) }
        val vm = FiltersViewModel.forProject(core, "p1", UnconfinedTestDispatcher())
        val sent = core.last("projectViewFilterOptions")!!
        assertEquals(JsonPrimitive("p1"), sent["projectId"])
        assertEquals(JsonPrimitive(false), sent["wide"])
        assertEquals(listOf("auto", "list"), vm.state.value.groups[0].picks.map { it.value })
        // A project is not a list: nothing reads or writes a list for it.
        assertTrue(core.kinds().none { it == "list" || it == "filterOptions" })
    }

    @Test
    fun `ADEV-712 a pick is written back untranslated as the person's saved project view`() = runTest {
        val core = FakeCore().apply { answer("projectViewFilterOptions", options) }
        val vm = FiltersViewModel.forProject(core, "p1", UnconfinedTestDispatcher())
        vm.pick("sortBy", "list")
        val saved = core.last("saveProjectBoardRows")!!
        assertEquals(JsonPrimitive("p1"), saved["projectId"])
        assertEquals(JsonPrimitive("list"), (saved["view"] as JsonObject)["sortBy"])
        assertTrue(core.kinds().none { it == "setFilter" })
    }

    @Test
    fun `ADEV-712 Clear All Filters puts each filter back to its first pick and keeps the sort`() = runTest {
        val core = FakeCore().apply { answer("projectViewFilterOptions", options) }
        val vm = FiltersViewModel.forProject(core, "p1", UnconfinedTestDispatcher())
        vm.clearAll()
        val saves = core.sent.filter { (it["kind"] as JsonPrimitive).content == "saveProjectBoardRows" }
        assertEquals(1, saves.size)
        assertEquals(JsonPrimitive("all"), (saves[0]["view"] as JsonObject)["filterPriority"])
        assertNull((saves[0]["view"] as JsonObject)["sortBy"])
    }

    @Test
    fun `ADEV-712 the sidebar keeps the core's Projects section, each project with its lists`() = runTest {
        val sidebar = """{"myTasks":null,"favorites":[],"lists":[{"id":"l1","name":"Web","projectId":"p1"}],
            "projects":[{"id":"p1","name":"Astrid","color":"#3b82f6","lists":[{"id":"l1","name":"Web","projectId":"p1"}]}]}"""
        val decoded = CoreJson.decodeFromString(SidebarSections.serializer(), sidebar)
        assertEquals("Astrid", decoded.projects!![0].name)
        val core = FakeCore().apply { answer("sidebar", sidebar) }
        val vm = SidebarViewModel(core, UnconfinedTestDispatcher())
        vm.load()
        assertEquals(listOf("Astrid"), vm.state.value.projects.map { it.name })
        vm.selectProject("p1")
        assertEquals("p1", vm.state.value.selectedProject?.id)
        // Choosing a list leaves the project.
        vm.select("l1")
        assertNull(vm.state.value.selectedProject)
    }

    @Test
    fun `ADEV-712 no Project Mode means no Projects section`() = runTest {
        val core = FakeCore().apply { answer("sidebar", """{"lists":[{"id":"l1","name":"Web"}]}""") }
        val vm = SidebarViewModel(core, UnconfinedTestDispatcher())
        vm.load()
        assertEquals(emptyList<String>(), vm.state.value.projects.map { it.id })
    }
}
