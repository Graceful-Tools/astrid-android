package com.gracefultools.astrid.ui.agentsconnections

import androidx.annotation.StringRes
import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.R
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreRules
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.model.ChatComputer
import com.gracefultools.astrid.model.ChatComputerStatus
import com.gracefultools.astrid.ui.agents.CustomAgentRegistration
import com.gracefultools.astrid.ui.agents.CustomAgent
import com.gracefultools.astrid.ui.agents.AgentHubAnswer
import com.gracefultools.astrid.ui.agents.HubCredential
import com.gracefultools.astrid.ui.agents.MintedClient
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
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
    /** The modes the hub allows this row. Without `api`, "Astrid runs it" is not offered. */
    val modes: List<String> = emptyList(),
    /** The provider-key service "Astrid runs it" uses, and whether the row runs on Copilot's grant instead. */
    val service: String = "",
    val oauth: Boolean = false,
    val keyStored: Boolean = false,
) {
    val astridCanRun: Boolean get() = "api" in modes
}

/**
 * The Connect flow's stages: who runs it; for "I run it", whose agent it is (ADEV-1383); then what
 * that choice needs. MINE and SELF are the same steps, for the person's own agent and the shared one.
 */
enum class ConnectStage { CHOOSE, WHOSE, MINE, SELF, ASTRID }

/** The Add flow's stages (web's `AddStage`). */
sealed interface AddStage {
    data object Pick : AddStage
    data object SomethingElse : AddStage
    data class WorksAs(val entryId: String) : AddStage
    /** `mailbox` is the agent it works as, or null when it works as the user. */
    data class Steps(val entryId: String, val mailbox: String?) : AddStage
}

/** The flow open over the screen, if any: Connect from an agent row, or Add from a section. */
sealed interface ConnectionFlow {
    data class ConnectAgent(val rowKey: String, val stage: ConnectStage = ConnectStage.CHOOSE) : ConnectionFlow
    data class Add(val direction: String, val stage: AddStage = AddStage.Pick, val query: String = "") : ConnectionFlow
}

/** The mailbox Astrid's own choice is stored under. */
private const val MESSAGES_MAILBOX = "astrid"

/** What the person runs on their computer, as web shows it. 1.6 is the first that can answer with Codex. */
private const val MESSAGES_COMPUTER_COMMAND = "npx --yes --package=@gracefultools/astrid-sdk@1.6 astrid-agent chat --install"

/**
 * The agents that can answer Messages from the person's computer (ADEV-1397), the default first: web's
 * `CHAT_HARNESSES` (`packages/astrid-sdk/src/chat-harness.ts`). One is added there only once it is
 * proven to use Astrid's tools and nothing else.
 */
enum class MessagesAgent(
    private val harness: String,
    /** The program to install, and whose plan pays for it: product names, not translated. */
    @StringRes val program: Int,
    @StringRes val plan: Int,
    /** The first step. It may name [program]. */
    @StringRes val installStep: Int = R.string.chat_computer_install_agent,
    /** The line about its model, when it has one. */
    @StringRes val modelNote: Int? = null,
) {
    CLAUDE("claude", R.string.messages_agent_claude_code, plan = R.string.messages_agent_claude, modelNote = R.string.chat_computer_model_note),

    /** Its helper reads the sign-in of GitHub's command line, not Copilot's own (ADEV-1435). */
    COPILOT("copilot", R.string.messages_agent_copilot, plan = R.string.messages_agent_copilot, installStep = R.string.chat_computer_install_copilot),
    CODEX("codex", R.string.messages_agent_codex, plan = R.string.messages_agent_chatgpt);

    val command: String get() = "$MESSAGES_COMPUTER_COMMAND --harness $harness"
}

/** Who answers Messages (ADEV-1287): the person's own computer ("I run it"), or the app on a key it holds. */
data class MessagesRunner(
    val ownComputer: Boolean,
    /** The agent the steps are for. Not saved: the command carries it, and that computer remembers it. */
    val agent: MessagesAgent = MessagesAgent.CLAUDE,
    /** When a computer last checked in, ISO; null when none has. */
    val lastSeenAt: String? = null,
    /** What the last Test found; null before one. */
    val connected: Boolean? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** The ID and secret the command asks for, the once the server shows them. In memory only. */
    val minted: MintedClient? = null,
) {
    /** The secret stays out of anything that prints the state. */
    override fun toString(): String = "MessagesRunner(ownComputer=$ownComputer, agent=$agent, connected=$connected, busy=$busy, minted=${minted != null})"
}

data class AgentsConnectionsState(
    /** Null where the server does not offer the choice. */
    val messages: MessagesRunner? = null,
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
    /** The core's catalog, less what this server's capabilities turn off. */
    val catalog: List<CatalogEntry> = emptyList(),
    val flow: ConnectionFlow? = null,
    val flowBusy: Boolean = false,
    val flowError: String? = null,
    /** The access key just made: shown once. */
    val minted: MintedClient? = null,
    /** Whether the server has personal agents, so "I run it" can ask whose. */
    val personalAgents: Boolean = false,
    /** The person's own agent the MINE steps are for. */
    val myAgent: String? = null,
    /** The personal agent just made, with its key: shown once. */
    val registration: CustomAgentRegistration? = null,
    /** The result of the last key test in a flow. */
    val keyWorks: Boolean? = null,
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
        reload()
        if (_state.value.messages?.ownComputer == true) readComputer()
    }

    // ── Who answers Messages (ADEV-1287) ──────────────────────────────────────────────────────

    /** The choice as the server has it. What was learned about the computer stands while the choice does. */
    private fun messagesRunner(hub: AgentHubAnswer?, shown: MessagesRunner?): MessagesRunner? {
        if (hub == null || shown?.busy == true) return shown
        val own = (hub.modes[MESSAGES_MAILBOX] ?: return null) == "polling"
        return if (shown?.ownComputer == own) shown else MessagesRunner(own)
    }

    private fun updateMessages(change: (MessagesRunner) -> MessagesRunner) =
        _state.update { it.copy(messages = it.messages?.let(change)) }

    /** "I run it" or "Astrid runs it". Shown at once, and put back if the server refuses. */
    fun chooseMessagesRunner(ownComputer: Boolean) = work {
        val before = _state.value.messages ?: return@work
        if (before.busy || before.ownComputer == ownComputer) return@work
        updateMessages { MessagesRunner(ownComputer, busy = true) }
        try {
            core.run(command("setAgentMode", "agent" to MESSAGES_MAILBOX, "mode" to if (ownComputer) "polling" else "api"))
        } catch (failure: Throwable) {
            updateMessages { before.copy(error = failure.reason()) }
            return@work
        }
        updateMessages { it.copy(busy = false) }
        if (ownComputer) readComputer()
    }

    fun chooseMessagesAgent(agent: MessagesAgent) = updateMessages { it.copy(agent = agent) }

    /** The pair the command asks for. Filed under Claude whichever agent answers, as web does: the computer names its own. */
    fun createComputerCredentials() = work {
        val shown = _state.value.messages ?: return@work
        if (shown.busy || shown.minted != null) return@work
        updateMessages { it.copy(busy = true, error = null) }
        val made = runCatching {
            decode(MintedClient.serializer(), core.run(command("mintTransportCredentials", "preset" to "ownComputer", "agent" to "claude")))
        }
        updateMessages { it.copy(busy = false, minted = made.getOrNull(), error = made.exceptionOrNull()?.reason()) }
    }

    /** Whether the person's computer has checked in. No answer is not a result. */
    fun testComputer() = work {
        updateMessages { it.copy(busy = true, connected = null, error = null) }
        val asked = readComputer()
        updateMessages { it.copy(busy = false, connected = asked.getOrNull()?.online, error = asked.exceptionOrNull()?.reason()) }
    }

    private suspend fun readComputer(): Result<ChatComputer> =
        runCatching { decode(ChatComputerStatus.serializer(), core.run(command("chatComputer"))).computer }
            .onSuccess { computer -> updateMessages { it.copy(lastSeenAt = computer.lastSeenAt) } }

    /** Re-read the rows; an open flow, its key and its result stay as they are. */
    private suspend fun reload() {
        // Each half may fail alone: a page that refused to draw the agents because the connection
        // list failed would hide the thing somebody came to fix.
        val hub = runCatching { decode(AgentHubAnswer.serializer(), core.run(command("agents"))) }
        val connections = runCatching { decode(ConnectionsAnswer.serializer(), core.run(command("connections"))) }
        val integrations = runCatching { integrations(core.run(command("refreshCapabilities"))) }.getOrDefault(emptyMap())
        val failure = hub.exceptionOrNull() ?: connections.exceptionOrNull()
        try {
            val built = build(hub.getOrDefault(AgentHubAnswer()), connections.getOrNull()?.connections.orEmpty(), clock())
            val catalog = catalog().offered(integrations)
            _state.update {
                built.copy(
                    messages = messagesRunner(hub.getOrNull(), it.messages),
                    isLoading = false,
                    error = failure?.reason(),
                    requiresWebSession = failure?.requiresWebSession() == true,
                    catalog = catalog,
                    personalAgents = integrations["customAgents"] ?: true,
                    myAgent = it.myAgent,
                    registration = it.registration,
                    flow = it.flow,
                    flowBusy = it.flowBusy,
                    flowError = it.flowError,
                    minted = it.minted,
                    keyWorks = it.keyWorks,
                )
            }
        } catch (rules: Throwable) {
            _state.update { it.copy(isLoading = false, error = rules.reason()) }
        }
    }

    /** `refreshCapabilities`' `integrations` switches. */
    private fun integrations(answer: JsonElement): Map<String, Boolean> =
        ((answer as? JsonObject)?.get("integrations") as? JsonObject).orEmpty().mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()?.let { key to it }
        }.toMap()

    private fun build(hub: AgentHubAnswer, connections: List<Connection>, now: Instant): AgentsConnectionsState {
        val filed = connections.groupBy { section(it) }
        fun on(rowKey: String) = filed.filterKeys { it.section == SECTION_AGENT && it.rowKey == rowKey }.values.flatten()
        val appCanAccess = filed.filterKeys { it.section == SECTION_APP_CAN_ACCESS }.values.flatten()
        val webhookActive = appCanAccess.any { it.kind == "webhook" && it.status == "active" }
        val credentials = hub.credentials.associateBy { it.serviceId }

        val agents = rows().map { row ->
            val agent = hub.agents.firstOrNull { it.id == row.modeMailbox }
            val mode = agent?.mode ?: "off"
            val attached = on(row.key)
            val credentialConfigured = if (row.oauth) hub.copilot.connected else credentials[row.service]?.configured == true
            // As web's agent-hub.tsx: the newest work evidence over every mailbox the row answers as.
            val lastWorkedAt = (row.mailboxes.ifEmpty { listOf(row.modeMailbox) })
                .mapNotNull { hub.lastWorkedAt["$it@${Brand.agentEmailDomain}"] }
                .maxByOrNull { Instant.parse(it) }
            val status = status(mode, credentialConfigured, attached, webhookActive, lastWorkedAt, now)
            AgentRowView(
                key = row.key,
                label = row.label,
                modeMailbox = row.modeMailbox,
                mode = mode,
                mailbox = "${identity(row.key, mode)}@${Brand.agentEmailDomain}",
                connected = status.connected,
                lastSeen = status.lastSeen,
                connections = attached,
                // A row the hub does not list is offered nothing beyond "I run it".
                modes = agent?.modes ?: listOf("polling", "off"),
                service = row.service,
                oauth = row.oauth,
                keyStored = credentialConfigured,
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

    // ── Connect and Add (slice 2) ─────────────────────────────────────────────────────────────

    // web's ConnectionFlows.tsx: a tool needs no code here, adding a catalog entry in the core adds
    // it to the list, to its steps and to its link.

    fun entry(id: String): CatalogEntry? = _state.value.catalog.firstOrNull { it.id == id }

    fun startAdd(direction: String) = open(ConnectionFlow.Add(direction))

    fun startConnect(rowKey: String) = open(ConnectionFlow.ConnectAgent(rowKey))

    private fun open(flow: ConnectionFlow) =
        _state.update { it.copy(flow = flow, flowError = null, minted = null, keyWorks = null) }

    fun closeFlow() = _state.update { it.copy(flow = null, flowError = null, minted = null, keyWorks = null) }

    private fun updateAdd(change: (ConnectionFlow.Add) -> ConnectionFlow.Add) = _state.update { state ->
        val add = state.flow as? ConnectionFlow.Add ?: return@update state
        state.copy(flow = change(add), flowError = null, minted = null, keyWorks = null)
    }

    fun search(query: String) = updateAdd { it.copy(query = query) }

    fun pick(entryId: String) {
        val entry = entry(entryId) ?: return
        updateAdd { it.copy(stage = entry.firstStage()) }
    }

    fun openSomethingElse() = updateAdd { it.copy(stage = AddStage.SomethingElse) }

    fun worksAs(mailbox: String?) = updateAdd { add ->
        val stage = add.stage as? AddStage.WorksAs ?: return@updateAdd add
        add.copy(stage = AddStage.Steps(stage.entryId, mailbox))
    }

    /** One stage back; from the first stage, the flow closes. */
    fun back() {
        when (val flow = _state.value.flow) {
            is ConnectionFlow.Add -> if (flow.stage == AddStage.Pick) closeFlow() else updateAdd { it.copy(stage = AddStage.Pick) }
            is ConnectionFlow.ConnectAgent ->
                when (flow.stage) {
                    ConnectStage.CHOOSE -> closeFlow()
                    ConnectStage.MINE, ConnectStage.SELF -> toStage(flow, if (_state.value.personalAgents) ConnectStage.WHOSE else ConnectStage.CHOOSE)
                    ConnectStage.WHOSE, ConnectStage.ASTRID -> toStage(flow, ConnectStage.CHOOSE)
                }
            null -> Unit
        }
    }

    private fun toStage(flow: ConnectionFlow.ConnectAgent, stage: ConnectStage) =
        _state.update { it.copy(flow = flow.copy(stage = stage), flowError = null, keyWorks = null) }

    /** "I run it": whose, where the server has personal agents; else straight to the shared agent's steps. */
    fun runItMyself() {
        val flow = _state.value.flow as? ConnectionFlow.ConnectAgent ?: return
        if (_state.value.personalAgents) toStage(flow, ConnectStage.WHOSE) else chooseOwnership(astrid = false)
    }

    /**
     * "Just mine" (ADEV-1383): the person's own agent of this kind. One they already have is used,
     * and if that cannot be read none is made, so a second visit never leaves them with two. Who
     * runs the shared agent is a separate choice and stays as it is.
     */
    fun chooseJustMine() {
        val flow = _state.value.flow as? ConnectionFlow.ConnectAgent ?: return
        if (_state.value.flowBusy) return
        work {
            flowAction(reload = false) {
                val mine = decode(ListSerializer(CustomAgent.serializer()), core.run(command("customAgents"))).firstOrNull { it.kind == flow.rowKey }
                val made = if (mine != null) null
                else decode(CustomAgentRegistration.serializer(), core.run(command("registerCustomAgent", "agentKind" to flow.rowKey)))
                // The key is shown once, so it is kept even if the person has gone back meanwhile.
                _state.update {
                    it.copy(
                        registration = made ?: it.registration, myAgent = mine?.name ?: made?.agent?.name,
                        flow = if (it.flow == flow) flow.copy(stage = ConnectStage.MINE) else it.flow,
                    )
                }
            }
        }
    }

    fun dismissRegistration() = _state.update { it.copy(registration = null) }

    /** The open Add flow's list: its direction's entries that match the search, less "Something else". */
    fun listed(): List<CatalogEntry> = search(somethingElse = false)

    /** What "Something else" holds: only inbound has one. */
    fun elsewhere(): List<CatalogEntry> = search(somethingElse = true)

    private fun search(somethingElse: Boolean): List<CatalogEntry> {
        val add = _state.value.flow as? ConnectionFlow.Add ?: return emptyList()
        if (somethingElse && add.direction != DIRECTION_INBOUND) return emptyList()
        return _state.value.catalog.filter { it.direction == add.direction && it.somethingElse == somethingElse && it.matches(add.query) }
    }

    /** The tool whose steps "I run it" shows: the one that signs in as the row's own (polling) identity. */
    fun connectEntry(rowKey: String): CatalogEntry? = _state.value.catalog.forAgent(identity(rowKey, "polling"))

    /**
     * "I run it" or "Astrid runs it", stored as the row's mode, as web's `onChoose` and the hub's
     * `selectOwnership` store it: re-choosing "I run it" keeps a webhook, entering it writes polling.
     */
    fun chooseOwnership(astrid: Boolean) = work {
        val flow = _state.value.flow as? ConnectionFlow.ConnectAgent ?: return@work
        val row = _state.value.agents.firstOrNull { it.key == flow.rowKey } ?: return@work
        val mode = when {
            astrid -> "api".takeIf { row.astridCanRun && row.mode != "api" }
            row.mode == "polling" || row.mode == "webhook" -> null
            else -> if ("polling" in row.modes) "polling" else "webhook"
        }
        if (astrid && !row.astridCanRun) return@work
        _state.update { it.copy(flow = flow.copy(stage = if (astrid) ConnectStage.ASTRID else ConnectStage.SELF)) }
        if (mode != null) flowAction { core.run(command("setAgentMode", "agent" to row.modeMailbox, "mode" to mode)) }
    }

    /** An access-key entry's one click: a key for the agent it works as, shown once. */
    fun mintKey() = work {
        val stage = (_state.value.flow as? ConnectionFlow.Add)?.stage as? AddStage.Steps ?: return@work
        val entry = entry(stage.entryId) ?: return@work
        val preset = entry.credential?.preset ?: return@work
        val agent = stage.mailbox ?: entry.agents.firstOrNull() ?: "claude"
        flowAction(reload = false) {
            val minted = decode(MintedClient.serializer(), core.run(command("mintTransportCredentials", "preset" to preset, "agent" to agent)))
            _state.update { it.copy(minted = minted) }
        }
    }

    fun dismissMinted() = _state.update { it.copy(minted = null) }

    /** The provider-key entry for a service: its key placeholder and where to get one. */
    fun keyEntry(service: String): CatalogEntry? =
        _state.value.catalog.firstOrNull { it.method == METHOD_PROVIDER_KEY && it.service == service }

    /** "Astrid runs it" and a provider key from Add: save the pasted key, then the rows re-read. */
    fun saveKey(service: String, key: String) = work {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return@work
        flowAction { core.run(command("saveAgentCredential", "serviceId" to service, "key" to trimmed)) }
    }

    fun testKey(service: String) = work {
        flowAction(reload = false) {
            val works = ((core.run(command("testAgentCredential", "serviceId" to service)) as? JsonObject)?.get("works") as? JsonPrimitive)
                ?.contentOrNull?.toBooleanStrictOrNull() ?: false
            _state.update { it.copy(keyWorks = works) }
        }
    }

    private suspend fun flowAction(reload: Boolean = true, block: suspend () -> Unit) {
        _state.update { it.copy(flowBusy = true, flowError = null) }
        try {
            block()
            if (reload) reload()
        } catch (failure: Throwable) {
            _state.update { it.copy(flowError = failure.reason()) }
        } finally {
            _state.update { it.copy(flowBusy = false) }
        }
    }

    // ── The core's rules (synchronous: pure functions over what the screen already holds) ─────

    private fun catalog(): List<CatalogEntry> = decode(
        ListSerializer(CatalogEntry.serializer()),
        CoreRules.ask(command("connectionCatalog", "app" to Brand.appName, "agentDomain" to Brand.agentEmailDomain)),
    )

    private fun rows(): List<AgentRowSpec> = decode(ListSerializer(AgentRowSpec.serializer()), CoreRules.ask(command("agentRows")))

    private fun identity(rowKey: String, mode: String): String =
        decode(String.serializer(), CoreRules.ask(command("agentIdentity", "rowKey" to rowKey, "mode" to mode)))

    private fun section(connection: Connection): AgentSectionAnswer = decode(
        AgentSectionAnswer.serializer(),
        CoreRules.ask(command("agentSection", "connectionKind" to connection.kind, "actsAs" to connection.actsAs, "agentDomain" to Brand.agentEmailDomain)),
    )

    /** `lastWorkedAt` is ADEV-437's work evidence, which the core's `agents` answer carries since ADEV-459. */
    private fun status(
        mode: String,
        credentialConfigured: Boolean,
        attached: List<Connection>,
        webhookActive: Boolean,
        lastWorkedAt: String?,
        now: Instant,
    ): AgentRowStatusAnswer =
        decode(
            AgentRowStatusAnswer.serializer(),
            CoreRules.ask(
                command(
                    "agentRowStatus",
                    "mode" to mode,
                    "credentialConfigured" to credentialConfigured,
                    "attached" to attached.map { mapOf("status" to it.status, "lastUsedAt" to it.lastUsedAt) },
                    "webhookActive" to webhookActive,
                    "lastWorkedAt" to lastWorkedAt,
                    "now" to now.toString(),
                ),
            ),
        )
}
