package com.gracefultools.astrid.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1537 (task f89b3542; core ADEV-1533): an empty list or project does not ask somebody who may
 * only read it for a task. The words and the add box follow one answer, the core's `canAddTasks`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp", sdk = [35])
class ReadOnlyEmptyWordsTest {
    @get:Rule val compose = createComposeRule()

    /** The lists this reader may not add to. */
    private val readOnly = mutableSetOf<String>()

    private val core = FakeCore().apply {
        answer(
            "sidebar",
            """{"myTasks":{"id":"virtual:my-tasks","name":"My Tasks","isVirtual":true},
                "lists":[{"id":"l1","name":"Groceries","ownerId":"u2","listMembers":[{"userId":"me"},{"userId":"u2"}]}],
                "projects":[{"id":"p1","name":"Orchard","color":"#3b82f6","lists":[{"id":"l2","name":"Trees","projectId":"p1"},{"id":"l3","name":"Tools","projectId":"p1"}]}]}""",
        )
        answer("rowsForList") { sent ->
            val id = (sent["listId"] as JsonPrimitive).content
            CoreJson.parseToJsonElement("""{"total":0,"rows":[],"canAddTasks":${id !in readOnly}}""")
        }
        answer(
            "projectView",
            """{"viewMode":"list","sortBy":null,"grouped":false,"defaultListId":"l2",
                "groups":[{"listId":null,"taskIds":[],"chips":{},"columns":[]}],"rows":[]}""",
        )
        answer("projectViewNewTaskList", """{"listId":"l2"}""")
    }

    private fun open(name: String) {
        val graph = AppGraph(core, CoroutineScope(Dispatchers.Main), Preferences(ApplicationProvider.getApplicationContext()))
        compose.setContent { AstridTheme { AppRoot(graph, onSignedOut = {}, onDeepLink = DeepLinks()) } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Open the sidebar").performClick()
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
    }

    /** [words] are on screen and none of the other lines here, with the add box or without it. */
    private fun says(words: String, addBox: Boolean) {
        assertEquals(
            listOf(words),
            listOf(READ_ONLY, SHARED, PROJECT).filter { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() },
        )
        assertEquals(if (addBox) 1 else 0, compose.onAllNodesWithTag("quickAdd").fetchSemanticsNodes().size)
    }

    @Test
    fun `ADEV-1537 an empty shared list does not ask a read-only seat for a task`() {
        readOnly += "l1"
        open("Groceries")
        says(READ_ONLY, addBox = false)
    }

    @Test
    fun `ADEV-1537 an empty shared list still asks a member for a task`() {
        open("Groceries")
        says(SHARED, addBox = true)
    }

    @Test
    fun `ADEV-1537 an empty project does not ask a read-only seat for a task`() {
        readOnly += listOf("l2", "l3")
        open("Orchard")
        says(READ_ONLY, addBox = false)
    }

    @Test
    fun `ADEV-1537 an empty project still asks a member for a task`() {
        open("Orchard")
        says(PROJECT, addBox = true)
    }

    @Test
    fun `ADEV-1537 a project asks for a task only when its new tasks' list takes one`() {
        readOnly += "l3"
        open("Orchard")
        says(PROJECT, addBox = true)
    }

    private companion object {
        const val READ_ONLY = "No tasks here yet! When someone adds one, it will show up here."
        const val SHARED = "Start collaborating! Add a task to get this shared list going."
        const val PROJECT = "Nothing in this project yet! Add a task to get it going."
    }
}
