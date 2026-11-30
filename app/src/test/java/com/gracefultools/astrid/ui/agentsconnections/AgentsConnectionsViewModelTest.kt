package com.gracefultools.astrid.ui.agentsconnections

import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.FakeCore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/**
 * ADEV-443: one Agents & Connections screen, as web's (astrid-web `docs/specs/AGENTS_AND_CONNECTIONS.md`).
 * The hub and connection list come from the (fake) core; the filing, the rows and the Connected rule
 * are the real core's (`agentRows`, `agentSection`, `agentRowStatus`, ADEV-441), so this agrees with web.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AgentsConnectionsViewModelTest {
    private val domain = Brand.agentEmailDomain
    private val now = Instant.parse("2026-11-29T12:00:00Z")

    private val hub = """{
        "agents":[
          {"id":"claude","name":"Claude","email":"claude@$domain","mode":"polling"},
          {"id":"openai","name":"Codex","email":"openai@$domain","mode":"api"},
          {"id":"gemini","name":"Gemini","email":"gemini@$domain","mode":"off"}
        ],
        "credentials":[{"serviceId":"openai","name":"OpenAI","configured":false},{"serviceId":"claude","name":"Anthropic","configured":true}],
        "copilot":{"connected":false}
    }"""

    private val connections = """{
        "connections":[
          {"id":"tok-claude","kind":"accessToken","name":"Claude Code","actsAs":"claude@$domain","createdAt":"2026-11-01T10:00:00Z","lastUsedAt":"2026-11-28T09:00:00Z","status":"active","revocable":true},
          {"id":"tok-mine","kind":"accessToken","name":"My script","createdAt":"2026-11-01T10:00:00Z","status":"active","revocable":true},
          {"id":"hook","kind":"webhook","name":"My server","createdAt":"2026-11-01T10:00:00Z","status":"active","revocable":true},
          {"id":"bot","kind":"customAgent","name":"Bot","actsAs":"bot.oc@$domain","createdAt":"2026-11-01T10:00:00Z","status":"active","revocable":true}
        ],
        "sections":[],
        "reviewCount":0
    }"""

    private fun vm() = AgentsConnectionsViewModel(
        FakeCore().apply { answer("agents", hub); answer("connections", connections) },
        UnconfinedTestDispatcher(),
        clock = { now },
    ).apply { load() }

    @Test
    fun `ADEV-443 the agent rows are the core's, in its order`() = runTest {
        assertEquals(listOf("claude", "codex", "muse", "copilot", "gemini"), vm().state.value.agents.map { it.key })
    }

    @Test
    fun `ADEV-443 every connection appears exactly once, filed by the core`() = runTest {
        val state = vm().state.value
        assertEquals(listOf("tok-claude"), state.agents.first { it.key == "claude" }.connections.map { it.id })
        assertEquals(listOf("bot"), state.customAgents.map { it.id })
        assertEquals(listOf("tok-mine"), state.canAccessApp.map { it.id })
        assertEquals(listOf("hook"), state.appCanAccess.map { it.id })
        val shown = state.agents.flatMap { it.connections } + state.customAgents + state.canAccessApp + state.appCanAccess
        assertEquals(4, shown.size)
        assertEquals(4, shown.map { it.id }.toSet().size)
    }

    @Test
    fun `ADEV-443 Connected is the core's rule, with the row's mailbox and last seen`() = runTest {
        val rows = vm().state.value.agents.associateBy { it.key }
        // I run it, with a live connection filed on the row.
        assertTrue(rows.getValue("claude").connected)
        assertEquals("2026-11-28T09:00:00Z", rows.getValue("claude").lastSeen)
        assertEquals("claude@$domain", rows.getValue("claude").mailbox)
        // Astrid runs it, but no key is held.
        assertFalse(rows.getValue("codex").connected)
        assertEquals("openai@$domain", rows.getValue("codex").mailbox)
        // Not used.
        assertFalse(rows.getValue("gemini").connected)
        assertNull(rows.getValue("gemini").lastSeen)
    }

    @Test
    fun `ADEV-443 a polling agent that worked recently is Connected with no filed connection, as on web`() = runTest {
        // The core's `agents` answer carries the server's work evidence (ADEV-437 / core ADEV-459):
        // Claude worked two days ago through the owner's own connection, which is filed elsewhere.
        val worked = hub.replace(
            "\"copilot\":{\"connected\":false}",
            "\"copilot\":{\"connected\":false}, \"lastWorkedAt\":{\"claude@$domain\":\"2026-11-27T10:00:00Z\"}",
        )
        val noClaudeToken = connections.replace("\"actsAs\":\"claude@$domain\",", "")
        val state = AgentsConnectionsViewModel(
            FakeCore().apply { answer("agents", worked); answer("connections", noClaudeToken) },
            UnconfinedTestDispatcher(),
            clock = { now },
        ).apply { load() }.state.value
        val claude = state.agents.first { it.key == "claude" }
        assertTrue(claude.connections.isEmpty())
        assertTrue(claude.connected)
        assertEquals("2026-11-27T10:00:00Z", claude.lastSeen)
        // Evidence for one agent says nothing about another.
        assertFalse(state.agents.first { it.key == "gemini" }.connected)
    }

    @Test
    fun `ADEV-443 a provider key Astrid holds is listed under Astrid can access`() = runTest {
        assertEquals(listOf("claude"), vm().state.value.providerKeys.map { it.serviceId })
    }

    @Test
    fun `ADEV-443 settings opens one Agents & Connections entry, not two`() {
        // JVM unit tests run with cwd = app/.
        val settings = File("src/main/java/com/gracefultools/astrid/ui/settings/SettingsScreen.kt").readText()
        assertTrue(settings.contains("R.string.agents_connections_title"))
        assertFalse(settings.contains("R.string.settings_agents_title"))
        assertFalse(settings.contains("R.string.settings_connections_title"))
    }
}
