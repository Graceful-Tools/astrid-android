package com.gracefultools.astrid.ui.agents

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.ui.agentsconnections.AgentsConnectionsScreen
import com.gracefultools.astrid.ui.agentsconnections.AgentsConnectionsViewModel
import com.gracefultools.astrid.ui.detail.TaskDetailScreen
import com.gracefultools.astrid.ui.detail.TaskDetailViewModel
import com.gracefultools.astrid.ui.lists.ListSettingsScreen
import com.gracefultools.astrid.ui.lists.ListSettingsViewModel
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
 * ADEV-1383: a personal agent ("Jon's Claude") in the pickers, in Agents & Connections and on a
 * list's Members tab. Whose it is, what it is called, who may give it work and who may add it are
 * the core's rules (ADEV-1376); these hold what the app draws and asks.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h1600dp", sdk = [35])
class PersonalAgentsTest {
    @get:Rule val compose = createComposeRule()

    private fun FakeCore.arg(kind: String, name: String) = (last(kind)?.get(name) as? JsonPrimitive)?.contentOrNull
    private fun waitFor(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    // ── The picker ────────────────────────────────────────────────────────────────────────────

    private fun agentOption(id: String, stored: String, owner: String, assignable: Boolean, reason: String = "") =
        """{"userId":"$id","name":"$stored","initials":"C","isAgent":true,"isAssignable":$assignable,"image":"/api/v1/agent-icon/claude",
            "user":{"id":"$id","name":"$stored","agent":{"kind":"claude","owner":{"id":"o","name":"$owner"},
            "name":{"key":"agents.personal.name","owner":"$owner","agent":"Claude"},"isMine":$assignable,"canAssign":$assignable$reason}}}"""

    private fun openPicker(): FakeCore {
        val plain = """{"userId":null},{"userId":"me","name":"Me","initials":"M","isCurrentUser":true}"""
        val agents = agentOption("a-jon", "stored one", "Jon", true) + "," +
            agentOption("a-bo", "stored two", "Bo", false, ""","reason":{"code":"ownerOnly","key":"agents.personal.only_owner","owner":"Bo"}""") + "," +
            """{"userId":"a-muse","name":"Muse","initials":"M","isAgent":true,"isAssignable":false}"""
        val core = FakeCore()
        core.answer(
            "taskDetail",
            """{"task":{"id":"t1","title":"Plan"},"fieldOrder":["assignee"],"assignee":{"id":"me","name":"Me"},
                "descriptionBlocks":[],"comments":[],"subtasks":[]}""",
        )
        // The core knows a list's personal agents only after the server has been asked about them.
        core.answer("assigneeOptions") {
            val known = "searchUsers" in core.kinds()
            CoreJson.parseToJsonElement("""{"assigneeId":"me","options":[$plain${if (known) ",$agents" else ""}]}""")
        }
        core.answer("searchUsers", "[]")
        val vm = TaskDetailViewModel(core, "t1", Dispatchers.Unconfined)
        compose.setContent { AstridTheme { TaskDetailScreen(vm, onBack = {}) } }
        waitFor("Me")
        compose.onNodeWithText("Me").performClick()
        waitFor("Unassigned")
        compose.waitForIdle()
        return core
    }

    @Test
    fun `ADEV-1383 opening the picker asks about the task's agents, then draws them by whose they are`() {
        val core = openPicker()
        val asked = core.last("searchUsers")!!
        assertEquals(JsonPrimitive("t1"), asked["taskId"])
        assertEquals(JsonPrimitive(true), asked["includeAgents"])
        compose.onNodeWithText("Jon's Claude").assertIsDisplayed()
        compose.onNodeWithText("Bo's Claude").assertIsDisplayed()
        assertEquals("the core's name, not the stored one", 0, count("stored one"))
    }

    @Test
    fun `ADEV-1383 an agent its owner keeps says so, and offers no Connect to use`() {
        openPicker()
        compose.onNodeWithText("Only Bo can give work to this agent").assertIsDisplayed()
        compose.onNode(hasText("Bo's Claude") and hasClickAction()).assertIsNotEnabled()
        compose.onNode(hasText("Jon's Claude") and hasClickAction()).assertIsEnabled()
        // Only Muse is not connected, so only Muse can be connected.
        assertEquals(1, count("Not connected"))
        assertEquals(1, count("Connect to use"))
    }

    // ── Agents & Connections: "I run it" asks whose ───────────────────────────────────────────

    private val registration = """{"agent":{"id":"a-new","email":"claude-1@x","name":"Jon's Claude"},
        "oauth":{"clientId":"cid-1","clientSecret":"secret-1"},"config":{"sseEndpoint":"s","apiBase":"b","tokenEndpoint":"t"}}"""
    private val mineAlready = """[{"id":"a1","email":"claude-1@x","name":"Jon's Claude","kind":"claude","ownerId":"u-me","lists":[]}]"""

    private fun openSetup(capabilities: String = "{}", customAgents: String = "[]", script: FakeCore.() -> Unit = {}): FakeCore {
        val core = FakeCore().apply {
            answer("agents", """{"agents":[{"id":"claude","name":"Claude","mode":"off"}],"credentials":[],"copilot":{"connected":false}}""")
            answer("connections", """{"connections":[],"sections":[],"reviewCount":0}""")
            answer("refreshCapabilities", capabilities)
            answer("customAgents", customAgents)
            answer("registerCustomAgent", registration)
            script()
        }
        val vm = AgentsConnectionsViewModel(core, Dispatchers.Unconfined)
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm, onBack = {}, onOpen = {}) } }
        compose.waitForIdle()
        compose.onNodeWithTag("ac-agent-claude").performClick()
        compose.onNodeWithText("I run it").performClick()
        compose.waitForIdle()
        return core
    }

    @Test
    fun `ADEV-1383 I run it offers just mine first, then the shared agent, and changes nothing yet`() {
        val core = openSetup()
        val mine = compose.onNodeWithText("Just mine").fetchSemanticsNode().positionInRoot.y
        val shared = compose.onNodeWithText("Shared Claude").fetchSemanticsNode().positionInRoot.y
        assertTrue("web's order", mine < shared)
        compose.onNodeWithText("Named after you. Only you give it work, unless you open it to a list.").assertIsDisplayed()
        assertFalse("setAgentMode" in core.kinds())
        assertFalse("registerCustomAgent" in core.kinds())
    }

    @Test
    fun `ADEV-1383 just mine makes the agent, shows its key once and goes to the steps`() {
        val core = openSetup()
        compose.onNodeWithText("Just mine").performClick()
        compose.waitForIdle()
        assertEquals("claude", core.arg("registerCustomAgent", "agentKind"))
        assertNull("the core names it", core.arg("registerCustomAgent", "name"))
        assertFalse("who runs the shared agent stays as it was", "setAgentMode" in core.kinds())
        waitFor("cid-1")
        compose.onNodeWithTag("ac-steps-claude-code", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `ADEV-1383 a second visit shows the agent I have, not another one`() {
        val core = openSetup(customAgents = mineAlready)
        compose.onNodeWithText("Just mine").performClick()
        compose.waitForIdle()
        assertFalse("registerCustomAgent" in core.kinds())
        compose.onNodeWithText("Jon's Claude").assertIsDisplayed()
        compose.onNodeWithTag("ac-steps-claude-code").assertIsDisplayed()
    }

    @Test
    fun `ADEV-1383 when it cannot tell whether I have one, it says so and makes none`() {
        val core = openSetup { answer("customAgents") { throw CoreFailure(FailureKind.REFUSED, "No connection") } }
        compose.onNodeWithText("Just mine").performClick()
        compose.waitForIdle()
        assertFalse("registerCustomAgent" in core.kinds())
        compose.onNodeWithText("Just mine").assertIsDisplayed()
        compose.onNodeWithText("No connection").assertExists()
    }

    @Test
    fun `ADEV-1383 the shared agent is set up as before`() {
        val core = openSetup()
        compose.onNodeWithText("Shared Claude").performClick()
        compose.waitForIdle()
        assertEquals("polling", core.arg("setAgentMode", "mode"))
        assertFalse("registerCustomAgent" in core.kinds())
        compose.onNodeWithTag("ac-steps-claude-code").assertIsDisplayed()
    }

    @Test
    fun `ADEV-1383 a server without personal agents goes straight to the shared steps`() {
        val core = openSetup(capabilities = """{"integrations":{"customAgents":false}}""")
        assertEquals("polling", core.arg("setAgentMode", "mode"))
        assertEquals(0, count("Just mine"))
        compose.onNodeWithTag("ac-steps-claude-code").assertIsDisplayed()
    }

    // ── List settings, Members: "Your agents" ─────────────────────────────────────────────────

    private fun openMembers(role: String = "member", onList: Boolean, workFrom: String = "onlyMe", script: FakeCore.() -> Unit = {}): FakeCore {

        val members = buildString {
            append("""{"userId":"u-owner","role":"admin","user":{"id":"u-owner","name":"Olive"}}""")
            if (role != "none") append(""",{"userId":"u-me","role":"$role","user":{"id":"u-me","name":"Jon"}}""")
            if (onList) append(""",{"userId":"a1","role":"member","user":{"id":"a1","name":"Jon's Claude"}}""")
        }
        val core = FakeCore().apply {
            answer(
                "listMembers",
                """{"listId":"l1","name":"Home","ownerId":"u-owner","privacy":"SHARED","canManageMembers":false,"canManageList":false,
                    "currentUserId":"u-me","members":[$members]}""",
            )
            val lists = if (onList) """[{"id":"l1","name":"Home","workFrom":"$workFrom"}]""" else "[]"
            answer("customAgents", """[{"id":"a1","email":"claude-1@x","name":"Jon's Claude","kind":"claude","ownerId":"u-me","lists":$lists}]""")
            script()
        }
        val vm = ListSettingsViewModel(core, "l1", Dispatchers.Unconfined)
        compose.setContent { AstridTheme { ListSettingsScreen(vm, onBack = {}, onGone = {}) } }
        compose.waitForIdle()
        compose.onAllNodesWithText("Members")[0].performClick()
        compose.waitForIdle()
        return core
    }

    @Test
    fun `ADEV-1383 a member who is no admin adds their own agent`() {
        val core = openMembers(onList = false)
        compose.onNodeWithText("YOUR AGENTS").performScrollTo().assertIsDisplayed()
        assertEquals("no choice for a list it is not on", 0, count("Who can give it work"))
        compose.onNodeWithText("Add").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("claude-1@x", core.arg("inviteToList", "email"))
        assertEquals("member", core.arg("inviteToList", "role"))
    }

    @Test
    fun `ADEV-1383 on the list it says who can give it work, and everyone is one choice away`() {
        val core = openMembers(onList = true)
        compose.onNodeWithText("Only me").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Who can give it work").performClick()
        waitFor("Everyone on this list")
        compose.onNodeWithText("Everyone on this list").performClick()
        compose.waitForIdle()
        val sent = core.last("updateCustomAgent")!!
        assertEquals(JsonPrimitive("a1"), sent["agentId"])
        assertEquals(JsonObject(mapOf("l1" to JsonPrimitive("everyoneOnList"))), sent["workFrom"])
    }

    @Test
    fun `ADEV-1383 my agent can be taken off the list`() {
        val core = openMembers(onList = true)
        compose.onNodeWithText("Remove").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("a1", core.arg("removeMember", "userId"))
    }

    @Test
    fun `ADEV-1383 someone who cannot edit the list is offered no agent to add`() {
        openMembers(role = "none", onList = false)
        assertEquals(0, count("YOUR AGENTS"))
    }
}
