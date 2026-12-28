package com.gracefultools.astrid.ui.agentsconnections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.R
import com.gracefultools.astrid.ui.agents.ActionRow
import com.gracefultools.astrid.ui.agents.AgentRoutes
import com.gracefultools.astrid.ui.agents.BrandIcon
import com.gracefultools.astrid.ui.agents.Caption
import com.gracefultools.astrid.ui.agents.Caption2
import com.gracefultools.astrid.ui.agents.CopyableCodeBlock
import com.gracefultools.astrid.ui.agents.CredentialsSheet
import com.gracefultools.astrid.ui.agents.FormDivider
import com.gracefultools.astrid.ui.agents.FormSection
import com.gracefultools.astrid.ui.agents.FormTextField
import com.gracefultools.astrid.ui.agents.HubPage
import com.gracefultools.astrid.ui.agents.InlineButton
import com.gracefultools.astrid.ui.agents.NavRow
import com.gracefultools.astrid.ui.agents.ProblemLabel
import com.gracefultools.astrid.ui.agents.TransportCredentialsSheet
import com.gracefultools.astrid.ui.agents.agentIcon
import com.gracefultools.astrid.ui.agents.openInCustomTab
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.AvatarSize
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles

/**
 * The two flows the Agents & Connections screen opens (ADEV-443 slice 2), drawn from the core's
 * connection catalog as web's `components/Settings/ConnectionFlows.tsx` draws them. Web opens a
 * dialog; here each flow is a page of its own, as the rest of Settings is (docs/PARITY.md).
 *
 *   Connect an agent: "I run it" or "Astrid runs it"; "I run it" asks whether it is just mine or the
 *                     shared agent (ADEV-1383); then that tool's steps or the provider key.
 *   Add:              a searchable list of names plus "Something else"; then, only when the tool
 *                     can be more than one thing, "works as me or as an agent"; then the steps.
 */
@Composable
internal fun ConnectionFlowPage(vm: AgentsConnectionsViewModel, state: AgentsConnectionsState, onOpen: (String) -> Unit) {
    when (val flow = state.flow) {
        is ConnectionFlow.ConnectAgent -> ConnectAgentPage(vm, state, flow, onOpen)
        is ConnectionFlow.Add -> AddConnectionPage(vm, state, flow, onOpen)
        null -> Unit
    }
    state.minted?.let { TransportCredentialsSheet(it, onDone = vm::dismissMinted) }
    state.registration?.let { CredentialsSheet(it, onDone = vm::dismissRegistration) }
}

@Composable
private fun ConnectAgentPage(vm: AgentsConnectionsViewModel, state: AgentsConnectionsState, flow: ConnectionFlow.ConnectAgent, onOpen: (String) -> Unit) {
    val app = stringResource(R.string.app_name)
    val row = state.agents.firstOrNull { it.key == flow.rowKey } ?: return
    HubPage(stringResource(R.string.agents_connections_connect_agent_title, row.label), onBack = vm::back) {
        // The shared agent's address, which a personal agent does not have.
        if (flow.stage != ConnectStage.WHOSE && flow.stage != ConnectStage.MINE) {
            Caption(stringResource(R.string.agents_connections_connect_agent_description, row.label, row.mailbox), modifier = Modifier.fillMaxWidth())
        }
        state.flowError?.let { FormSection { ProblemLabel(it) } }
        when (flow.stage) {
            ConnectStage.CHOOSE -> FormSection(Modifier.testTag("ac-connect-choose")) {
                ChoiceRow(Icons.Filled.Terminal, stringResource(R.string.settings_agents_ownership_user), stringResource(R.string.agents_connections_self_description, row.label, app)) {
                    vm.runItMyself()
                }
                if (row.astridCanRun) {
                    FormDivider()
                    ChoiceRow(Icons.Filled.Cloud, stringResource(R.string.settings_agents_ownership_astrid, app), stringResource(R.string.agents_connections_astrid_description, app)) {
                        vm.chooseOwnership(astrid = true)
                    }
                }
            }
            ConnectStage.WHOSE -> FormSection(Modifier.testTag("ac-connect-whose")) {
                ChoiceRow(Icons.Filled.Person, stringResource(R.string.agents_connections_just_mine), stringResource(R.string.agents_connections_just_mine_description), vm::chooseJustMine)
                FormDivider()
                ChoiceRow(Icons.Filled.SmartToy, stringResource(R.string.agents_connections_shared, row.label), stringResource(R.string.agents_connections_shared_description, row.label, row.mailbox)) {
                    vm.chooseOwnership(astrid = false)
                }
            }
            ConnectStage.MINE, ConnectStage.SELF -> {
                val mine = flow.stage == ConnectStage.MINE
                state.myAgent?.takeIf { mine }?.let { name ->
                    FormSection {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s12)) {
                            BrandIcon(agentIcon(row.key), size = AvatarSize.md)
                            Text(name, style = TextStyles.headline, color = AstridTheme.colors.textPrimary)
                        }
                    }
                }
                val entry = vm.connectEntry(row.key)
                if (entry == null) FormSection { Caption(stringResource(R.string.agents_connections_no_steps, row.label)) }
                else EntrySteps(vm, state, entry, mailbox = row.mailbox.substringBefore('@').takeUnless { mine }, onOpen = onOpen)
                DoneSection(vm)
            }
            ConnectStage.ASTRID -> {
                FormSection {
                    Caption(stringResource(if (row.keyStored) R.string.agents_connections_key_in_use else R.string.agents_connections_key_needed, row.label, app))
                    if (row.oauth) {
                        // Copilot runs on the GitHub grant, which the hub's Copilot control holds.
                        ActionRow(stringResource(R.string.settings_agents_copilot_connect), small = true) { onOpen(AgentRoutes.HUB) }
                    } else {
                        KeyField(vm, state, row.service, vm.keyEntry(row.service))
                    }
                }
                DoneSection(vm)
            }
        }
    }
}

@Composable
private fun AddConnectionPage(vm: AgentsConnectionsViewModel, state: AgentsConnectionsState, flow: ConnectionFlow.Add, onOpen: (String) -> Unit) {
    val app = stringResource(R.string.app_name)
    val inbound = flow.direction == DIRECTION_INBOUND
    val current = when (val stage = flow.stage) {
        is AddStage.WorksAs -> vm.entry(stage.entryId)
        is AddStage.Steps -> vm.entry(stage.entryId)
        else -> null
    }
    val title = current?.let { stringResource(R.string.agents_connections_add_connect, it.name) }
        ?: stringResource(if (inbound) R.string.agents_connections_add_title_inbound else R.string.agents_connections_add_title_outbound, app)
    HubPage(title, onBack = vm::back) {
        Caption(
            current?.description ?: stringResource(if (inbound) R.string.agents_connections_add_description_inbound else R.string.agents_connections_add_description_outbound, app),
            modifier = Modifier.fillMaxWidth(),
        )
        state.flowError?.let { FormSection { ProblemLabel(it) } }
        when (val stage = flow.stage) {
            AddStage.Pick -> {
                FormTextField(value = flow.query, onChange = vm::search, placeholder = stringResource(R.string.agents_connections_search))
                val listed = vm.listed()
                FormSection(Modifier.testTag("ac-picker")) {
                    listed.forEach { entry ->
                        EntryRow(entry) { vm.pick(entry.id) }
                        FormDivider()
                    }
                    if (listed.isEmpty() && vm.elsewhere().isEmpty()) Caption(stringResource(R.string.agents_connections_add_empty))
                    if (inbound) {
                        ChoiceRow(Icons.Filled.Terminal, stringResource(R.string.agents_connections_something_else), stringResource(R.string.agents_connections_something_else_description)) {
                            vm.openSomethingElse()
                        }
                    }
                }
            }
            AddStage.SomethingElse -> FormSection(Modifier.testTag("ac-something-else")) {
                vm.elsewhere().forEachIndexed { index, entry ->
                    if (index > 0) FormDivider()
                    ChoiceRow(Icons.Filled.Terminal, entry.name, entry.description) { vm.pick(entry.id) }
                }
            }
            is AddStage.WorksAs -> current?.let { entry ->
                FormSection(header = stringResource(R.string.agents_connections_works_as_title, entry.name)) {
                    if (entry.worksAs.user) {
                        ChoiceRow(Icons.Filled.Person, stringResource(R.string.agents_connections_works_as_me), stringResource(R.string.agents_connections_works_as_me_description)) {
                            vm.worksAs(null)
                        }
                    }
                    entry.agents.forEachIndexed { index, mailbox ->
                        if (index > 0 || entry.worksAs.user) FormDivider()
                        ChoiceRow(Icons.Filled.SmartToy, stringResource(R.string.agents_connections_works_as, address(mailbox)), stringResource(R.string.agents_connections_works_as_agent_description)) {
                            vm.worksAs(mailbox)
                        }
                    }
                }
            }
            is AddStage.Steps -> current?.let { entry ->
                EntrySteps(vm, state, entry, stage.mailbox, onOpen)
                DoneSection(vm)
            }
        }
    }
}

private fun address(mailbox: String) = "$mailbox@${Brand.agentEmailDomain}"

/** Everything one entry asks of the user, by how it connects (web's `ConnectionSteps`). */
@Composable
private fun EntrySteps(vm: AgentsConnectionsViewModel, state: AgentsConnectionsState, entry: CatalogEntry, mailbox: String?, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    FormSection(Modifier.testTag("ac-steps-${entry.id}")) {
        if (mailbox != null && entry.method != METHOD_PROVIDER_KEY && entry.method != METHOD_AUTHORIZE) {
            Caption2(stringResource(R.string.agents_connections_works_as, address(mailbox)), AstridTheme.colors.textMuted)
        }
        entry.steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
                Text("${index + 1}.", style = TextStyles.body, color = AstridTheme.colors.textPrimary)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
                    if (step.kind == "test") Caption2(stringResource(R.string.agents_connections_test).uppercase(), AstridTheme.colors.textMuted)
                    Text(step.text, style = TextStyles.body, color = AstridTheme.colors.textPrimary)
                }
            }
        }
    }
    when (entry.method) {
        METHOD_PROVIDER_KEY -> entry.service?.let { service -> FormSection { KeyField(vm, state, service, entry) } }
        METHOD_AUTHORIZE -> FormSection {
            // Installing the GitHub app happens on the web.
            ActionRow(stringResource(R.string.agents_connections_open_github), Icons.Filled.Public) { openInCustomTab(context, entry.webLink()) }
        }
        else -> {
            FormSection {
                when {
                    entry.id == "custom-agent" -> NavRow(stringResource(R.string.settings_agents_custom_title)) { onOpen(AgentRoutes.CUSTOM) }
                    entry.id == "webhook-server" -> {
                        NavRow(stringResource(R.string.settings_agents_webhook_configure)) { onOpen(AgentRoutes.WEBHOOK) }
                        MintRow(vm, state, entry)
                    }
                    entry.method == METHOD_ACCESS_KEY -> MintRow(vm, state, entry)
                }
                if (entry.id != "custom-agent") {
                    val snippet = entry.snippetText()
                    if (snippet != null) {
                        Caption2(stringResource(R.string.agents_connections_snippet))
                        CopyableCodeBlock(snippet)
                    } else {
                        // The connect command and the workflow file are written by web's recipes only, so far.
                        ActionRow(stringResource(R.string.settings_agents_open_web), Icons.Filled.Public, small = true) { openInCustomTab(context, entry.webLink()) }
                    }
                }
            }
        }
    }
}

/** One click makes the key, shown once (web's `AgentCredentialsCard`). Only in Add, where the entry's agent is chosen. */
@Composable
private fun MintRow(vm: AgentsConnectionsViewModel, state: AgentsConnectionsState, entry: CatalogEntry) {
    if (entry.credential == null || state.flow !is ConnectionFlow.Add) return
    ActionRow(stringResource(R.string.settings_agents_webhook_create_credentials), Icons.Filled.Key, busy = state.flowBusy, onClick = vm::mintKey)
}

/** Paste, save and test a provider key, as the hub's key editor does. */
@Composable
private fun KeyField(vm: AgentsConnectionsViewModel, state: AgentsConnectionsState, service: String, entry: CatalogEntry?) {
    val context = LocalContext.current
    val colors = AstridTheme.colors
    var input by remember(service) { mutableStateOf("") }
    val stored = state.providerKeys.any { it.serviceId == service }
    FormTextField(
        value = input,
        onChange = { input = it },
        placeholder = if (stored) stringResource(R.string.settings_agents_key_replace_placeholder)
        else entry?.keyPlaceholder ?: stringResource(R.string.settings_agents_manage_key),
        secret = true,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s8)) {
        InlineButton(stringResource(R.string.agents_actions_save), enabled = input.isNotBlank() && !state.flowBusy) {
            vm.saveKey(service, input)
            input = ""
        }
        if (stored) InlineButton(stringResource(R.string.settings_agents_test_key), enabled = !state.flowBusy) { vm.testKey(service) }
        state.keyWorks?.let { works ->
            Icon(
                if (works) Icons.Filled.CheckCircle else Icons.Filled.Cancel, null,
                tint = if (works) colors.successInk else colors.errorInk, modifier = Modifier.size(IconSize.md),
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s4)) {
        Caption2(stringResource(R.string.settings_agents_key_footer), modifier = Modifier.weight(1f, fill = false))
        entry?.keyDocsUrl?.let { url -> InlineButton(stringResource(R.string.settings_agents_get_key)) { openInCustomTab(context, url) } }
    }
}

@Composable
private fun DoneSection(vm: AgentsConnectionsViewModel) = FormSection {
    ActionRow(stringResource(R.string.actions_done), onClick = vm::closeFlow)
}

@Composable
private fun EntryRow(entry: CatalogEntry, onClick: () -> Unit) =
    ChoiceRow(if (entry.agents.isNotEmpty()) Icons.Filled.SmartToy else Icons.Filled.Person, entry.name, entry.description, onClick)

/** A choice: icon, title, one line of description, a chevron (web's `FlowChoice`). */
@Composable
private fun ChoiceRow(icon: ImageVector, title: String, description: String, onClick: () -> Unit) =
    NavRow(title, description, leading = { Icon(icon, null, tint = AstridTheme.colors.textSecondary, modifier = Modifier.size(IconSize.lg)) }, onClick = onClick)
