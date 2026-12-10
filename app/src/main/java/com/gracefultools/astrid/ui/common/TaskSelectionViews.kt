package com.gracefultools.astrid.ui.common

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.gracefultools.astrid.R
import com.gracefultools.astrid.ui.theme.AstridTheme

/** The one line an action's skips get, in the notice surface the screen already has (ADEV-696). */
@Composable
fun selectionNoticeText(notice: SelectionNotice): String {
    val reasons = notice.reasons.map { reason ->
        when (reason.reason) {
            "cannotEdit" -> stringResource(R.string.selection_skip_cannot_edit)
            "needsWaitCondition" -> stringResource(R.string.selection_skip_needs_wait)
            "notFound" -> stringResource(R.string.selection_skip_not_found)
            else -> stringResource(R.string.selection_skip_failed)
        }
    }
    return pluralStringResource(R.plurals.selection_skipped, notice.skipped, notice.skipped, reasons.joinToString(", "))
}

/**
 * What a task's menu offers for the tasks it acts on — one task, or the whole selection: priority,
 * complete, and delete (which asks once, with the count). Drawn inside the menu the surface already has.
 */
@Composable
fun ColumnScope.SelectionMenuItems(onPriority: (Int) -> Unit, onComplete: () -> Unit, onDelete: () -> Unit) {
    listOf(
        0 to R.string.priority_none, 1 to R.string.priority_low,
        2 to R.string.priority_medium, 3 to R.string.priority_high,
    ).forEach { (priority, label) ->
        DropdownMenuItem(
            text = { Text("${stringResource(R.string.tasks_priority)}: ${stringResource(label)}") },
            onClick = { onPriority(priority) },
        )
    }
    DropdownMenuItem(text = { Text(stringResource(R.string.tasks_complete)) }, onClick = onComplete)
    HorizontalDivider()
    DropdownMenuItem(text = { Text(stringResource(R.string.actions_delete), color = AstridTheme.colors.errorInk) }, onClick = onDelete)
}

/** The skip line, in the screen's existing notice banner; it goes after the usual time. */
@Composable
fun SelectionNoticeBanner(selection: TaskSelection?, modifier: Modifier = Modifier) {
    val notice = selection?.notice?.collectAsState()?.value ?: return
    val message = selectionNoticeText(notice)
    AppErrorBanner(message, { selection.dismissNotice() }, modifier)
    LaunchedEffect(message) { kotlinx.coroutines.delay(com.gracefultools.astrid.ui.theme.ScreenTiming.errorBannerMillis); selection.dismissNotice() }
}

/** Delete asks once, with the count (ADEV-696). */
@Composable
fun SelectionDeleteDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.selection_delete_confirm, count, count)) },
        confirmButton = { AstridTextButton(onClick = onConfirm) { Text(stringResource(R.string.actions_delete), color = AstridTheme.colors.errorInk) } },
        dismissButton = { AstridTextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/**
 * Shift+↑/↓ extends and Escape returns to one, over `displayed` (ADEV-696). The area takes focus when
 * the selection grows, so a keyboard reaches it after a Shift or Ctrl click.
 */
@Composable
fun Modifier.selectionKeys(selection: TaskSelection?, multi: Boolean, displayed: () -> List<String>): Modifier {
    if (selection == null) return this
    val requester = remember { FocusRequester() }
    LaunchedEffect(multi) { if (multi) runCatching { requester.requestFocus() } }
    return this.focusRequester(requester).focusable().onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when {
            event.key == Key.Escape && selection.isMulti -> { selection.clear(); true }
            event.isShiftPressed && event.key == Key.DirectionDown -> { selection.step(down = true, displayed = displayed()); true }
            event.isShiftPressed && event.key == Key.DirectionUp -> { selection.step(down = false, displayed = displayed()); true }
            else -> false
        }
    }
}
