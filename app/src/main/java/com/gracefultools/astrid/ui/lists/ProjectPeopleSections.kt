package com.gracefultools.astrid.ui.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.DepartureList
import com.gracefultools.astrid.model.ListInvite
import com.gracefultools.astrid.model.RosterPerson
import com.gracefultools.astrid.model.UserSummary
import com.gracefultools.astrid.ui.common.AstridTextButton
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.Gap
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles
import com.gracefultools.astrid.ui.theme.TouchSize

/**
 * The Members tab of a list in a project (ADEV-1586, web's ProjectRoster): the people here through
 * the project with its pending invitations, then those only on this list with the list's own.
 */
@Composable
internal fun ProjectPeopleSections(state: ListSettingsState, vm: ListSettingsViewModel, onOpenProfile: (String) -> Unit) {
    val roster = state.settings?.roster ?: return
    val project = roster.projectName
    FormSection(if (project.isNullOrBlank()) stringResource(R.string.core_smart_layout_project) else stringResource(R.string.project_people_group_from_project, project)) {
        roster.fromProject.forEachIndexed { index, person ->
            if (index > 0) FormDivider()
            RosterRow(person, project.orEmpty(), vm, onOpenProfile)
        }
        state.projectInvitations.forEach { invite ->
            FormDivider()
            InvitationRow(invite) {
                OptionsMenu(roleWord(invite.role)) { close ->
                    // The two roles a project gives (R1); the core has no person here to choose for.
                    for (role in listOf("member", "admin")) ChoiceItem(roleWord(role), role == invite.role) {
                        close()
                        if (role != invite.role) vm.setProjectInvitationRole(invite.id, role)
                    }
                    RemoveItem(stringResource(R.string.actions_remove)) { close(); vm.cancelProjectInvitation(invite.id) }
                }
            }
        }
    }
    val invited = if (state.settings.canManageMembers) state.pendingInvitations else emptyList()
    if (roster.onlyOnList.isNotEmpty() || invited.isNotEmpty()) {
        FormSection(stringResource(R.string.project_people_group_only_on_list)) {
            roster.onlyOnList.forEachIndexed { index, person ->
                if (index > 0) FormDivider()
                RosterRow(person, project.orEmpty(), vm, onOpenProfile)
            }
            invited.forEachIndexed { index, invite ->
                if (index > 0 || roster.onlyOnList.isNotEmpty()) FormDivider()
                InvitationRow(invite) { CancelInvitation(invite, vm) }
            }
        }
    }
}

@Composable
private fun RosterRow(person: RosterPerson, project: String, vm: ListSettingsViewModel, onOpenProfile: (String) -> Unit) {
    val shown = UserSummary(person.userId, person.display, person.user?.email, person.user?.image)
    PersonRow(
        shown, onOpen = { onOpenProfile(person.userId) }, name = person.display, initials = person.initials,
        // Said only when there is one: "No email" would be false of somebody whose address is kept back.
        detail = listOfNotNull(person.user?.email, if (person.adminOnList) stringResource(R.string.project_people_admin_on_list) else null),
    ) {
        val role = roleWord(person.shownRole)
        if (!person.hasOptions) Text(role, style = TextStyles.caption, color = AstridTheme.colors.textMuted)
        else OptionsMenu(role) { close ->
            person.projectRoleChoices.forEach { choice ->
                ChoiceItem(roleWord(choice), choice == person.projectRole) {
                    close()
                    if (choice != person.projectRole) vm.setProjectRole(person.userId, choice)
                }
            }
            if (person.projectRole == null) person.listRoleChoices.forEach { choice ->
                ChoiceItem(roleWord(choice.role), choice.role == person.listRole) {
                    close()
                    if (choice.role != person.listRole) vm.chooseListRole(person.userId, choice)
                }
            }
            // A project member is on every list; on this one they can be an admin as well.
            else person.listRoleChoices.firstOrNull { (it.seat == null) == person.adminOnList }?.let { other ->
                ChoiceItem(stringResource(R.string.project_people_admin_on_list), person.adminOnList) {
                    close()
                    vm.chooseListRole(person.userId, other)
                }
            }
            if (person.canRemove) RemoveItem(stringResource(R.string.lists_remove_member)) { close(); vm.remove(person.userId) }
            if (person.canRemoveFromProject) RemoveItem(stringResource(R.string.project_people_remove_action, project)) { close(); vm.askRemoveFromProject(person) }
        }
    }
}

/** The role a row shows, which opens what may be done about it. */
@Composable
private fun OptionsMenu(role: String, items: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val colors = AstridTheme.colors
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.lists_member_options)
    Box {
        Row(
            Modifier.clip(RoundedCornerShape(Radius.small)).clickable(role = Role.Button, onClickLabel = label) { open = true }
                .semantics(mergeDescendants = true) { contentDescription = label }
                .padding(horizontal = Spacing.s8, vertical = Gap.s6),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Gap.s6),
        ) {
            Text(role, style = TextStyles.caption, color = colors.textMuted)
            Icon(Icons.Filled.MoreVert, null, tint = colors.textSecondary, modifier = Modifier.size(IconSize.lg))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { items { open = false } }
    }
}

@Composable
private fun ChoiceItem(label: String, chosen: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(label) },
    trailingIcon = if (chosen) ({ Icon(Icons.Filled.Check, null) }) else null,
    onClick = onClick,
)

@Composable
private fun RemoveItem(label: String, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(label, color = AstridTheme.colors.errorInk) }, onClick = onClick)

@Composable
private fun roleWord(role: String?): String = when (role) {
    "owner" -> stringResource(R.string.lists_owner)
    "admin" -> stringResource(R.string.lists_role_admin)
    else -> stringResource(R.string.lists_role_member)
}

/** What somebody loses and keeps, before they are taken out of the project or leave it. */
@Composable
internal fun DeparturePrompt(state: ListSettingsState, vm: ListSettingsViewModel) {
    val project = state.settings?.roster?.projectName.orEmpty()
    when (val prompt = state.prompt) {
        is PeoplePrompt.Remove -> {
            var alsoFromLists by remember(prompt) { mutableStateOf(false) }
            val action = stringResource(R.string.project_people_remove_action, project)
            AccessDialog(
                prompt.person.display.ifEmpty { action }, action,
                onConfirm = { vm.removeFromProject(prompt.person.userId, alsoFromLists) }, onDismiss = vm::dismissPrompt,
            ) {
                Lists(R.string.project_people_remove_loses_lists, prompt.departure.loses)
                Lists(R.string.project_people_remove_still_on, prompt.departure.alsoRemovable)
                if (prompt.departure.alsoRemovable.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().heightIn(min = TouchSize.hitTarget).toggleable(alsoFromLists, role = Role.Checkbox) { alsoFromLists = it },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s8),
                ) {
                    Checkbox(alsoFromLists, onCheckedChange = null)
                    Text(stringResource(R.string.project_people_remove_also_from_lists))
                }
                Lists(R.string.project_people_remove_not_removed, prompt.departure.notRemovable)
            }
        }
        is PeoplePrompt.Leave -> {
            val action = stringResource(R.string.project_people_leave_action)
            AccessDialog(project.ifEmpty { action }, action, onConfirm = vm::leaveProject, onDismiss = vm::dismissPrompt) {
                Lists(R.string.project_people_leave_still_on, prompt.departure.stillOnLists)
            }
        }
        // The Admin tab asks its own.
        is PeoplePrompt.DisableBoard, null -> Unit
    }
}

@Composable
private fun Lists(words: Int, lists: List<DepartureList>) {
    if (lists.isNotEmpty()) Text(stringResource(words, lists.joinToString { it.name }))
}

@Composable
private fun AccessDialog(title: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Column(verticalArrangement = Arrangement.spacedBy(Spacing.s8), content = body) },
    confirmButton = { AstridTextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm, color = AstridTheme.colors.errorInk) } },
    dismissButton = { AstridTextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
)
