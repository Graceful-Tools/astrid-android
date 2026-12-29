package com.gracefultools.astrid.ui.filters

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1453 (task 9c8b1956): "Board state" in Sort & Filters, for a list and for a project. It is
 * the core's `multi` group (core ADEV-1448): each choice is a switch, and a tap writes the value the
 * core gave for it, `null` included.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class BoardStateFilterTest {
    @get:Rule val compose = createComposeRule()

    private val priority = """{"field":"filterPriority","titleKey":"tasks.priority","kind":"single","picks":[
        {"field":"filterPriority","value":"all","titleKey":"lists.all","isSelected":true}]}"""

    private val allShown = """{"field":"filterHiddenStatuses","titleKey":"filter.states.title","kind":"multi","picks":[],"multi":{
        "toggles":[
          {"id":"custom-qa","title":"QA","isShown":true,"value":"custom-qa"},
          {"id":"__done__","title":"Done","isShown":true,"value":"__done__"}],
        "summary":{"titleKey":"filter.states.all","shown":2,"total":2}}}"""

    private val qaHidden = """{"field":"filterHiddenStatuses","titleKey":"filter.states.title","kind":"multi","picks":[],"multi":{
        "toggles":[
          {"id":"custom-qa","title":"QA","isShown":false,"value":null},
          {"id":"ready","title":"Ready","isShown":true,"value":"custom-qa,ready"},
          {"id":"__done__","title":"Done","isShown":true,"value":"custom-qa,__done__"}],
        "summary":{"titleKey":"filter.states.shown","shown":2,"total":3},
        "showAll":{"titleKey":"filter.states.show_all","value":null}}}"""

    private fun options(vararg groups: String, isFiltered: Boolean = false) =
        """{"isFiltered":$isFiltered,"groups":[${groups.joinToString(",")}]}"""

    private fun listVm(core: FakeCore) = FiltersViewModel(core, "l1", UnconfinedTestDispatcher())

    private fun draw(vm: FiltersViewModel) = compose.setContent { AstridTheme { FiltersPanel(vm) } }

    @Test
    fun `ADEV-1453 a list's Board state is a row of switches, and a tap writes the core's value`() {
        val core = FakeCore().apply { answer("filterOptions", options(priority, allShown)) }
        draw(listVm(core))
        compose.onNodeWithText("All states").assertExists()
        compose.onNodeWithText("Board state filter").performClick()
        compose.onNodeWithText("Done").assertIsOn()
        core.answer("filterOptions", options(priority, qaHidden, isFiltered = true))
        compose.onNodeWithText("QA").assertIsOn().performClick()
        compose.waitForIdle()

        val sent = core.last("setFilter")!!
        assertEquals(JsonPrimitive("l1"), sent["listId"])
        assertEquals(JsonPrimitive("filterHiddenStatuses"), sent["field"])
        assertEquals(JsonPrimitive("custom-qa"), sent["value"])
        // Several can be chosen, so the menu stays open, on what the core now says.
        compose.onNodeWithText("QA").assertIsOff()
        compose.onNodeWithText("2 of 3 states").assertExists()
    }

    @Test
    fun `ADEV-1453 showing the last hidden state writes null, not a word for it`() {
        val core = FakeCore().apply { answer("filterOptions", options(qaHidden, isFiltered = true)) }
        draw(listVm(core))
        compose.onNodeWithText("Board state filter").performClick()
        compose.onNodeWithText("QA").performClick()
        compose.waitForIdle()
        assertEquals(JsonNull, core.last("setFilter")!!["value"])
    }

    @Test
    fun `ADEV-1453 a project's Board state is saved in the person's project view, and Show all states clears it`() {
        val core = FakeCore().apply { answer("projectViewFilterOptions", options(qaHidden, isFiltered = true)) }
        draw(FiltersViewModel.forProject(core, "p1", UnconfinedTestDispatcher()))
        compose.onNodeWithText("Board state filter").performClick()
        compose.onNodeWithText("Ready").performClick()
        compose.waitForIdle()
        val hidden = core.last("saveProjectBoardRows")!!
        assertEquals(JsonPrimitive("p1"), hidden["projectId"])
        assertEquals(JsonPrimitive("custom-qa,ready"), (hidden["view"] as JsonObject)["filterHiddenStatuses"])

        compose.onNodeWithText("Show all states").performClick()
        compose.waitForIdle()
        assertEquals(JsonNull, (core.last("saveProjectBoardRows")!!["view"] as JsonObject)["filterHiddenStatuses"])
        assertNull(core.last("setFilter"))
    }

    @Test
    fun `ADEV-1453 one state left shown is said by its own name`() {
        val onlyReady = """{"field":"filterHiddenStatuses","titleKey":"filter.states.title","kind":"multi","picks":[],"multi":{
            "toggles":[],"summary":{"title":"Ready","shown":1,"total":3}}}"""
        draw(listVm(FakeCore().apply { answer("filterOptions", options(onlyReady, isFiltered = true)) }))
        compose.onNodeWithText("Ready").assertExists()
    }

    @Test
    fun `ADEV-1453 Clear All Filters shows every state again`() {
        val core = FakeCore().apply { answer("projectViewFilterOptions", options(priority, qaHidden, isFiltered = true)) }
        FiltersViewModel.forProject(core, "p1", UnconfinedTestDispatcher()).clearAll()
        assertEquals(JsonObject(mapOf("filterHiddenStatuses" to JsonNull)), core.last("saveProjectBoardRows")!!["view"])
    }

    @Test
    fun `ADEV-1453 a group chosen in a way this app does not know is left out, the rest keep the core's order`() {
        val unknown = """{"field":"filterSomething","titleKey":"filter.something","kind":"range","picks":[]}"""
        val core = FakeCore().apply { answer("filterOptions", options(allShown, unknown, priority)) }
        assertEquals(listOf("filterHiddenStatuses", "filterPriority"), listVm(core).state.value.groups.map { it.field })
    }
}
