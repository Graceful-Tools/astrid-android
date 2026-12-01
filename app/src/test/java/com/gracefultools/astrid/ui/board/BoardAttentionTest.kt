package com.gracefultools.astrid.ui.board

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.model.Board
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.OceanColors
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ADEV-509, stuck-task escalation (astrid-web docs/specs/STUCK_TASK_ESCALATION.md): an Inbox card
 * the server escalated says why, under its title. The core decides which card has `attention` and
 * puts it first (ADEV-513); the board only words it, in the order it is given.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w400dp-h900dp")
class BoardAttentionTest {
    @get:Rule val compose = createComposeRule()

    private fun card(id: String, attention: String) = """{ "id": "$id", "title": "Card $id", "attention": $attention }"""

    /** A board as the core answers it, with one Inbox column of [cards]. */
    private fun draw(vararg cards: String) {
        val board = CoreJson.decodeFromString(
            Board.serializer(),
            """{ "listId": "l1", "columns": [{ "id": "inbox", "name": "Inbox", "kind": "inbox", "total": ${cards.size}, "cards": [${cards.joinToString()}] }] }""",
        )
        compose.setContent { AstridTheme { BoardContent(BoardState(listId = "l1", board = board), {}, { _, _ -> }, {}) } }
        compose.waitForIdle()
    }

    private fun lines() = compose.onAllNodesWithTag("boardAttention", useUnmergedTree = true).fetchSemanticsNodes()

    private fun hoursAgo(n: Long) = Instant.now().minusSeconds(n * 3600 + 60).toString()

    private fun text(): String {
        val nodes = compose.onAllNodesWithTag("boardAttentionText", useUnmergedTree = true).fetchSemanticsNodes()
        return nodes.joinToString("|") { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text } }
    }

    @Test
    fun `ADEV-509 a stalled card says the agent stopped, and how long ago`() {
        draw(card("a", """{ "reason": "agent_stalled", "at": "${hoursAgo(5)}" }"""))
        assertEquals("Agent stopped without finishing · 5h", text())
    }

    @Test
    fun `ADEV-509 a wake-capped card says the agents kept waking each other`() {
        draw(card("a", """{ "reason": "agent_wake_capped", "at": "${hoursAgo(50)}" }"""))
        assertEquals("Agents kept waking each other · 2d", text())
    }

    @Test
    fun `ADEV-509 with no time the line drops the dot`() {
        draw(card("a", """{ "reason": "agent_stalled", "at": null }"""))
        assertEquals("Agent stopped without finishing", text())
    }

    @Test
    fun `ADEV-509 no attention, an unknown reason and an unreadable time`() {
        draw(
            card("plain", "null"),
            card("newer", """{ "reason": "something_newer", "at": null }"""),
            card("odd", """{ "reason": "agent_stalled", "at": "soon" }"""),
        )
        assertEquals("only the known reason draws", 1, lines().size)
        assertEquals("Agent stopped without finishing", text())
    }

    @Test
    fun `ADEV-509 the cards keep the core's order`() {
        draw(
            card("new", """{ "reason": "agent_stalled", "at": "${hoursAgo(1)}" }"""),
            card("old", """{ "reason": "agent_wake_capped", "at": "${hoursAgo(80)}" }"""),
        )
        assertEquals("Agent stopped without finishing · 1h|Agents kept waking each other · 3d", text())
    }

    @Test
    fun `ADEV-509 TalkBack hears Needs you first, and the line is in the warning ink`() {
        draw(card("a", """{ "reason": "agent_stalled", "at": "${hoursAgo(5)}" }"""))
        val spoken = lines().single().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        assertEquals("Needs you: Agent stopped without finishing · 5h", spoken)
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag("boardAttentionText", useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        assertEquals(OceanColors.warningInk, results.single().layoutInput.style.color)
    }

    @Test
    @Config(qualifiers = "de-w400dp-h900dp")
    fun `ADEV-509 the line is in the reader's language`() {
        draw(card("a", """{ "reason": "agent_stalled", "at": "${hoursAgo(5)}" }"""))
        assertEquals("Agent hat ohne Abschluss aufgehört · 5h", text())
        assertTrue(lines().single().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString().startsWith("Braucht dich: "))
    }
}
