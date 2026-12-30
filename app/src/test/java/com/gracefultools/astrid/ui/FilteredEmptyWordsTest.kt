package com.gracefultools.astrid.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.gracefultools.astrid.AppGraph
import com.gracefultools.astrid.DeepLinks
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.Preferences
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.ui.search.SearchScreen
import com.gracefultools.astrid.ui.search.SearchViewModel
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1521 (task dbd1bce5; core ADEV-1518): tasks that a filter or a search hides are not an empty
 * list. The words are the core's `emptyState` rule's; a list with no tasks keeps its own, filter or not.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp", sdk = [35])
class FilteredEmptyWordsTest {
    @get:Rule val compose = createComposeRule()

    /** How many tasks each list holds with nothing narrowing it; what is drawn is always none. */
    private val held = mutableMapOf<String, Int>()

    private val core = FakeCore().apply {
        answer(
            "sidebar",
            """{"myTasks":{"id":"virtual:my-tasks","name":"My Tasks","isVirtual":true},
                "lists":[{"id":"l1","name":"Groceries","ownerId":"me","listMembers":[{"userId":"me"},{"userId":"u2"}]}],
                "projects":[{"id":"p1","name":"Orchard","color":"#3b82f6","lists":[{"id":"l2","name":"Trees","projectId":"p1"},{"id":"l3","name":"Tools","projectId":"p1"}]}]}""",
        )
        // The core's own shape: My Tasks' window does not count its priorities as a filter (ADEV-1523).
        answer("rowsForList") { sent ->
            val id = (sent["listId"] as JsonPrimitive).content
            val unnarrowed = sent["list"] is JsonObject || sent["myTasks"] is JsonObject
            val total = if (unnarrowed) held[id] ?: 0 else 0
            CoreJson.parseToJsonElement("""{"total":$total,"rows":[],"isFiltered":${!unnarrowed && id != "virtual:my-tasks"}}""")
        }
        answer(
            "projectView",
            """{"viewMode":"list","sortBy":null,"grouped":false,"defaultListId":"l2","isFiltered":true,
                "groups":[{"listId":null,"taskIds":[],"chips":{},"columns":[]}],"rows":[]}""",
        )
    }

    private fun show() {
        val graph = AppGraph(core, CoroutineScope(Dispatchers.Main), Preferences(ApplicationProvider.getApplicationContext()))
        compose.setContent { AstridTheme { AppRoot(graph, onSignedOut = {}, onDeepLink = DeepLinks()) } }
        compose.waitForIdle()
    }

    private fun open(name: String) {
        compose.onNodeWithContentDescription("Open the sidebar").performClick()
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    /** [words] are on screen, and none of the other lines this class knows. */
    private fun says(words: String) {
        compose.waitForIdle()
        assertEquals(listOf(words), listOf(FILTERED, CAUGHT_UP, SHARED, PROJECT).filter { count(it) > 0 })
    }

    @Test
    fun `ADEV-1521 My Tasks with every task hidden says to change the filters`() {
        held["virtual:my-tasks"] = 3
        show()
        says(FILTERED)
    }

    @Test
    fun `ADEV-1521 My Tasks with no tasks says so in its own words`() {
        show()
        says(CAUGHT_UP)
    }

    @Test
    fun `ADEV-1521 a list whose filters hide every task says to change them`() {
        held["l1"] = 2
        show()
        open("Groceries")
        says(FILTERED)
    }

    @Test
    fun `ADEV-1521 a list with no tasks keeps its own words with a filter on`() {
        show()
        open("Groceries")
        says(SHARED)
    }

    @Test
    fun `ADEV-1521 a project whose filters hide every list's tasks says to change them`() {
        held["l3"] = 1
        show()
        open("Orchard")
        says(FILTERED)
    }

    @Test
    fun `ADEV-1521 a project with no tasks keeps its own words with a filter on`() {
        show()
        open("Orchard")
        says(PROJECT)
    }

    @Test
    fun `ADEV-1521 a search that finds nothing says to change the search`() {
        core.answer("searchTasks", """{"rows":[]}""")
        val vm = SearchViewModel(core, debounceMs = 0)
        compose.setContent { AstridTheme { SearchScreen(vm, onBack = {}, onOpenTask = {}) } }
        compose.runOnIdle { vm.setQuery("zebra") }
        says(FILTERED)
    }

    private companion object {
        const val FILTERED = "No matching tasks! Try changing your filters or search."
        const val CAUGHT_UP = "You're all caught up! No tasks assigned to you right now. Time to relax!"
        const val SHARED = "Start collaborating! Add a task to get this shared list going."
        const val PROJECT = "Nothing in this project yet! Add a task to get it going."
    }
}
