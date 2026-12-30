package com.gracefultools.astrid.ui.agentsconnections

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.ui.common.AgentReplyLine
import com.gracefultools.astrid.ui.common.ReplyLine
import com.gracefultools.astrid.ui.common.ReplyStage
import com.gracefultools.astrid.ui.theme.AstridTheme
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.serialization.json.JsonPrimitive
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

/** ADEV-1287: Astrid's own row in Agents & Connections, "I run it" or "Astrid runs it" for Messages. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h1600dp")
class MessagesRunnerTest {
    @get:Rule val compose = createComposeRule()

    private fun FakeCore.hub(messages: String?) = answer(
        "agents",
        """{"agents":[],"credentials":[],"copilot":{"connected":false},"modes":{"claude":"polling"${messages?.let { ""","astrid":"$it"""" }.orEmpty()}}}""",
    )

    private fun FakeCore.computer(online: Boolean) = answer(
        "chatComputer",
        """{"enabled":true,"computer":{"online":$online,"lastSeenAt":${if (online) "\"2026-12-27T00:00:00.000Z\"" else "null"},"name":"PC"},"status":null}""",
    )

    private fun core(messages: String?) = FakeCore().apply {
        hub(messages)
        computer(online = false)
        answer("connections", """{"connections":[],"sections":[],"reviewCount":0}""")
    }

    private fun vm(core: FakeCore) = AgentsConnectionsViewModel(core, UnconfinedTestDispatcher()).apply { load() }

    @Test
    fun `ADEV-1287 a server that offers no choice draws none`() {
        val core = core(null)
        assertNull(vm(core).state.value.messages)
        assertFalse("chatComputer" in core.kinds())
    }

    @Test
    fun `ADEV-1287 a choice made on another device shows here`() {
        val core = core("api")
        val vm = vm(core)
        assertEquals(false, vm.state.value.messages?.ownComputer)
        core.hub("polling")
        core.computer(online = true)
        vm.load()
        assertEquals(true, vm.state.value.messages?.ownComputer)
        assertEquals("2026-12-27T00:00:00.000Z", vm.state.value.messages?.lastSeenAt)
        assertNull("nobody pressed Test", vm.state.value.messages?.connected)
    }

    @Test
    fun `ADEV-1287 choosing saves Astrid's mode, and a refusal puts it back`() {
        val core = core("api")
        val vm = vm(core)
        core.answer("setAgentMode") { core.hub("polling"); JsonPrimitive(true) }
        vm.chooseMessagesRunner(ownComputer = true)
        assertEquals(JsonPrimitive("astrid"), core.last("setAgentMode")!!["agent"])
        assertEquals(JsonPrimitive("polling"), core.last("setAgentMode")!!["mode"])
        assertEquals(true, vm.state.value.messages?.ownComputer)

        core.answer("setAgentMode") { throw CoreFailure(FailureKind.REFUSED, "nope") }
        vm.chooseMessagesRunner(ownComputer = false)
        assertEquals(JsonPrimitive("api"), core.last("setAgentMode")!!["mode"])
        assertEquals(true, vm.state.value.messages?.ownComputer)
        assertEquals("nope", vm.state.value.messages?.error)
    }

    @Test
    fun `ADEV-1287 Test says whether the computer has checked in`() {
        val core = core("polling")
        val vm = vm(core)
        vm.testComputer()
        assertEquals(false, vm.state.value.messages?.connected)
        core.computer(online = true)
        vm.testComputer()
        assertEquals(true, vm.state.value.messages?.connected)
        core.answer("chatComputer") { throw CoreFailure(FailureKind.OFFLINE, "offline") }
        vm.testComputer()
        assertNull("no answer is not a result", vm.state.value.messages?.connected)
        assertEquals("offline", vm.state.value.messages?.error)
    }

    @Test
    fun `ADEV-1287 the row says how fast each choice answers, and I run it shows the steps`() {
        val core = core("api")
        val vm = vm(core)
        core.answer("setAgentMode") { core.hub("polling"); JsonPrimitive(true) }
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm, onBack = {}, onOpen = {}) } }
        compose.onNodeWithTag("ac-messages").assertIsDisplayed()
        compose.onNodeWithText("Who answers Messages").assertIsDisplayed()
        compose.onNodeWithText("Replies in seconds. Uses your API key.").assertIsDisplayed()
        compose.onNodeWithText("I run it").performClick()
        compose.onNodeWithText("Replies take longer, and only while your computer is on. Uses your own Claude plan.").assertIsDisplayed()
        compose.onNodeWithText(SETUP_COMMAND, substring = true).assertExists()
        compose.onNodeWithTag("ac-messages-test").performScrollTo().performClick()
        compose.onNodeWithText("Your computer hasn't checked in. Make sure the command is running, then test again.").assertIsDisplayed()
        assertTrue(core.kinds().count { it == "chatComputer" } >= 2)
    }

    private fun agentChoice(name: String) = compose.onNode(hasText(name) and isSelectable())

    @Test
    fun `ADEV-1397 I run it asks which agent, Claude Code first, and the steps name it`() {
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm(core("polling")), onBack = {}, onOpen = {}) } }
        compose.onNodeWithText("Which agent").assertIsDisplayed()
        agentChoice("Claude Code").assertIsSelected()
        agentChoice("GitHub Copilot").assertIsNotSelected()
        compose.onNodeWithText("On your computer, install Claude Code and sign in to it with your own plan.").assertExists()
        compose.onNodeWithText("Uses Claude Opus.", substring = true).assertExists()
        compose.onNodeWithText("$SETUP_COMMAND --harness claude").assertExists()
    }

    /** Copilot's helper reads the sign-in of GitHub's command line, so its first step is its own (ADEV-1435). */
    @Test
    fun `ADEV-1397 choosing Copilot changes the note, the first step and the command`() {
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm(core("polling")), onBack = {}, onOpen = {}) } }
        agentChoice("GitHub Copilot").performClick()
        agentChoice("GitHub Copilot").assertIsSelected()
        compose.onNodeWithText("Replies take longer, and only while your computer is on. Uses your own GitHub Copilot plan.").assertIsDisplayed()
        compose.onNodeWithText("On your computer, install GitHub's command line (gh). Then run gh auth login and sign in with the account that has Copilot.").assertExists()
        compose.onNodeWithText("$SETUP_COMMAND --harness copilot").assertExists()
        // What is left of Claude is its name in the choice: the line about Opus is Claude's.
        compose.onNodeWithText("Claude Opus", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Claude plan", substring = true).assertDoesNotExist()
    }

    /** Codex takes the shared first step, and says nothing of Claude's models. */
    @Test
    fun `ADEV-1548 choosing Codex names it and the ChatGPT plan, and ends the command with it`() {
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm(core("polling")), onBack = {}, onOpen = {}) } }
        agentChoice("Codex").assertIsNotSelected()
        agentChoice("Codex").performClick()
        agentChoice("Codex").assertIsSelected()
        compose.onNodeWithText("Replies take longer, and only while your computer is on. Uses your own ChatGPT plan.").assertIsDisplayed()
        compose.onNodeWithText("On your computer, install Codex and sign in to it with your own plan.").assertExists()
        compose.onNodeWithText("$SETUP_COMMAND --harness codex").assertExists()
        compose.onNodeWithText("Claude Opus", substring = true).assertDoesNotExist()
    }

    /** Three names share the control, so on a small phone a name wraps instead of ending in "…". */
    @Test
    @Config(qualifiers = "w320dp-h1600dp")
    fun `ADEV-1548 every agent is named in full on a small phone`() {
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm(core("polling")), onBack = {}, onOpen = {}) } }
        val lines = listOf("Claude Code", "GitHub Copilot", "Codex").associateWith { name ->
            val drawn = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(name) and hasParent(isSelectable()), useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(drawn) }
            val text = drawn.single()
            assertFalse("$name is cut short", text.didOverflowHeight || (0 until text.lineCount).any(text::isLineEllipsized))
            text.lineCount
        }
        assertEquals("the longest name does not fit on one line here", 2, lines["GitHub Copilot"])
    }

    @Test
    fun `ADEV-1397 Astrid runs it asks for no agent`() {
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm(core("api")), onBack = {}, onOpen = {}) } }
        compose.onNodeWithText("Who answers Messages").assertIsDisplayed()
        compose.onNodeWithText("Which agent").assertDoesNotExist()
    }

    @Test
    fun `ADEV-1287 step 2 creates the pair the command asks for, and keeps it until the choice changes`() {
        val core = core("polling")
        core.answer("mintTransportCredentials", """{"clientId":"astrid_client_mine","clientSecret":"shown-once","name":""}""")
        val vm = vm(core)
        compose.setContent { AstridTheme { AgentsConnectionsScreen(vm, onBack = {}, onOpen = {}) } }
        compose.onNodeWithText("Create credentials, then run this command on that computer and paste them when it asks.").assertExists()
        compose.onNodeWithTag("ac-messages-create").performScrollTo().performClick()

        assertEquals(JsonPrimitive("ownComputer"), core.last("mintTransportCredentials")!!["preset"])
        assertEquals(JsonPrimitive("claude"), core.last("mintTransportCredentials")!!["agent"])
        compose.onNodeWithText("astrid_client_mine").assertExists()
        compose.onNodeWithText("shown-once").assertExists()
        compose.onNodeWithTag("ac-messages-create").assertDoesNotExist()

        // The pair is for the computer, whichever agent answers on it: another choice keeps it (ADEV-1397).
        agentChoice("GitHub Copilot").performScrollTo().performClick()
        compose.onNodeWithText("shown-once").assertExists()

        // Back from another app, where the secret may have been pasted: it is still here, and so is the choice.
        vm.load()
        assertEquals("shown-once", vm.state.value.messages?.minted?.clientSecret)
        agentChoice("GitHub Copilot").assertIsSelected()
        core.answer("setAgentMode") { core.hub("api"); JsonPrimitive(true) }
        vm.chooseMessagesRunner(ownComputer = false)
        assertNull(vm.state.value.messages?.minted)
    }

    @Test
    fun `ADEV-1287 a refused pair says why and can be asked for again`() {
        val core = core("polling")
        val vm = vm(core)
        core.answer("mintTransportCredentials") { throw CoreFailure(FailureKind.REFUSED, "nope") }
        vm.createComputerCredentials()
        assertNull(vm.state.value.messages?.minted)
        assertEquals("nope", vm.state.value.messages?.error)
        assertEquals(false, vm.state.value.messages?.busy)
    }

    @Test
    fun `ADEV-1287 the chat line has the words of each state`() {
        val words = mapOf(
            ReplyStage.WORKING to "Claude is working…",
            ReplyStage.WAITING to "Waiting for your computer…",
            ReplyStage.OFFLINE to "Your computer looks offline. I'll answer when it's back.",
        )
        compose.setContent { AstridTheme { androidx.compose.foundation.layout.Column { words.keys.forEach { AgentReplyLine(ReplyLine(it, "Claude")) } } } }
        words.values.forEach { compose.onNodeWithText(it).assertIsDisplayed() }
    }
}

/** Whole, as web has it: web's copy once lost a space and could not run (ADEV-1314). */
private const val SETUP_COMMAND = "npx --yes --package=@gracefultools/astrid-sdk@1.6 astrid-agent chat --install"
