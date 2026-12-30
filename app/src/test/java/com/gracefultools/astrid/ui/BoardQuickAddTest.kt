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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1539 (task efa867cd): a board offers to add a card only to somebody who may add tasks there,
 * by the same answer the list view's add box follows, the core's `canAddTasks`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp", sdk = [35])
class BoardQuickAddTest {
    @get:Rule val compose = createComposeRule()

    /** The lists this reader may not add to. */
    private val readOnly = mutableSetOf<String>()

    private val core = FakeCore().apply {
        answer(
            "sidebar",
            """{"myTasks":{"id":"virtual:my-tasks","name":"My Tasks","isVirtual":true},
                "lists":[{"id":"l1","name":"Groceries","projectId":"p9","ownerId":"u2","listMembers":[{"userId":"me"},{"userId":"u2"}]}],
                "projects":[{"id":"p1","name":"Orchard","color":"#3b82f6","lists":[{"id":"l2","name":"Trees","projectId":"p1"}]}]}""",
        )
        answer("rowsForList") { sent ->
            val id = (sent["listId"] as JsonPrimitive).content
            CoreJson.parseToJsonElement("""{"total":0,"rows":[],"canAddTasks":${id !in readOnly}}""")
        }
        answer("board", """{"listId":"l1","columns":[{"id":"ready","name":"Ready","kind":"ready","total":0,"cards":[]}]}""")
        answer(
            "projectView",
            """{"viewMode":"board","sortBy":null,"grouped":false,"defaultListId":"l2",
                "groups":[{"listId":null,"taskIds":[],"chips":{},"columns":[{"id":"ready","name":"Ready","kind":"ready","taskIds":[]}]}],"rows":[]}""",
        )
        answer("projectViewNewTaskList", """{"listId":"l2"}""")
    }

    /** Opens [name]'s board and counts the columns that offer to add a card. */
    private fun addRows(name: String): Int {
        val graph = AppGraph(core, CoroutineScope(Dispatchers.Main), Preferences(ApplicationProvider.getApplicationContext()))
        compose.setContent { AstridTheme { AppRoot(graph, onSignedOut = {}, onDeepLink = DeepLinks()) } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Open the sidebar").performClick()
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
        assertTrue("the board is on screen", compose.onAllNodesWithText("Ready").fetchSemanticsNodes().isNotEmpty())
        return compose.onAllNodesWithTag("boardQuickAdd").fetchSemanticsNodes().size
    }

    @Test
    fun `ADEV-1539 a list's board does not offer a read-only seat a new card`() {
        readOnly += "l1"
        assertEquals(0, addRows("Groceries"))
    }

    @Test
    fun `ADEV-1539 a list's board still offers a member a new card`() {
        assertEquals(1, addRows("Groceries"))
    }

    @Test
    fun `ADEV-1539 a project's board does not offer a read-only seat a new card`() {
        readOnly += "l2"
        assertEquals(0, addRows("Orchard"))
    }

    @Test
    fun `ADEV-1539 a project's board still offers a member a new card`() {
        assertEquals(1, addRows("Orchard"))
    }
}
