package com.gracefultools.astrid.ui.tasks

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1194: a named list's gear never changes with the filters, and opens the same settings while
 * they are on (core `surfaceHeader`, ADEV-1191). Only the funnel, which is the filters, shows them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp", sdk = [35])
class GearNeverChangesTest {
    @get:Rule val compose = createComposeRule()

    private var state by mutableStateOf(TaskListState(listId = "l1"))
    private var mode by mutableStateOf(ViewMode.LIST)
    private var opened = 0

    private fun showHeader(gear: Boolean) = compose.setContent {
        AstridTheme {
            TaskListScreen(
                title = "Garden", state = state, onMenu = {}, onOpenTask = {}, onComplete = {}, onDelete = {},
                onAdd = { null }, onRefresh = {}, onLoadMore = {}, onDismissError = {}, emptyMessage = "",
                viewMode = mode, hasBoard = true,
                onFilter = if (gear) null else ({ opened++ }),
                onListSettings = if (gear) ({ opened++ }) else null,
            )
        }
    }

    private fun drawn(tag: String, filtersOn: Boolean): Bitmap {
        state = state.copy(filtersOn = filtersOn)
        compose.waitForIdle()
        return compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
    }

    private fun spokenState(tag: String) =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    fun `ADEV-1194 the gear looks, reads and works the same while filters are on, on the list and the board`() {
        showHeader(gear = true)
        for (view in listOf(ViewMode.LIST, ViewMode.BOARD)) {
            mode = view
            val plain = drawn("listSettingsButton", filtersOn = false)
            val filtered = drawn("listSettingsButton", filtersOn = true)
            assertTrue("$view: the gear is drawn the same", plain.sameAs(filtered))
            assertNull("$view: nothing is read after its label", spokenState("listSettingsButton"))
        }
        // Tapped only after every capture: a tap leaves a ripple fading on the gear.
        for (view in listOf(ViewMode.LIST, ViewMode.BOARD)) {
            mode = view
            compose.waitForIdle()
            opened = 0
            compose.onNodeWithTag("listSettingsButton").performClick()
            assertEquals("$view: it opens List Settings", 1, opened)
        }
    }

    @Test
    fun `ADEV-1194 the funnel still says when filters are on`() {
        showHeader(gear = false)
        val plain = drawn("filtersButton", filtersOn = false)
        assertFalse("the funnel is tinted", plain.sameAs(drawn("filtersButton", filtersOn = true)))
        assertEquals("Filtered", spokenState("filtersButton"))
    }

    /** The whole app: open a list whose filters are on, tap its gear, and read the tabs. */
    private fun openFilteredListSettings(canManage: Boolean) {
        val core = FakeCore().apply {
            answer("sidebar", """{"myTasks":{"id":"virtual:my-tasks","name":"My Tasks","isVirtual":true},"lists":[{"id":"l1","name":"Garden"}]}""")
            answer("rowsForList", """{"total":1,"rows":[{"id":"t1","title":"Water plants"}]}""")
            answer("filterOptions", """{"isFiltered":true}""")
            answer(
                "listMembers",
                """{"listId":"l1","name":"Garden","privacy":"SHARED","canManageMembers":$canManage,"canManageList":$canManage,
                    "canDeleteList":$canManage,"canLeave":false,"members":[]}""",
            )
        }
        val graph = AppGraph(core, CoroutineScope(Dispatchers.Main), Preferences(ApplicationProvider.getApplicationContext()))
        compose.setContent { AstridTheme { AppRoot(graph, onSignedOut = {}, onDeepLink = DeepLinks()) } }
        waitForText("Garden")
        compose.onNodeWithText("Garden").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("listSettingsButton").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("listSettingsButton").performClick()
        waitForText("Members")
    }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    @Config(qualifiers = "w1200dp-h800dp")
    fun `ADEV-1194 a manager finds Members and Admin behind the gear while filters are on`() {
        openFilteredListSettings(canManage = true)
        waitForText("Admin")
    }

    @Test
    @Config(qualifiers = "w1200dp-h800dp")
    fun `ADEV-1194 a member finds Members and no Admin while filters are on`() {
        openFilteredListSettings(canManage = false)
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("Admin").fetchSemanticsNodes().size)
    }
}
