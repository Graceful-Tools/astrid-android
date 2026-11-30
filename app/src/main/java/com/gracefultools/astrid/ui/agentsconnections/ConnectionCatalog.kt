package com.gracefultools.astrid.ui.agentsconnections

import com.gracefultools.astrid.Brand
import kotlinx.serialization.Serializable

/** `inbound`: the tool can access the app. `outbound`: the app can access the tool. */
const val DIRECTION_INBOUND = "inbound"
const val DIRECTION_OUTBOUND = "outbound"

const val METHOD_SIGN_IN = "sign-in"
const val METHOD_ACCESS_KEY = "access-key"
const val METHOD_PROVIDER_KEY = "provider-key"
const val METHOD_AUTHORIZE = "authorize"

/** `custom` in `worksAs.agents` means "an agent you build", not a mailbox. */
private const val CUSTOM_PLACEHOLDER = "custom"

@Serializable
data class CatalogStep(val kind: String = "do", val text: String = "")

@Serializable
data class CatalogWorksAs(val agents: List<String> = emptyList(), val user: Boolean = false)

/** How the text to paste is made. Only the kinds the core describes as text are drawn here. */
@Serializable
data class CatalogSnippet(val kind: String = "", val text: String? = null, val harness: String? = null)

@Serializable
data class CatalogCredential(val kind: String = "", val preset: String = "")

/**
 * One entry of the core's `connectionCatalog` (ADEV-441, astrid-rules `agent_connections::catalog`):
 * one connectable tool or service. `{app}` and the agent domain arrive filled; `{origin}` is ours.
 */
@Serializable
data class CatalogEntry(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val direction: String = DIRECTION_INBOUND,
    val method: String = METHOD_SIGN_IN,
    val worksAs: CatalogWorksAs = CatalogWorksAs(),
    val steps: List<CatalogStep> = emptyList(),
    val snippet: CatalogSnippet = CatalogSnippet(),
    val credential: CatalogCredential? = null,
    val capability: String? = null,
    val service: String? = null,
    val keyPlaceholder: String? = null,
    val keyDocsUrl: String? = null,
    val somethingElse: Boolean = false,
) {
    /** The agent mailboxes it can work as. */
    val agents: List<String> get() = worksAs.agents.filter { it != CUSTOM_PLACEHOLDER }

    /**
     * The text to paste, for the snippet kinds that are text: a template over the server's origin,
     * a literal, or the MCP URL. Null for `loopConnect` and `actionsQueueGate`, whose recipes are
     * only web's so far (see [webLink]).
     */
    fun snippetText(origin: String = Brand.baseUrl): String? = when (snippet.kind) {
        "template" -> snippet.text?.replace("{origin}", origin)
        "literal" -> snippet.text
        "mcpUrl" -> "$origin/mcp"
        else -> null
    }

    /** web's stable direct link to this tool's flow (`connectionDirectLink`). */
    fun webLink(origin: String = Brand.baseUrl): String =
        "$origin/settings/agents-connections?connect=${java.net.URLEncoder.encode(id, "UTF-8")}"

    /** Whether picking it asks "works as you or as an agent" (web's `stageFor`): only when it can be more than one thing. */
    val asksWorksAs: Boolean
        get() = direction == DIRECTION_INBOUND && (if (worksAs.user) agents.isNotEmpty() else agents.size > 1)

    /** The stage picking it opens. */
    fun firstStage(): AddStage =
        if (asksWorksAs) AddStage.WorksAs(id) else AddStage.Steps(id, if (worksAs.user) null else agents.firstOrNull())

    fun matches(query: String): Boolean {
        val needle = query.trim().lowercase()
        return needle.isEmpty() || "$name $description".lowercase().contains(needle)
    }
}

/**
 * The entries this server offers. An entry's `capability` (`integrationMcp`, `githubConnection`, …)
 * is read from `refreshCapabilities`: `integrationX` from its `integrations.x`. Absent means offered,
 * as iOS's ServerCapabilities decodes it and as the hub already reads `mcp` and `customAgents`.
 */
fun List<CatalogEntry>.offered(integrations: Map<String, Boolean>): List<CatalogEntry> = filter { entry ->
    val capability = entry.capability ?: return@filter true
    val key = capability.removePrefix("integration").replaceFirstChar { it.lowercase() }
    integrations[key] ?: true
}

/** The sign-in entry that gives an "I run it" agent its steps (web's `connectionForAgent`). */
fun List<CatalogEntry>.forAgent(mailbox: String): CatalogEntry? =
    firstOrNull { it.direction == DIRECTION_INBOUND && it.method == METHOD_SIGN_IN && mailbox in it.worksAs.agents }
