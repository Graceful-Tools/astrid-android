package com.gracefultools.astrid.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.AssigneeOption
import com.gracefultools.astrid.ui.theme.TextStyles

/*
 * What both assignee pickers (quick add and task details) say about a person, in one place. The core
 * decides who is offered, in what order, and whether they can be picked (`assigneeOptions`,
 * `quickAddDefaults`; ADEV-1190). An agent on the list with no connection is drawn, because it is a
 * member, but cannot be picked: it says so and offers the way to connect it, as iOS and web do.
 */

/** The line under a person's name, or null for someone who needs none. */
@Composable
internal fun assigneeCaption(option: AssigneeOption): String? = when {
    !option.isAssignable -> stringResource(R.string.agents_connections_not_connected)
    option.isCurrentUser -> stringResource(R.string.assignee_you)
    option.isAgent -> stringResource(R.string.profile_ai_agent)
    else -> null
}

/** "Connect to use", which opens Agents & Connections. It never picks the row it is on. */
@Composable
internal fun ConnectToUse(onConnect: () -> Unit) =
    AstridTextButton(onClick = onConnect) { Text(stringResource(R.string.assignee_agent_connect_to_use), style = TextStyles.caption) }
