package com.gracefultools.astrid.ui.agentsconnections

import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.FakeCore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * ADEV-443 slice 2: Connect an agent and Add a connection, both drawn from the real core's
 * `connectionCatalog` (ADEV-441), as web's `components/Settings/ConnectionFlows.tsx` draws them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionFlowsTest {
    private val domain = Brand.agentEmailDomain

    private val hub = """{
        "agents":[
          {"id":"claude","name":"Claude","email":"claude@$domain","mode":"off"},
          {"id":"openai","name":"Codex","email":"openai@$domain","mode":"off"},
          {"id":"muse","name":"Muse","email":"muse@$domain","mode":"off","locked":true,"modes":["polling","off"]}
        ],
        "credentials":[{"serviceId":"claude","name":"Anthropic","configured":false}],
        "copilot":{"connected":false}
    }"""

    private fun core(capabilities: String = "{}") = FakeCore().apply {
        answer("agents", hub)
        answer("connections", """{"connections":[],"sections":[],"reviewCount":0}""")
        answer("refreshCapabilities", capabilities)
        answer("setAgentMode", """{"modes":{}}""")
        answer("mintTransportCredentials", """{"clientId":"cid","clientSecret":"secret","name":"GitHub Actions"}""")
    }

    private fun vm(core: FakeCore = core()) = AgentsConnectionsViewModel(
        core,
        UnconfinedTestDispatcher(),
        clock = { Instant.parse("2026-11-29T12:00:00Z") },
    ).apply { load() }

    private fun FakeCore.lastArg(kind: String, name: String) = (last(kind)?.get(name) as? JsonPrimitive)?.contentOrNull

    @Test
    fun `ADEV-443 Add under Can access lists the core's inbound tools, then Something else`() = runTest {
        val vm = vm()
        vm.startAdd(DIRECTION_INBOUND)
        assertEquals(
            listOf("claude-code", "copilot", "codex", "muse", "gemini-cli", "cursor", "github-actions", "chatgpt-actions"),
            vm.listed().map { it.id },
        )
        assertEquals(listOf("webhook-server", "custom-agent", "rest-api", "astrid-sdk"), vm.elsewhere().map { it.id })
        // The steps are the core's, the last one the test.
        assertEquals("test", vm.listed().first().steps.last().kind)
    }

    @Test
    fun `ADEV-443 Add under Astrid can access lists GitHub and the provider keys, with no Something else`() = runTest {
        val vm = vm()
        vm.startAdd(DIRECTION_OUTBOUND)
        assertEquals(listOf("github", "provider-claude", "provider-openai", "provider-gemini", "provider-muse"), vm.listed().map { it.id })
        assertTrue(vm.elsewhere().isEmpty())
    }

    @Test
    fun `ADEV-443 search narrows the list by name or description`() = runTest {
        val vm = vm()
        vm.startAdd(DIRECTION_INBOUND)
        vm.search("cursor")
        assertEquals(listOf("cursor"), vm.listed().map { it.id })
        vm.search("custom GPTs")
        assertEquals(listOf("chatgpt-actions"), vm.listed().map { it.id })
    }

    @Test
    fun `ADEV-443 works as is asked only when the tool can be more than one thing`() = runTest {
        val vm = vm()
        vm.startAdd(DIRECTION_INBOUND)
        // Claude Code can work as you or as claude@: ask.
        vm.pick("claude-code")
        assertEquals(AddStage.WorksAs("claude-code"), (vm.state.value.flow as ConnectionFlow.Add).stage)
        vm.back()
        // A webhook server works only as claude@: no question, straight to its steps.
        vm.pick("webhook-server")
        assertEquals(AddStage.Steps("webhook-server", "claude"), (vm.state.value.flow as ConnectionFlow.Add).stage)
        vm.back()
        // REST API works only as you.
        vm.pick("rest-api")
        assertEquals(AddStage.Steps("rest-api", null), (vm.state.value.flow as ConnectionFlow.Add).stage)
    }

    @Test
    fun `ADEV-443 an access key is made for the agent the connection works as`() = runTest {
        val core = core()
        val vm = vm(core)
        vm.startAdd(DIRECTION_INBOUND)
        vm.pick("github-actions")
        vm.worksAs("codex")
        vm.mintKey()
        assertEquals("githubActions", core.lastArg("mintTransportCredentials", "preset"))
        assertEquals("codex", core.lastArg("mintTransportCredentials", "agent"))
        assertEquals("secret", vm.state.value.minted?.clientSecret)
    }

    @Test
    fun `ADEV-443 a capability the server turns off hides its tools`() = runTest {
        val vm = vm(core("""{"integrations":{"mcp":false}}"""))
        vm.startAdd(DIRECTION_INBOUND)
        val ids = vm.listed().map { it.id }
        assertFalse("claude-code" in ids)
        assertTrue("github-actions" in ids)
    }

    @Test
    fun `ADEV-443 Connect asks who runs it, and I run it writes the mode and shows the tool's steps`() = runTest {
        val core = core()
        val vm = vm(core)
        vm.startConnect("claude")
        assertEquals(ConnectionFlow.ConnectAgent("claude", ConnectStage.CHOOSE), vm.state.value.flow)
        vm.chooseOwnership(astrid = false)
        assertEquals("claude", core.lastArg("setAgentMode", "agent"))
        assertEquals("polling", core.lastArg("setAgentMode", "mode"))
        assertEquals(ConnectStage.SELF, (vm.state.value.flow as ConnectionFlow.ConnectAgent).stage)
        assertEquals("claude-code", vm.connectEntry("claude")?.id)
    }

    @Test
    fun `ADEV-443 Astrid runs it writes api under the row's stored mailbox`() = runTest {
        val core = core()
        val vm = vm(core)
        vm.startConnect("codex")
        vm.chooseOwnership(astrid = true)
        assertEquals("openai", core.lastArg("setAgentMode", "agent"))
        assertEquals("api", core.lastArg("setAgentMode", "mode"))
        assertEquals(ConnectStage.ASTRID, (vm.state.value.flow as ConnectionFlow.ConnectAgent).stage)
        // Codex's I run it identity is codex@, so its steps are the Codex tool's.
        assertEquals("codex", vm.connectEntry("codex")?.id)
    }

    @Test
    fun `ADEV-443 an agent with no api mode is never offered Astrid runs it`() = runTest {
        val rows = vm().state.value.agents.associateBy { it.key }
        assertFalse(rows.getValue("muse").astridCanRun)
        assertTrue(rows.getValue("claude").astridCanRun)
    }

    @Test
    fun `ADEV-443 snippets the core describes as text are drawn here, the rest link to the web`() = runTest {
        val vm = vm()
        val entries = vm.state.value.catalog.associateBy { it.id }
        assertEquals("${Brand.baseUrl}/api/v1/oauth/token", entries.getValue("rest-api").snippetText())
        assertEquals("npm install @gracefultools/astrid-sdk", entries.getValue("astrid-sdk").snippetText())
        assertEquals("${Brand.baseUrl}/mcp", entries.getValue("cursor").snippetText())
        assertNull(entries.getValue("claude-code").snippetText())
        assertEquals("${Brand.baseUrl}/settings/agents-connections?connect=claude-code", entries.getValue("claude-code").webLink())
    }
}
