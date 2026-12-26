package com.gracefultools.astrid.ui.tasks

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.gracefultools.astrid.AppGraph
import com.gracefultools.astrid.DeepLinks
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.Preferences
import com.gracefultools.astrid.ui.AppRoot
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1263 (task d9baa955; core D80, iOS ADEV-1262): no swipe deletes a task. A row has no swipe of
 * its own, so a sideways drag that starts on one belongs to the sidebar. Deleting is in the task's
 * details and in the long-press menu, and both ask first.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp", sdk = [35])
class RowHasNoSwipeTest {
    @get:Rule val compose = createComposeRule()

    private val core = FakeCore().apply {
        answer(
            "sidebar",
            """{"myTasks":{"id":"virtual:my-tasks","name":"My Tasks","isVirtual":true},"lists":[{"id":"l1","name":"Garden","projectId":"p1"}],
                "projects":[{"id":"p1","name":"Orchard","color":"#3b82f6","lists":[{"id":"l1","name":"Garden","projectId":"p1"}]}]}""",
        )
        answer("rowsForList", """{"total":1,"rows":[{"id":"t1","title":"Water plants"}]}""")
        answer(
            "projectView",
            """{"viewMode":"list","sortBy":"list","grouped":true,"defaultListId":"l1","isFiltered":false,
                "groups":[{"listId":"l1","taskIds":["t2"],"chips":{},"columns":[]}],"rows":[{"id":"t2","title":"Prune trees"}]}""",
        )
    }

    private fun show() {
        val graph = AppGraph(core, CoroutineScope(Dispatchers.Main), Preferences(ApplicationProvider.getApplicationContext()))
        compose.setContent { AstridTheme { AppRoot(graph, onSignedOut = {}, onDeepLink = DeepLinks()) } }
        waitForText("Water plants")
    }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun row() = compose.onAllNodesWithTag("taskRow", useUnmergedTree = true).onFirst()

    /** Edge to edge both ways: the row stays, nothing is deleted, and the rightward drag opens the sidebar. */
    private fun swipeBothWays(title: String) {
        val before = row().getBoundsInRoot()
        row().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertTrue("a swipe left deleted the task", "deleteTask" !in core.kinds())
        compose.onNodeWithText(title).assertIsDisplayed()
        assertEquals("the row is where it was", before, row().getBoundsInRoot())
        compose.onNodeWithText("Garden Club").assertIsNotDisplayed()

        row().performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertTrue("a swipe right deleted the task", "deleteTask" !in core.kinds())
        assertEquals("the row is where it was", before, row().getBoundsInRoot())
        compose.onNodeWithText("Garden Club").assertIsDisplayed()
    }

    /** A list only the sidebar names, so seeing it is seeing the sidebar open. */
    private fun withSidebarOnlyList() = core.answer(
        "sidebar",
        """{"myTasks":{"id":"virtual:my-tasks","name":"My Tasks","isVirtual":true},
            "lists":[{"id":"l1","name":"Garden","projectId":"p1"},{"id":"l9","name":"Garden Club"}],
            "projects":[{"id":"p1","name":"Orchard","color":"#3b82f6","lists":[{"id":"l1","name":"Garden","projectId":"p1"}]}]}""",
    )

    @Test
    fun `ADEV-1263 swiping a row all the way in either direction keeps the task, and right opens the sidebar`() {
        withSidebarOnlyList()
        show()
        swipeBothWays("Water plants")
    }

    @Test
    fun `ADEV-1263 a project's list view rows have no swipe either`() {
        withSidebarOnlyList()
        show()
        compose.onNodeWithContentDescription("Open the sidebar").performClick()
        compose.onNodeWithText("Orchard").performClick()
        waitForText("Prune trees")
        compose.waitForIdle()
        swipeBothWays("Prune trees")
    }

    @Test
    fun `ADEV-1263 a task is still deleted from the row's long-press menu, which asks first`() {
        show()
        row().performTouchInput { longClick() }
        waitForText("Delete")
        compose.onNodeWithText("Delete").performClick()
        compose.waitForIdle()
        assertTrue("it asks first", "applySelection" !in core.kinds())
        compose.onNodeWithText("Delete").performClick()
        compose.waitUntil(5_000) { "applySelection" in core.kinds() }
        val sent = core.last("applySelection").toString()
        assertTrue(sent, sent.contains("\"t1\"") && sent.contains("\"delete\""))
    }
}
