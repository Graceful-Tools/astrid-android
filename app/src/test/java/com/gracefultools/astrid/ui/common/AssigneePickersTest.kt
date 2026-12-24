package com.gracefultools.astrid.ui.common

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.ui.detail.TaskDetailScreen
import com.gracefultools.astrid.ui.detail.TaskDetailViewModel
import com.gracefultools.astrid.ui.tasks.QuickAddDefaults
import com.gracefultools.astrid.ui.tasks.TaskListScreen
import com.gracefultools.astrid.ui.tasks.TaskListState
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-1205: quick add and the task details' picker draw the people the core offers, in the core's
 * order, and add nobody. An agent on the list with no connection is there, cannot be picked, and
 * offers "Connect to use". Who is offered is the core's rule, held at the pin by
 * `core/contracts/tests/assignee_options_pin.rs`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp", sdk = [35])
class AssigneePickersTest {
    @get:Rule val compose = createComposeRule()

    // Not the order a re-sort by "agents, you, A to Z" would give: Zoe is before Bo.
    private val options = """[{"userId":null,"isAssignable":true},
        {"userId":"a-claude","name":"Claude","initials":"C","isAgent":true,"isAssignable":true},
        {"userId":"a-muse","name":"Muse","initials":"M","isAgent":true,"isAssignable":false},
        {"userId":"me","name":"Jon","initials":"J","isCurrentUser":true,"isAssignable":true},
        {"userId":"zoe","name":"Zoe","initials":"Z","isAssignable":true},
        {"userId":"bo","name":"Bo","initials":"B","isAssignable":true}]"""
    private val inOrder = listOf("Unassigned", "Claude", "Muse", "Jon", "Zoe", "Bo")

    private var connects = 0
    private val picked = mutableListOf<String?>()

    private fun openQuickAdd() {
        val defaults = CoreJson.decodeFromString(QuickAddDefaults.serializer(), """{"assigneeId":"me","options":$options}""")
        compose.setContent {
            AstridTheme {
                TaskListScreen(
                    title = "Garden", state = TaskListState(listId = "l1", quickAdd = defaults), onMenu = {}, onOpenTask = {},
                    onComplete = {}, onDelete = {}, onAdd = { null }, onRefresh = {}, onLoadMore = {}, onDismissError = {},
                    emptyMessage = "", onPickAssignee = { picked += it }, onConnectAgents = { connects++ },
                )
            }
        }
        compose.onNodeWithContentDescription("Priority and assignee for the new task").performClick()
        waitForText("Muse")
    }

    private fun openTaskDetails(multiple: Boolean = false, assigneeIds: String = "[]"): FakeCore {
        val core = FakeCore().apply {
            answer(
                "taskDetail",
                """{"task":{"id":"t1","title":"Plan"},"fieldOrder":["assignee"],"assignee":{"id":"me","name":"Jon"},
                    "descriptionBlocks":[],"comments":[],"subtasks":[]}""",
            )
            answer("assigneeOptions", """{"assigneeId":"me","allowsMultiple":$multiple,"assigneeIds":$assigneeIds,"options":$options}""")
        }
        val vm = TaskDetailViewModel(core, "t1", Dispatchers.Unconfined)
        compose.setContent { AstridTheme { TaskDetailScreen(vm, onBack = {}, onConnectAgents = { connects++ }) } }
        waitForText("Jon")
        compose.onNodeWithText("Jon").performClick()
        waitForText("Muse")
        return core
    }

    private fun waitForText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** The picker's row for a name: the lowest on screen, since the field behind may name them too. */
    private fun top(name: String) = compose.onAllNodesWithText(name).fetchSemanticsNodes().maxOf { it.positionInRoot.y }

    private fun assertTheCoresOrder() {
        val tops = inOrder.map { top(it) }
        assertEquals("the core's people, in the core's order", tops.sorted(), tops)
        assertEquals("nobody twice", tops.distinct(), tops)
    }

    private fun row(name: String): SemanticsMatcher = hasText(name) and hasClickAction()

    private fun assertMuseIsShownButNotPickable() {
        assertEquals("only Muse is not connected", 1, compose.onAllNodesWithText("Not connected").fetchSemanticsNodes().size)
        assertEquals(1, compose.onAllNodesWithText("Connect to use").fetchSemanticsNodes().size)
        compose.onNode(row("Muse")).assertIsNotEnabled()
    }

    @Test
    fun `ADEV-1205 quick add draws the core's people in the core's order`() {
        openQuickAdd()
        assertTheCoresOrder()
        assertMuseIsShownButNotPickable()
        compose.onNode(row("Zoe")).performScrollTo().performClick()
        assertEquals(listOf<String?>("zoe"), picked)
    }

    @Test
    fun `ADEV-1205 quick add's unconnected agent cannot be picked, and Connect to use opens Agents and Connections`() {
        openQuickAdd()
        compose.onNode(row("Muse")).performClick()
        assertTrue("a tap on the row picks nobody", picked.isEmpty())
        compose.onNodeWithText("Connect to use").performClick()
        assertEquals(1, connects)
        assertTrue(picked.isEmpty())
    }

    @Test
    fun `ADEV-1205 task details draw the core's people in the core's order`() {
        val core = openTaskDetails()
        assertTheCoresOrder()
        assertMuseIsShownButNotPickable()
        compose.onNode(row("Zoe")).performClick()
        compose.waitForIdle()
        assertEquals(JsonPrimitive("zoe"), (core.last("updateTask")!!["changes"] as JsonObject)["assigneeId"])
    }

    @Test
    fun `ADEV-1205 task details' unconnected agent cannot be picked, and Connect to use opens Agents and Connections`() {
        val core = openTaskDetails()
        compose.onNode(row("Muse")).performClick()
        compose.waitForIdle()
        assertNull("a tap on the row assigns nobody", core.last("updateTask"))
        compose.onNodeWithText("Connect to use").performClick()
        assertEquals(1, connects)
        assertNull(core.last("updateTask"))
    }

    @Test
    fun `ADEV-1205 where several can hold a task, an unconnected agent already on it can be taken off`() {
        val core = openTaskDetails(multiple = true, assigneeIds = """["me","a-muse"]""")
        compose.onNode(row("Muse")).performClick()
        compose.waitForIdle()
        assertEquals(JsonPrimitive("a-muse"), core.last("toggleAssignee")!!["userId"])
    }
}
