package com.gracefultools.astrid.ui.lists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.ListInvite
import com.gracefultools.astrid.model.Member
import com.gracefultools.astrid.model.UserSummary
import com.gracefultools.astrid.ui.common.Avatar
import com.gracefultools.astrid.ui.common.CoreLabels
import com.gracefultools.astrid.ui.common.initialsOf
import com.gracefultools.astrid.ui.detail.PickRow
import com.gracefultools.astrid.ui.detail.PickerSheet
import com.gracefultools.astrid.ui.theme.AvatarSize
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.IosSystemColors
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.Gap

/**
 * iOS ListMembershipTab: the roster (owner first, members, pending invitations), Add Member, Share,
 * AI Agents and List Privacy for admins, then Leave List — or, for the owner, Transfer ownership.
 */
@Composable
internal fun ListMembersTab(state: ListSettingsState, vm: ListSettingsViewModel, onOpenProfile: (String) -> Unit = {}) {
    val settings = state.settings ?: return
    val colors = AstridTheme.colors
    var adding by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    LaunchedEffect(settings.canTransferOwnership) { if (settings.canTransferOwnership) vm.loadTransfer() }
    // Again when the members change: a new role changes which of my agents I may add.
    LaunchedEffect(settings.members) { vm.loadOwnAgents() }
    LaunchedEffect(settings.canManageList) { if (settings.canManageList && state.agentOptions == null) vm.loadAgentOptions() }

    FormColumn {
        if (state.showsProjectPeople) ProjectPeopleSections(state, vm, onOpenProfile)
        else FormSection(stringResource(R.string.lists_members)) {
            var first = true
            val divider: @Composable () -> Unit = { if (!first) FormDivider(); first = false }
            state.owner?.let { owner ->
                divider()
                PersonRow(owner, onOpen = { onOpenProfile(owner.id) }) { Text(stringResource(R.string.lists_owner), style = TextStyles.caption, color = colors.textMuted) }
            }
            state.otherMembers.forEach { member ->
                divider()
                MemberRow(member, settings.canManageMembers, vm, onOpenProfile)
            }
            if (settings.canManageMembers) state.pendingInvitations.forEach { invite ->
                divider()
                InvitationRow(invite) { CancelInvitation(invite, vm) }
            }
        }

        if (settings.canManageMembers || state.canAddToProject) {
            FormSection {
                FormButtonRow(Icons.Outlined.PersonAdd, stringResource(R.string.lists_add_member), colors.accentInk) { adding = true }
            }
        }

        FormSection(stringResource(R.string.actions_share), footer = stringResource(R.string.lists_share_list_description)) {
            FormButtonRow(Icons.Outlined.IosShare, stringResource(R.string.lists_share_list), colors.accentInk) { sharing = true; vm.requestShareLink() }
        }

        if (state.ownAgents.isNotEmpty()) YourAgentsSection(state.ownAgents, vm)

        // AI Agents — admins, when the account has agents (listAgentOptions).
        val own = state.ownAgents.map { it.agent.id }.toSet()
        val agents = state.agentOptions?.agents.orEmpty().filterNot { it.id in own }
        if (settings.canManageList && agents.isNotEmpty()) {
            val github = state.agentOptions?.githubConnected == true
            FormSection(
                stringResource(if (github) R.string.lists_ai_coding_agents else R.string.lists_ai_agents),
                footer = if (github) null else stringResource(R.string.lists_connect_github_description),
                header = { Icon(Icons.Outlined.Memory, null, tint = AstridTheme.colors.tokens.agentInk, modifier = Modifier.size(IconSize.sm)) },
            ) {
                Text(
                    stringResource(R.string.lists_available_agents), style = TextStyles.caption, color = colors.textSecondary,
                    modifier = Modifier.padding(start = Spacing.s16, end = Spacing.s16, top = Spacing.s12),
                )
                agents.forEach { agent ->
                    val member = state.isMember(agent.id)
                    FormRow(Modifier.padding(vertical = Spacing.s4)) {
                        Box(Modifier.size(AvatarSize.xl).clip(CircleShape).background(AstridTheme.colors.tokens.agentBubble), contentAlignment = Alignment.Center) {
                            if (agent.image != null) Avatar(agent.image, initialsOf(agent.name), AvatarSize.xl)
                            else Icon(Icons.Outlined.Memory, null, tint = AstridTheme.colors.tokens.agentInk, modifier = Modifier.size(IconSize.lg))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.s4)) {
                            Text(agent.name, style = TextStyles.body, color = colors.textPrimary)
                            Text(stringResource(R.string.lists_default_agent_description), style = TextStyles.caption2, color = colors.textMuted, maxLines = 2)
                        }
                        when {
                            member -> Pill(stringResource(R.string.actions_remove), colors.errorInk) { vm.removeAgent(agent.id) }
                            // An invitation needs the agent's address; listAgentOptions does not answer it yet.
                            agent.email != null -> Pill(stringResource(R.string.actions_add), colors.accentInk) { vm.addAgent(agent.email) }
                        }
                    }
                }
            }
        }

        // List Privacy — admins: one button, Make Public or Make Private (which sets SHARED).
        if (settings.canManageList) {
            val isPublic = settings.privacy.equals("PUBLIC", ignoreCase = true)
            FormSection(stringResource(R.string.lists_list_privacy)) {
                if (isPublic) FormButtonRow(Icons.Outlined.Lock, stringResource(R.string.lists_make_private), IosSystemColors.orange) { vm.togglePublic() }
                else FormButtonRow(Icons.Outlined.Public, stringResource(R.string.lists_make_public), AstridTheme.colors.successInk) { vm.togglePublic() }
                Text(
                    stringResource(if (isPublic) R.string.lists_public_description else R.string.lists_private_description),
                    style = TextStyles.caption2, color = colors.textSecondary,
                    modifier = Modifier.padding(start = Spacing.s16, end = Spacing.s16, bottom = Spacing.s12),
                )
            }
        }

        when {
            state.canLeaveProject -> FormSection {
                FormButtonRow(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.project_people_leave_action), colors.errorInk) { vm.askLeaveProject() }
            }
            settings.canLeave -> FormSection {
                FormButtonRow(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.lists_leave_list), AstridTheme.colors.errorInk) { confirmLeave = true }
            }
            settings.canTransferOwnership -> TransferSection(state, settings.name, vm)
        }
    }

    if (adding) {
        AddMemberSheet(
            state.suggestions, state.searching, onQuery = vm::search,
            onAdd = { email, role -> vm.invite(email, role); vm.clearSuggestions(); adding = false },
            onDismiss = { vm.clearSuggestions(); adding = false },
            project = if (state.canAddToProject) settings.roster?.projectName.orEmpty() else null,
            onAddToProject = { email, role -> vm.invite(email, role, wholeProject = true); vm.clearSuggestions(); adding = false },
        )
    }
    DeparturePrompt(state, vm)
    if (sharing) ShareListSheet(settings.name, settings.privacy, state.shareLink, state.shareFailed) { sharing = false }
    if (confirmLeave) {
        ConfirmAlert(
            stringResource(R.string.lists_leave_list), stringResource(R.string.lists_leave_confirm), stringResource(R.string.lists_leave_list),
            onConfirm = vm::leave, onDismiss = { confirmLeave = false },
        )
    }
}

/**
 * "Your agents" (ADEV-1383, web's list settings): the account's own agents, for anyone who can edit
 * the list. Add or take one off, and choose who can give it work here.
 */
@Composable
private fun YourAgentsSection(agents: List<OwnAgent>, vm: ListSettingsViewModel) {
    val colors = AstridTheme.colors
    val context = LocalContext.current
    var choosing by remember { mutableStateOf<String?>(null) }
    FormSection(stringResource(R.string.lists_your_agents)) {
        agents.forEachIndexed { index, own ->
            if (index > 0) FormDivider()
            FormRow {
                Avatar(own.agent.image ?: "/api/v1/agent-icon/${own.agent.kind}", initialsOf(own.agent.name), AvatarSize.md)
                Text(own.agent.name, style = TextStyles.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
                if (own.onList) Pill(stringResource(R.string.actions_remove), colors.errorInk) { vm.removeOwnAgent(own.agent) }
                else Pill(stringResource(R.string.actions_add), colors.accentInk) { vm.addOwnAgent(own.agent) }
            }
            own.workFrom?.let { setting ->
                val chosen = setting.choices.firstOrNull { it.isSelected }
                FormPickerRow(CoreLabels.resolve(context, setting.titleKey), chosen?.let { CoreLabels.resolve(context, it.titleKey) }.orEmpty()) { choosing = own.agent.id }
            }
        }
    }
    val open = agents.firstOrNull { it.agent.id == choosing }
    open?.workFrom?.let { setting ->
        PickerSheet(CoreLabels.resolve(context, setting.titleKey), { choosing = null }) {
            setting.choices.forEach { choice ->
                PickRow(CoreLabels.resolve(context, choice.titleKey), choice.isSelected) {
                    choosing = null
                    if (!choice.isSelected) vm.setWorkFrom(open.agent, choice.value)
                }
            }
        }
    }
}

/** iOS's owner-only leave: pick a successor, then "Transfer & Leave" after a confirmation. */
@Composable
private fun TransferSection(state: ListSettingsState, listName: String, vm: ListSettingsViewModel) {
    val colors = AstridTheme.colors
    val transfer = state.transfer ?: return
    when (transfer.availability) {
        "notPermitted" -> Unit
        "noEligibleOwners" -> FormSection {
            Text(stringResource(R.string.lists_transfer_ownership_none), style = TextStyles.caption2, color = colors.textSecondary, modifier = Modifier.padding(Spacing.s16))
        }
        "available" -> {
            var successor by remember(transfer) { mutableStateOf(transfer.owners.firstOrNull()?.id.orEmpty()) }
            var choosing by remember { mutableStateOf(false) }
            var confirming by remember { mutableStateOf(false) }
            FormSection(stringResource(R.string.lists_transfer_ownership), footer = stringResource(R.string.lists_transfer_ownership_prompt, listName)) {
                FormPickerRow(stringResource(R.string.lists_transfer_ownership_select), transfer.owners.firstOrNull { it.id == successor }?.display.orEmpty()) { choosing = true }
                FormDivider()
                FormButtonRow(
                    Icons.Outlined.HowToReg, stringResource(R.string.lists_transfer_and_leave), AstridTheme.colors.errorInk,
                    enabled = successor.isNotEmpty() && !state.transferring,
                ) { confirming = true }
            }
            if (choosing) PickerSheet(stringResource(R.string.lists_transfer_ownership_select), { choosing = false }) {
                transfer.owners.forEach { person -> PickRow(person.display, person.id == successor) { successor = person.id; choosing = false } }
            }
            if (confirming) {
                ConfirmAlert(
                    stringResource(R.string.lists_transfer_ownership), stringResource(R.string.lists_transfer_ownership_confirm, listName),
                    stringResource(R.string.lists_transfer_and_leave),
                    onConfirm = { vm.transferOwnership(successor) }, onDismiss = { confirming = false },
                )
            }
        }
        else -> FormSection {
            Text(stringResource(R.string.lists_owner_cannot_leave_yet), style = TextStyles.caption2, color = colors.textSecondary, modifier = Modifier.padding(Spacing.s16))
        }
    }
}

@Composable
private fun roleLabel(role: String): String =
    stringResource(if (role.equals("admin", ignoreCase = true)) R.string.lists_role_admin else R.string.lists_role_member)

/** Somebody invited who has not accepted yet: their address, "Pending", and the role they will have. */
@Composable
internal fun InvitationRow(invite: ListInvite, trailing: @Composable () -> Unit) {
    val colors = AstridTheme.colors
    FormRow {
        Box(Modifier.size(AvatarSize.md).clip(CircleShape).background(colors.neutral.copy(alpha = 0.3f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Email, null, tint = colors.neutral, modifier = Modifier.size(IconSize.md))
        }
        Column(Modifier.weight(1f)) {
            Text(invite.email, style = TextStyles.body, color = colors.textPrimary, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s4)) {
                Text(stringResource(R.string.lists_pending), style = TextStyles.caption2, color = IosSystemColors.orange)
                Text("·", style = TextStyles.caption2, color = colors.textSecondary)
                Text(roleLabel(invite.role), style = TextStyles.caption2, color = colors.textSecondary)
            }
        }
        trailing()
    }
}

/** Withdraw an invitation to this list. */
@Composable
internal fun CancelInvitation(invite: ListInvite, vm: ListSettingsViewModel) = IconButton(onClick = { vm.cancelInvitation(invite.email) }) {
    Icon(Icons.Filled.Cancel, stringResource(R.string.lists_cancel_invitation, invite.email), tint = AstridTheme.colors.neutral, modifier = Modifier.size(IconSize.control))
}

/**
 * A person on the roster: 32dp avatar, name, email (or "No email"), and a trailing control. The
 * face and the name open their profile, as iOS's member list does (AATD-69); the trailing control
 * keeps its own tap.
 */
@Composable
internal fun PersonRow(
    person: UserSummary, onOpen: () -> Unit, name: String = person.display, initials: String = initialsOf(person.name, person.email),
    /** The small lines under the name. */
    detail: List<String> = listOf(person.email ?: stringResource(R.string.profile_no_email)),
    trailing: @Composable () -> Unit,
) {
    val colors = AstridTheme.colors
    FormRow {
        Row(
            Modifier.weight(1f).clickable(role = Role.Button, onClick = onOpen),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s12), verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(person.image, initials, AvatarSize.md)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.s2)) {
                Text(name, style = TextStyles.body, color = colors.textPrimary, maxLines = 1)
                detail.forEach { Text(it, style = TextStyles.caption2, color = colors.textSecondary, maxLines = 1) }
            }
        }
        trailing()
    }
}

/** A member row; admins get the role label and a vertical-ellipsis menu (role, destructive Remove). */
@Composable
private fun MemberRow(member: Member, canManage: Boolean, vm: ListSettingsViewModel, onOpenProfile: (String) -> Unit) {
    val colors = AstridTheme.colors
    val userId = member.who ?: return
    val person = member.user ?: UserSummary(userId, member.name, member.email)
    val isAdmin = member.role.equals("admin", ignoreCase = true)
    PersonRow(person, onOpen = { onOpenProfile(userId) }) {
        if (!canManage) {
            Text(roleLabel(member.role), style = TextStyles.caption, color = colors.textMuted)
        } else {
            var open by remember { mutableStateOf(false) }
            val menuLabel = stringResource(R.string.lists_member_options)
            Box {
                Row(
                    Modifier.clip(RoundedCornerShape(Radius.small)).clickable(role = Role.Button, onClickLabel = menuLabel) { open = true }
                        .semantics(mergeDescendants = true) { contentDescription = menuLabel }
                        .padding(horizontal = Spacing.s8, vertical = Gap.s6),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap.s6),
                ) {
                    Text(roleLabel(member.role), style = TextStyles.caption, color = colors.textMuted)
                    Icon(Icons.Filled.MoreVert, null, tint = colors.textSecondary, modifier = Modifier.size(IconSize.lg))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (isAdmin) R.string.lists_make_member else R.string.lists_make_admin)) },
                        leadingIcon = { Icon(if (isAdmin) Icons.Outlined.Person else Icons.Outlined.StarBorder, null) },
                        onClick = { open = false; vm.setRole(userId, if (isAdmin) "member" else "admin") },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.lists_remove_member), color = AstridTheme.colors.errorInk) },
                        leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = AstridTheme.colors.errorInk) },
                        onClick = { open = false; vm.remove(userId) },
                    )
                }
            }
        }
    }
}

/** iOS's Add / Remove pill: caption text on a 10% tint, radius 6. */
@Composable
private fun Pill(label: String, tint: Color, onClick: () -> Unit) {
    Text(
        label, style = TextStyles.caption, color = tint,
        modifier = Modifier.clip(RoundedCornerShape(Radius.small)).background(tint.copy(alpha = 0.1f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = Spacing.s12, vertical = Gap.s6),
    )
}
