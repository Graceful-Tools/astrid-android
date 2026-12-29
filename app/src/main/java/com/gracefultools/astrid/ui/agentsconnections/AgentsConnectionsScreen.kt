package com.gracefultools.astrid.ui.agentsconnections

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gracefultools.astrid.R
import com.gracefultools.astrid.ui.agents.ActionRow
import com.gracefultools.astrid.ui.agents.AgentRoutes
import com.gracefultools.astrid.ui.agents.BrandIcon
import com.gracefultools.astrid.ui.agents.Caption
import com.gracefultools.astrid.ui.agents.Caption2
import com.gracefultools.astrid.ui.agents.CopyableCodeBlock
import com.gracefultools.astrid.ui.agents.CredentialCopyRow
import com.gracefultools.astrid.ui.agents.FormDivider
import com.gracefultools.astrid.ui.agents.FormSection
import com.gracefultools.astrid.ui.agents.HubPage
import com.gracefultools.astrid.ui.agents.InlineButton
import com.gracefultools.astrid.ui.agents.LoadingRow
import com.gracefultools.astrid.ui.agents.ProblemLabel
import com.gracefultools.astrid.ui.agents.SegmentedControl
import com.gracefultools.astrid.ui.agents.WebSessionRequiredRow
import com.gracefultools.astrid.ui.agents.agentIcon
import com.gracefultools.astrid.ui.agents.displayDate
import com.gracefultools.astrid.ui.agents.ownershipOf
import com.gracefultools.astrid.ui.agents.Ownership
import com.gracefultools.astrid.ui.connections.Connection
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.CircleSize
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles

/** The route of the one settings entry. */
const val ROUTE_AGENTS_CONNECTIONS = "agents-connections"

/**
 * Agents & Connections (ADEV-443): the three sections of the shared spec (astrid-web
 * `docs/specs/DESIGN_SYSTEM.md` → *Agents & Connections screen*), in their order, never hidden when
 * empty: Agents, Can access the app, the app can access. Every connection is shown once, where the
 * core files it. Connect and Add open the catalog-driven flows ([ConnectionFlowPage]); Manage opens
 * the per-agent controls and the connection editor that Android already has.
 */
@Composable
fun AgentsConnectionsScreen(vm: AgentsConnectionsViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val app = stringResource(R.string.app_name)
    LaunchedEffect(Unit) { vm.load() }
    // Back from Connect or Manage: what changed there shows here.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() }

    if (state.flow != null) {
        ConnectionFlowPage(vm, state, onOpen)
        return
    }

    HubPage(stringResource(R.string.agents_connections_title), onBack) {
        Caption(stringResource(R.string.agents_connections_description, app), modifier = Modifier.fillMaxWidth())
        if (state.isLoading) {
            FormSection { LoadingRow(stringResource(R.string.settings_agents_loading)) }
            return@HubPage
        }
        state.error?.let { error ->
            FormSection {
                ProblemLabel(error)
                if (state.requiresWebSession) WebSessionRequiredRow()
            }
        }

        FormSection(
            modifier = Modifier.testTag("ac-section-agents"),
            header = stringResource(R.string.agents_connections_section_agents),
            footer = stringResource(R.string.agents_connections_section_agents_description),
        ) {
            state.messages?.let { messages ->
                MessagesRow(messages, app, vm::chooseMessagesRunner, vm::chooseMessagesAgent, vm::createComputerCredentials, vm::testComputer)
                FormDivider()
            }
            state.agents.forEach { row ->
                // Connect asks who runs it; Manage keeps the per-agent controls.
                AgentRow(row, app) { if (row.connected) onOpen(AgentRoutes.HUB) else vm.startConnect(row.key) }
                FormDivider()
            }
            state.customAgents.forEach { connection ->
                ConnectionRow(connection) { onOpen(AgentRoutes.CUSTOM) }
                FormDivider()
            }
            ActionRow(stringResource(R.string.settings_agents_custom_title), Icons.Filled.Add) { onOpen(AgentRoutes.CUSTOM) }
        }

        FormSection(
            modifier = Modifier.testTag("ac-section-can-access-app"),
            header = stringResource(R.string.agents_connections_section_can_access, app),
            footer = stringResource(R.string.agents_connections_section_can_access_description),
        ) {
            if (state.canAccessApp.isEmpty()) Caption(stringResource(R.string.settings_connections_empty))
            state.canAccessApp.forEach { connection ->
                ConnectionRow(connection) { onOpen(AgentRoutes.CONNECTIONS) }
                FormDivider()
            }
            ActionRow(stringResource(R.string.agents_connections_add), Icons.Filled.Add) { vm.startAdd(DIRECTION_INBOUND) }
        }

        FormSection(
            modifier = Modifier.testTag("ac-section-app-can-access"),
            header = stringResource(R.string.agents_connections_section_app_can_access, app),
            footer = stringResource(R.string.agents_connections_section_app_can_access_description, app),
        ) {
            state.providerKeys.forEach { key ->
                ManagedRow(
                    key.name.ifEmpty { key.serviceId },
                    leading = { Icon(Icons.Filled.Key, null, tint = AstridTheme.colors.textSecondary, modifier = Modifier.size(IconSize.md)) },
                    onManage = { onOpen(AgentRoutes.HUB) },
                )
                FormDivider()
            }
            state.appCanAccess.forEach { connection ->
                ConnectionRow(connection) { onOpen(AgentRoutes.CONNECTIONS) }
                FormDivider()
            }
            ActionRow(stringResource(R.string.agents_connections_add), Icons.Filled.Add) { vm.startAdd(DIRECTION_OUTBOUND) }
        }
    }
}

/**
 * Astrid's own row (ADEV-1287): who answers Messages, how fast that is and whose plan it uses, and
 * for "I run it" which agent answers (ADEV-1397) and the three steps that connect the person's
 * computer, as web shows them.
 */
@Composable
private fun MessagesRow(
    messages: MessagesRunner,
    app: String,
    onChoose: (Boolean) -> Unit,
    onChooseAgent: (MessagesAgent) -> Unit,
    onCreate: () -> Unit,
    onTest: () -> Unit,
) {
    val colors = AstridTheme.colors
    val agent = messages.agent
    Column(Modifier.fillMaxWidth().testTag("ac-messages"), verticalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s12)) {
            Image(painterResource(R.drawable.astrid_character), null, Modifier.size(CircleSize.compact))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
                Text(app, style = TextStyles.body, color = colors.textPrimary)
                Caption2(stringResource(R.string.chat_computer_choice))
            }
        }
        SegmentedControl(
            options = listOf(stringResource(R.string.settings_agents_ownership_user), stringResource(R.string.settings_agents_ownership_astrid, app)),
            selected = if (messages.ownComputer) 0 else 1,
            enabled = !messages.busy,
        ) { onChoose(it == 0) }
        if (messages.ownComputer) {
            Caption2(stringResource(R.string.chat_computer_which_agent))
            SegmentedControl(MessagesAgent.entries.map { stringResource(it.program) }, selected = agent.ordinal) { onChooseAgent(MessagesAgent.entries[it]) }
        }
        Caption(if (messages.ownComputer) stringResource(R.string.chat_computer_agent_note, stringResource(agent.plan)) else stringResource(R.string.chat_computer_server_note))
        messages.error?.let { ProblemLabel(it) }
        if (messages.ownComputer) {
            MessagesStep(1, stringResource(agent.installStep, stringResource(agent.program)))
            MessagesStep(2, stringResource(R.string.chat_computer_step_run))
            // The pair takes the button's place, so a second press cannot make a second key.
            val pair = messages.minted
            if (pair == null) {
                Box(Modifier.testTag("ac-messages-create")) {
                    InlineButton(stringResource(R.string.settings_agents_webhook_create_credentials), enabled = !messages.busy, onClick = onCreate)
                }
            } else {
                ProblemLabel(stringResource(R.string.settings_agents_webhook_credentials_warning), colors.warningInk)
                CredentialCopyRow(stringResource(R.string.settings_openclaw_credential_client_id), pair.clientId)
                CredentialCopyRow(stringResource(R.string.settings_openclaw_credential_client_secret), pair.clientSecret, secret = true)
            }
            CopyableCodeBlock(agent.command)
            // The option stays in one piece: a line may otherwise break after its hyphens.
            agent.modelNote?.let { Caption(stringResource(it).replace("--model ", "-\u2060-\u2060model\u00A0")) }
            MessagesStep(3, stringResource(R.string.chat_computer_step_test))
            Box(Modifier.testTag("ac-messages-test")) {
                InlineButton(stringResource(R.string.agents_connections_test), enabled = !messages.busy, onClick = onTest)
            }
            messages.connected?.let { connected ->
                Caption(
                    stringResource(if (connected) R.string.chat_computer_connected else R.string.chat_computer_not_seen),
                    if (connected) colors.successInk else colors.warningInk,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            displayDate(messages.lastSeenAt, withTime = true)?.let { Caption2(stringResource(R.string.agents_connections_last_seen, it), colors.textMuted) }
        }
    }
}

@Composable
private fun MessagesStep(number: Int, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
    Text("$number.", style = TextStyles.body, color = AstridTheme.colors.textPrimary)
    Text(text, style = TextStyles.body, color = AstridTheme.colors.textPrimary)
}

/** The spec's agent row: name and status, mailbox, how it is connected, last seen, one action. */
@Composable
private fun AgentRow(row: AgentRowView, app: String, onAction: () -> Unit) {
    val colors = AstridTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.small)).clickable(role = Role.Button, onClick = onAction).testTag("ac-agent-${row.key}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        BrandIcon(agentIcon(row.modeMailbox))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
                Text(row.label, style = TextStyles.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                StatusMark(row.connected)
            }
            Caption2(row.mailbox, colors.textMuted)
            if (row.connected) {
                val how = when (ownershipOf(row.mode)) {
                    Ownership.ASTRID -> stringResource(R.string.settings_agents_ownership_astrid, app)
                    else -> stringResource(R.string.settings_agents_ownership_user)
                }
                Caption2(listOfNotNull(how, row.connections.firstOrNull()?.name?.takeIf { it.isNotEmpty() }).joinToString(" · "))
            }
            Caption2(
                displayDate(row.lastSeen)?.let { stringResource(R.string.agents_connections_last_seen, it) }
                    ?: stringResource(R.string.agents_connections_never_seen),
            )
        }
        InlineButton(stringResource(if (row.connected) R.string.agents_connections_manage else R.string.agents_connections_connect), onClick = onAction)
    }
}

/** Connected is a filled circle with a check; Not connected an empty ring. Shape as well as colour, always labelled. */
@Composable
private fun StatusMark(connected: Boolean) {
    val colors = AstridTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s4)) {
        Icon(
            if (connected) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null,
            tint = if (connected) colors.successInk else colors.warningInk, modifier = Modifier.size(IconSize.sm),
        )
        Caption2(
            stringResource(if (connected) R.string.agents_connections_connected else R.string.agents_connections_not_connected),
            if (connected) colors.successInk else colors.warningInk,
        )
    }
}

/** The spec's connection row: name, works as, last used, one action (Manage). */
@Composable
private fun ConnectionRow(connection: Connection, onManage: () -> Unit) {
    val colors = AstridTheme.colors
    ManagedRow(connection.name.ifEmpty { connection.kind }, onManage = onManage) {
        Caption2(stringResource(R.string.agents_connections_works_as, connection.actsAs ?: stringResource(R.string.settings_connections_acts_as_you)))
        Caption2(
            stringResource(R.string.settings_connections_last_used, displayDate(connection.lastUsedAt) ?: stringResource(R.string.settings_connections_never)),
            colors.textMuted,
        )
    }
}

@Composable
private fun ManagedRow(title: String, leading: (@Composable () -> Unit)? = null, onManage: () -> Unit, lines: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.small)).clickable(role = Role.Button, onClick = onManage),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
            Text(title, style = TextStyles.body, color = AstridTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            lines()
        }
        InlineButton(stringResource(R.string.agents_connections_manage), onClick = onManage)
    }
}
