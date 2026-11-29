package com.gracefultools.astrid.ui.agentsconnections

import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreRules
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.ui.agents.AgentHubAnswer
import com.gracefultools.astrid.ui.agents.HubCredential
import com.gracefultools.astrid.ui.agents.decode
import com.gracefultools.astrid.ui.agents.reason
import com.gracefultools.astrid.ui.agents.requiresWebSession
import com.gracefultools.astrid.ui.common.CoreViewModel
import com.gracefultools.astrid.ui.connections.Connection
import com.gracefultools.astrid.ui.connections.ConnectionsAnswer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant

/** One of the core's `agentRows` (ADEV-441): the agent rows in page order, and their identities. */
@Serializable
data class AgentRowSpec(
    val key: String = "",
    val label: String = "",
    val modeMailbox: String = "",
    val service: String = "",
    val pollMailbox: String = "",
    val otherMailbox: String = "",
    val mailboxes: List<String> = emptyList(),
    val oauth: Boolean = false,
)

/** The core's `agentSection`: where one connection is shown. `rowKey` only for `agent`. */
@Serializable
data class AgentSectionAnswer(val section: String = SECTION_CAN_ACCESS_APP, val rowKey: String? = null)

/** The core's `agentRowStatus`: Connected or not (the one rule, ADEV-437) and when it was last seen. */
@Serializable
data class AgentRowStatusAnswer(val connected: Boolean = false, val statusKey: String = "", val lastSeen: String? = null)

const val SECTION_AGENT = "agent"
const val SECTION_CAN_ACCESS_APP = "access-astrid"
const val SECTION_APP_CAN_ACCESS = "astrid-accesses"
const val CUSTOM_AGENTS_ROW = "custom-agents"

/** One agent row as drawn: the core's row, its stored mode, its status and the connections filed on it. */
data class AgentRowView(
    val key: String,
    val label: String = "",
    /** The mailbox the hub stores this row's mode under (the Codex row's is `openai`). */
    val modeMailbox: String = key,
    val mode: String = "off",
    val mailbox: String = "",
    val connected: Boolean = false,
    val lastSeen: String? = null,
    val connections: List<Connection> = emptyList(),
)

data class AgentsConnectionsState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val requiresWebSession: Boolean = false,
    val agents: List<AgentRowView> = emptyList(),
    /** Connections filed on the Custom Agents row: each custom agent is its own identity. */
    val customAgents: List<Connection> = emptyList(),
    val canAccessApp: List<Connection> = emptyList(),
    val appCanAccess: List<Connection> = emptyList(),
    /** Provider keys Astrid holds: rows under "Astrid can access" (spec: a key is never a second agent row). */
    val providerKeys: List<HubCredential> = emptyList(),
)

/**
 * Agents & Connections (ADEV-443, astrid-web `docs/specs/AGENTS_AND_CONNECTIONS.md`): one screen for
 * the agents, what can access the app, and what the app can access. The data is the core's `agents`
 * and `connections` answers; which section a connection belongs to, the agent rows and whether an
 * agent is connected are the core's rules (ADEV-441), so this screen agrees with web's.
 */
class AgentsConnectionsViewModel(
    private val core: Core,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val clock: () -> Instant = Instant::now,
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(AgentsConnectionsState())
    val state: StateFlow<AgentsConnectionsState> = _state.asStateFlow()

    fun load() = work {
        _state.update { it.copy(isLoading = it.agents.isEmpty(), error = null, requiresWebSession = false) }
        // Each half may fail alone: a page that refused to draw the agents because the connection
        // list failed would hide the thing somebody came to fix.
        val hub = runCatching { decode(AgentHubAnswer.serializer(), core.run(command("agents"))) }
        val connections = runCatching { decode(ConnectionsAnswer.serializer(), core.run(command("connections"))) }
        val failure = hub.exceptionOrNull() ?: connections.exceptionOrNull()
        try {
            val built = build(hub.getOrDefault(AgentHubAnswer()), connections.getOrNull()?.connections.orEmpty(), clock())
            _state.update { built.copy(isLoading = false, error = failure?.reason(), requiresWebSession = failure?.requiresWebSession() == true) }
        } catch (rules: Throwable) {
            _state.update { it.copy(isLoading = false, error = rules.reason()) }
        }
    }

    private fun build(hub: AgentHubAnswer, connections: List<Connection>, now: Instant): AgentsConnectionsState {
        val filed = connections.groupBy { section(it) }
        fun on(rowKey: String) = filed.filterKeys { it.section == SECTION_AGENT && it.rowKey == rowKey }.values.flatten()
        val appCanAccess = filed.filterKeys { it.section == SECTION_APP_CAN_ACCESS }.values.flatten()
        val webhookActive = appCanAccess.any { it.kind == "webhook" && it.status == "active" }
        val credentials = hub.credentials.associateBy { it.serviceId }

        val agents = rows().map { row ->
            val mode = hub.agents.firstOrNull { it.id == row.modeMailbox }?.mode ?: "off"
            val attached = on(row.key)
            val credentialConfigured = if (row.oauth) hub.copilot.connected else credentials[row.service]?.configured == true
            val status = status(mode, credentialConfigured, attached, webhookActive, now)
            AgentRowView(
                key = row.key,
                label = row.label,
                modeMailbox = row.modeMailbox,
                mode = mode,
                mailbox = "${identity(row.key, mode)}@${Brand.agentEmailDomain}",
                connected = status.connected,
                lastSeen = status.lastSeen,
                connections = attached,
            )
        }
        return AgentsConnectionsState(
            agents = agents,
            customAgents = on(CUSTOM_AGENTS_ROW),
            canAccessApp = filed.filterKeys { it.section == SECTION_CAN_ACCESS_APP }.values.flatten(),
            appCanAccess = appCanAccess,
            providerKeys = hub.credentials.filter { it.configured },
        )
    }

    // ── The core's rules (synchronous: pure functions over what the screen already holds) ─────

    private fun rows(): List<AgentRowSpec> = decode(ListSerializer(AgentRowSpec.serializer()), CoreRules.ask(command("agentRows")))

    private fun identity(rowKey: String, mode: String): String =
        decode(String.serializer(), CoreRules.ask(command("agentIdentity", "rowKey" to rowKey, "mode" to mode)))

    private fun section(connection: Connection): AgentSectionAnswer = decode(
        AgentSectionAnswer.serializer(),
        CoreRules.ask(command("agentSection", "connectionKind" to connection.kind, "actsAs" to connection.actsAs, "agentDomain" to Brand.agentEmailDomain)),
    )

    /** `lastWorkedAt` (ADEV-437's work evidence) is not in the core's `agents` answer yet, so it is absent. */
    private fun status(mode: String, credentialConfigured: Boolean, attached: List<Connection>, webhookActive: Boolean, now: Instant): AgentRowStatusAnswer =
        decode(
            AgentRowStatusAnswer.serializer(),
            CoreRules.ask(
                command(
                    "agentRowStatus",
                    "mode" to mode,
                    "credentialConfigured" to credentialConfigured,
                    "attached" to attached.map { mapOf("status" to it.status, "lastUsedAt" to it.lastUsedAt) },
                    "webhookActive" to webhookActive,
                    "now" to now.toString(),
                ),
            ),
        )
}
