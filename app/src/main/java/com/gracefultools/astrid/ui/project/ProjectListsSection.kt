package com.gracefultools.astrid.ui.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gracefultools.astrid.R
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.ControlHeight
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles

const val PROJECT_LISTS_TAG = "project-lists"

/**
 * iOS's "Board rows" section (`BoardRowsEditor`) in a project's Sort & Filters, with the default-list
 * mark (ADEV-873, spec rule 7): a tap on a list's name makes it the one new tasks go to; the arrows
 * order the lists, the bin takes one off, and Add list puts another on.
 */
@Composable
fun ProjectListsSection(editor: ProjectListsEditor) {
    val state by editor.state.collectAsStateWithLifecycle()
    val colors = AstridTheme.colors
    Text(
        stringResource(R.string.list_settings_section_board_rows), style = TextStyles.footnote, color = colors.textSecondary,
        modifier = Modifier.padding(start = Spacing.s16, top = Spacing.s8).semantics { heading() },
    )
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.large)).background(colors.sheet).testTag(PROJECT_LISTS_TAG)) {
        state.rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = Spacing.s16), color = colors.divider)
            val isDefault = row.id == state.defaultListId
            val makeDefault = stringResource(R.string.projects_make_default_list, row.name)
            Row(Modifier.fillMaxWidth().heightIn(min = ControlHeight.settingRow).padding(start = Spacing.s16), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.weight(1f)
                        .clickable(enabled = !isDefault, role = Role.RadioButton, onClickLabel = makeDefault) { editor.makeDefault(row.id) }
                        .semantics { selected = isDefault }
                        .padding(vertical = Spacing.s8),
                ) {
                    Text(row.name, style = TextStyles.body, color = colors.textPrimary)
                    if (isDefault) Text(stringResource(R.string.projects_default_list), style = TextStyles.caption, color = colors.accentInk)
                }
                if (isDefault) Icon(Icons.Filled.Check, null, tint = colors.accentInk, modifier = Modifier.size(IconSize.md))
                if (index > 0) IconButton(onClick = { editor.move(row.id, up = true) }) {
                    Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.tasks_move_up), tint = colors.textSecondary)
                }
                if (index < state.rows.lastIndex) IconButton(onClick = { editor.move(row.id, up = false) }) {
                    Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.tasks_move_down), tint = colors.textSecondary)
                }
                if (state.rows.size > 1) IconButton(onClick = { editor.remove(row.id) }) {
                    Icon(Icons.Filled.Delete, stringResource(R.string.project_mode_board_remove_row, row.name), tint = colors.errorInk)
                }
            }
        }
        if (state.rows.isNotEmpty()) HorizontalDivider(Modifier.padding(start = Spacing.s16), color = colors.divider)
        AddListRow(state, editor)
    }
    if (state.saveFailed) {
        Text(
            stringResource(R.string.project_mode_board_save_failed), style = TextStyles.caption, color = colors.errorInk,
            modifier = Modifier.padding(horizontal = Spacing.s16),
        )
    }
    Text(
        stringResource(R.string.list_settings_board_rows_footer), style = TextStyles.caption, color = colors.textSecondary,
        modifier = Modifier.padding(horizontal = Spacing.s16),
    )
}

@Composable
private fun AddListRow(state: ProjectListsState, editor: ProjectListsEditor) {
    val colors = AstridTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = state.canAdd) { open = true }
                .heightIn(min = ControlHeight.settingRow).padding(horizontal = Spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, null, tint = if (state.canAdd) colors.accentInk else colors.textMuted, modifier = Modifier.size(IconSize.md))
            Text(
                stringResource(R.string.project_mode_board_add_list), style = TextStyles.body,
                color = if (state.canAdd) colors.accentInk else colors.textMuted, modifier = Modifier.padding(start = Spacing.s8),
            )
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            if (state.candidates.isEmpty()) {
                DropdownMenuItem(text = { Text(stringResource(R.string.project_mode_board_no_candidates)) }, onClick = { open = false }, enabled = false)
            }
            state.candidates.forEach { candidate ->
                DropdownMenuItem(text = { Text(candidate.name) }, onClick = { open = false; editor.add(candidate.id) })
            }
        }
    }
}
