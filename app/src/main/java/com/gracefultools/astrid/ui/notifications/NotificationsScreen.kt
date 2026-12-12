package com.gracefultools.astrid.ui.notifications

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.NotificationItem
import com.gracefultools.astrid.ui.common.AstridTextButton
import com.gracefultools.astrid.ui.common.EmptyState
import com.gracefultools.astrid.ui.common.FloatingTextHeader
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.DotSize
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles

/**
 * The inbox (ADEV-794; astrid-windows' notifications panel): newest first, an unread row marked
 * with a dot and its title in semibold, the kind of event above the task's title. Tapping a row
 * marks it read and opens its task. Opening the screen asks the server, so a task that just
 * started waiting on the reader is there.
 */
@Composable
fun NotificationsScreen(vm: NotificationsViewModel, onBack: () -> Unit, onOpenTask: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = AstridTheme.colors
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { vm.refresh() }
    Column(Modifier.fillMaxSize().background(colors.bgPrimary)) {
        FloatingTextHeader(stringResource(R.string.notifications_title), onBack = onBack) {
            if (state.unreadCount > 0) AstridTextButton(onClick = vm::markAllRead, modifier = Modifier.testTag("notifications:markAllRead")) {
                Text(stringResource(R.string.notifications_mark_all_read), style = TextStyles.body, color = colors.accentInk)
            }
        }
        Box(Modifier.weight(1f)) {
            if (state.isEmpty && !state.loading) EmptyState(stringResource(R.string.notifications_empty))
            LazyColumn(
                contentPadding = PaddingValues(Spacing.s8),
                verticalArrangement = Arrangement.spacedBy(Spacing.s4),
                modifier = Modifier.fillMaxSize().testTag("notifications:list"),
            ) {
                items(state.items, key = { it.id }) { item -> NotificationRow(item, onClick = { vm.open(item, onOpenTask) }) }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun NotificationRow(item: NotificationItem, onClick: () -> Unit) {
    val colors = AstridTheme.colors
    val what = kindLabel(item.kind)
    val title = item.task?.title.orEmpty()
    val unread = stringResource(R.string.notifications_unread)
    val spoken = listOfNotNull(if (item.isRead) null else unread, what, item.task?.identifier, title).joinToString(", ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.medium))
            .background(if (item.isRead) colors.bgPrimary else colors.bgSecondary)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.s12, vertical = Spacing.s8)
            .testTag("notification:${item.id}")
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        Box(Modifier.size(DotSize.status).clip(CircleShape).background(if (item.isRead) colors.bgPrimary else colors.accent))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(what, item.task?.identifier).joinToString(" · "),
                style = TextStyles.caption, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                title, style = TextStyles.body, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.SemiBold,
            )
        }
    }
}

/** The kind as words. A kind this build does not know draws no label rather than a raw key. */
@Composable
private fun kindLabel(kind: String): String? = when (kind) {
    "assigned" -> stringResource(R.string.notification_assigned)
    "mentioned" -> stringResource(R.string.notification_mentioned)
    "replied" -> stringResource(R.string.notification_replied)
    "commented" -> stringResource(R.string.notification_commented)
    "status_changed" -> stringResource(R.string.notification_status_changed)
    "completed" -> stringResource(R.string.notification_completed)
    else -> null
}
