package com.gracefultools.astrid.ui.tasks

import com.gracefultools.astrid.ui.theme.ScreenTiming
import com.gracefultools.astrid.ui.theme.DragDistance
import com.gracefultools.astrid.ui.theme.AvatarSize
import com.gracefultools.astrid.ui.theme.BorderWidth
import com.gracefultools.astrid.ui.theme.ControlHeight
import com.gracefultools.astrid.ui.theme.IosTypeSize
import com.gracefultools.astrid.ui.theme.TouchSize
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.automirrored.filled.KeyboardTab
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.AssigneeOption
import com.gracefultools.astrid.model.TaskRow
import com.gracefultools.astrid.ui.common.Avatar
import com.gracefultools.astrid.ui.common.CheckboxArt
import com.gracefultools.astrid.ui.common.ConnectToUse
import com.gracefultools.astrid.ui.common.EmptyState
import com.gracefultools.astrid.ui.common.HamburgerIcon
import com.gracefultools.astrid.ui.common.RowFaceShape
import com.gracefultools.astrid.ui.common.AppErrorBanner
import com.gracefultools.astrid.ui.common.SelectionActions
import com.gracefultools.astrid.ui.common.SelectionDeleteDialog
import com.gracefultools.astrid.ui.common.SelectionMenuItems
import com.gracefultools.astrid.ui.common.SelectionNoticeBanner
import com.gracefultools.astrid.ui.common.TaskSelection
import com.gracefultools.astrid.ui.common.TaskSelectionState
import com.gracefultools.astrid.ui.common.assigneeCaption
import com.gracefultools.astrid.ui.common.selectionKeys
import com.gracefultools.astrid.ui.theme.AstridShadows
import com.gracefultools.astrid.ui.theme.AstridTheme
import com.gracefultools.astrid.ui.theme.Error
import com.gracefultools.astrid.ui.theme.Radius
import com.gracefultools.astrid.ui.theme.Spacing
import com.gracefultools.astrid.ui.theme.TextStyles
import com.gracefultools.astrid.ui.theme.shadow
import kotlinx.coroutines.launch
import com.gracefultools.astrid.ui.theme.IconSize
import com.gracefultools.astrid.ui.theme.SpinnerStroke
import com.gracefultools.astrid.ui.theme.CircleSize
import com.gracefultools.astrid.ui.theme.FrameSize
import com.gracefultools.astrid.ui.theme.Gap

/** iOS's HeaderToggleSegment: what the main pane shows for a list. */
enum class ViewMode { LIST, MESSAGES, BOARD }

/** iOS's nextRotatorSegment: list → messages → board → list, skipping what the list cannot show. */
fun nextViewMode(current: ViewMode, hasBoard: Boolean, includesMessages: Boolean): ViewMode {
    val order = listOfNotNull(ViewMode.LIST, ViewMode.MESSAGES.takeIf { includesMessages }, ViewMode.BOARD.takeIf { hasBoard })
    val at = order.indexOf(current).takeIf { it >= 0 } ?: 0
    return order[(at + 1) % order.size]
}

/**
 * A list, as iOS's TaskListView on iPhone (AATD-35/37/38): the floating header (menu, title, view
 * rotator, filters or settings), the rows or the board or the messages, and the floating quick-add
 * bar. Pull to refresh; swipe left to delete, as iOS's only row swipe.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskListScreen(
    title: String,
    state: TaskListState,
    /** Null when the sidebar is always on screen (a wide window). */
    onMenu: (() -> Unit)?,
    onOpenTask: (String) -> Unit,
    onComplete: (TaskRow) -> Unit,
    onDelete: (TaskRow) -> Unit,
    /** Adds a task; answers its id (empty while it is only queued), null when nothing was made. */
    onAdd: suspend (String) -> String?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onDismissError: () -> Unit,
    /** What the empty list says (iOS's getEmptyStateMessage). */
    emptyMessage: String,
    viewMode: ViewMode = ViewMode.LIST,
    hasBoard: Boolean = false,
    includesMessages: Boolean = false,
    onViewMode: (ViewMode) -> Unit = {},
    board: @Composable () -> Unit = {},
    messages: @Composable () -> Unit = {},
    /** My Tasks: iOS's filter button. */
    onFilter: (() -> Unit)? = null,
    /** A list the reader is a member of: iOS's gear. */
    onListSettings: (() -> Unit)? = null,
    /** Quick add is hidden where the reader cannot add (iOS ListPermissions.canAddTasks). */
    canAdd: Boolean = true,
    onPickPriority: (Int) -> Unit = {},
    onPickAssignee: (String?) -> Unit = {},
    /** "Connect to use" on an agent with no connection: Agents & Connections (ADEV-1205). */
    onConnectAgents: () -> Unit = {},
    selectedTaskId: String? = null,
    /** My Tasks' active filters after the title (iOS: "My Tasks - Today !! !"). */
    titleSuffix: androidx.compose.ui.text.AnnotatedString? = null,
    /** A row dropped (AATD-42): task, zone (`row`/`line`/`outdent`/`indent`), target row, insertion index. */
    onDrop: (String, String, String?, Int?) -> Unit = { _, _, _, _ -> },
    /** A featured public list (AATD-46): iOS's Copy List in the header; the rotator is hidden. */
    onCopyList: (() -> Unit)? = null,
    /** On a wide window, a board's full-screen state; null where it is not offered (AATD-61). */
    boardFullScreen: Boolean? = null,
    onToggleBoardFullScreen: () -> Unit = {},
    /** Bulk edit (ADEV-696): the list's selection, and how an action reaches every task in it. */
    selection: TaskSelection? = null,
    onApplySelection: (List<String>, Map<String, Any?>) -> Unit = { _, _ -> },
    /** A project view's list section reordered by drag (ADEV-873): the list, the task, its new index. */
    onSectionReorder: (String, String, Int) -> Unit = { _, _, _ -> },
) {
    val colors = AstridTheme.colors
    val featured = onCopyList != null
    val picked by (selection?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(TaskSelectionState()) }).collectAsState()
    val touching by (selection?.touch ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val rowIds = state.rows.map { it.id }
    LaunchedEffect(rowIds) { selection?.refresh(rowIds) }
    var confirmDelete by remember { mutableStateOf<List<String>?>(null) }
    val keyboard = androidx.compose.ui.platform.LocalWindowInfo.current
    val rowSelection = RowSelection(
        selection, TaskSelection.isMulti(picked, touching), picked.ids.toSet(), rowIds, onApplySelection,
        askDelete = { confirmDelete = it },
        shift = { keyboard.keyboardModifiers.isShiftPressed }, ctrl = { keyboard.keyboardModifiers.isCtrlPressed },
    )
    // Back ends touch selecting before it leaves the list.
    androidx.activity.compose.BackHandler(enabled = rowSelection.multi) { selection?.clear() }
    Box(Modifier.fillMaxSize().background(colors.bgPrimary)) {
        Column(Modifier.fillMaxSize()) {
            ListHeader(
                title, titleSuffix, onMenu, viewMode, hasBoard, includesMessages, onViewMode, onFilter, onListSettings,
                showsRotator = !featured, onCopyList = onCopyList, copyingList = state.copyingList,
                boardFullScreen = boardFullScreen, onToggleBoardFullScreen = onToggleBoardFullScreen,
                filtersOn = state.filtersOn,
            )
            when (viewMode) {
                ViewMode.BOARD -> Box(Modifier.weight(1f)) { board() }
                ViewMode.MESSAGES -> Box(Modifier.weight(1f)) { messages() }
                ViewMode.LIST -> PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = onRefresh, modifier = Modifier.weight(1f)) {
                    val listState = rememberLazyListState()
                    LaunchedEffect(listState, state.rows.size) {
                        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                            .collect { last -> if (last >= state.rows.size - 20) onLoadMore() }
                    }
                    when {
                        state.rows.isEmpty() && state.loading -> EmptyState(stringResource(R.string.tasks_loading))
                        state.rows.isEmpty() -> EmptyState(emptyMessage)
                    }
                    val focus = LocalFocusManager.current
                    val sections = state.sections
                    if (sections != null) SectionedRows(sections, listState, onDelete, onComplete, onOpenTask, selectedTaskId, rowSelection, onSectionReorder)
                    else RowDragArea(state, listState, onDrop, onDelete, onComplete, onOpenTask, selectedTaskId, focus, rowSelection)
                }
            }
            if (viewMode == ViewMode.LIST && canAdd) {
                QuickAddBar(state.quickAdd, onAdd, onOpenTask, onPickPriority, onPickAssignee, onConnectAgents, state.newTaskListName)
            } else {
                Spacer(Modifier.navigationBarsPadding())
            }
        }
        (state.error ?: if (state.copyListFailed) stringResource(R.string.lists_copy_failed) else null)?.let { message ->
            AppErrorBanner(message, onDismissError, Modifier.align(Alignment.BottomCenter).padding(bottom = Gap.floatingClearance))
            LaunchedEffect(message) { kotlinx.coroutines.delay(ScreenTiming.errorBannerMillis); onDismissError() }
        }
        SelectionNoticeBanner(selection, Modifier.align(Alignment.BottomCenter).padding(bottom = Gap.floatingClearance))
    }
    confirmDelete?.let { targets ->
        SelectionDeleteDialog(targets.size, onConfirm = { confirmDelete = null; onApplySelection(targets, SelectionActions.DELETE) }, onDismiss = { confirmDelete = null })
    }
}

/** What a row area needs of the selection (ADEV-696). */
private class RowSelection(
    val selection: TaskSelection?,
    val multi: Boolean,
    val picked: Set<String>,
    val displayed: List<String>,
    val apply: (List<String>, Map<String, Any?>) -> Unit,
    val askDelete: (List<String>) -> Unit,
    val shift: () -> Boolean,
    val ctrl: () -> Boolean,
) {
    fun isSelected(id: String, selectedTaskId: String?) = id == selectedTaskId || (multi && id in picked)

    /** A tap: Shift extends, Ctrl toggles, and while touch selecting a tap toggles; otherwise it opens. */
    fun tap(id: String, open: (String) -> Unit) {
        if (selection?.tap(id, displayed, shift = shift(), ctrl = ctrl()) != true) open(id)
    }

    /** A long-press that held still (Decision A): the row joins the selection, and its menu opens. */
    fun holdStill(id: String): Boolean {
        val selection = selection ?: return false
        selection.holdStill(id, displayed)
        return true
    }
}

/** The row's menu, acting on the whole selection when the row is in it (ADEV-696). */
@Composable
private fun RowSelectionMenu(rows: RowSelection, rowId: String, open: Boolean, onClose: () -> Unit) {
    val selection = rows.selection ?: return
    androidx.compose.material3.DropdownMenu(open, onDismissRequest = onClose) {
        val targets = selection.targetsFor(rowId)
        SelectionMenuItems(
            onPriority = { priority -> onClose(); rows.apply(targets, SelectionActions.priority(priority)) },
            onComplete = { onClose(); rows.apply(targets, SelectionActions.COMPLETE) },
            onDelete = { onClose(); rows.askDelete(targets) },
        )
    }
}

/** Dragging the list down far enough puts the keyboard away, as iOS's quick add does. */
private fun dismissKeyboardOnDrag(dismiss: () -> Unit) = object : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y > 10f) dismiss()
        return Offset.Zero
    }
}

/**
 * iOS's standardHeader: the two-line menu icon (whose tap target takes in the title), the title in
 * headline, then the view rotator and the filter (My Tasks) or the gear (a list).
 */
@Composable
private fun ListHeader(
    title: String,
    titleSuffix: androidx.compose.ui.text.AnnotatedString?,
    onMenu: (() -> Unit)?,
    mode: ViewMode,
    hasBoard: Boolean,
    includesMessages: Boolean,
    onViewMode: (ViewMode) -> Unit,
    onFilter: (() -> Unit)?,
    onListSettings: (() -> Unit)?,
    showsRotator: Boolean = true,
    onCopyList: (() -> Unit)? = null,
    copyingList: Boolean = false,
    boardFullScreen: Boolean? = null,
    onToggleBoardFullScreen: () -> Unit = {},
    filtersOn: Boolean = false,
) {
    val colors = AstridTheme.colors
    val openSidebar = stringResource(R.string.navigation_open_sidebar)
    com.gracefultools.astrid.ui.common.FloatingHeader {
        Row(
            Modifier.weight(1f).heightIn(min = ControlHeight.sm).testTag("listTitle")
                .then(if (onMenu != null) Modifier.clip(RoundedCornerShape(Radius.small)).clickable(onClick = onMenu).semantics { contentDescription = openSidebar } else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onMenu != null) {
                HamburgerIcon(Modifier.padding(start = Gap.s6))
                Spacer(Modifier.width(Gap.s10))
            }
            Text(
                if (titleSuffix == null) androidx.compose.ui.text.AnnotatedString(title) else androidx.compose.ui.text.AnnotatedString(title) + titleSuffix,
                style = TextStyles.headline, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        // iOS's Copy List for a featured public list: doc.on.doc in accent, a spinner while copying.
        if (onCopyList != null) {
            val copyLabel = stringResource(R.string.lists_copy_list)
            Box(
                Modifier.padding(start = Spacing.s8).size(CircleSize.sm).clip(CircleShape)
                    .clickable(enabled = !copyingList, role = androidx.compose.ui.semantics.Role.Button, onClick = onCopyList)
                    .semantics { contentDescription = copyLabel }.testTag("copyList"),
                contentAlignment = Alignment.Center,
            ) {
                if (copyingList) androidx.compose.material3.CircularProgressIndicator(Modifier.size(IconSize.lg), strokeWidth = SpinnerStroke, color = colors.accent)
                else Icon(Icons.Outlined.ContentCopy, null, tint = colors.accentInk, modifier = Modifier.size(IconSize.control))
            }
        }
        val next = nextViewMode(mode, hasBoard, includesMessages)
        if (showsRotator && next != mode) {
            HeaderButton(
                when (next) {
                    ViewMode.LIST -> Icons.AutoMirrored.Filled.FormatListBulleted
                    ViewMode.MESSAGES -> Icons.Outlined.Forum
                    ViewMode.BOARD -> Icons.Outlined.ViewWeek
                },
                stringResource(
                    when (next) {
                        ViewMode.LIST -> R.string.board_show_list
                        ViewMode.MESSAGES -> R.string.chat_show_messages
                        ViewMode.BOARD -> R.string.board_show_board
                    },
                ),
            ) { onViewMode(next) }
        }
        // iOS's board full screen (a34d0163): drops the sidebar and the messages pane.
        if (boardFullScreen != null) {
            HeaderButton(
                if (boardFullScreen) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                stringResource(if (boardFullScreen) R.string.board_exit_full_screen else R.string.board_full_screen),
                onClick = onToggleBoardFullScreen,
            )
        }
        // ADEV-739: the funnel says when filters are on — tinted accent and heard as "Filtered" (Windows
        // ADEV-704; the word is the core's filter.button.active). A named list's gear never changes with
        // them (core surfaceHeader, ADEV-1194): who may configure a list has nothing to do with its filters.
        val filtered = if (filtersOn) stringResource(R.string.core_filter_button_active) else null
        if (onFilter != null) HeaderButton(Icons.Outlined.FilterList, stringResource(R.string.my_tasks_filters_title), filtered, "filtersButton", onFilter)
        else if (onListSettings != null) HeaderButton(Icons.Outlined.Settings, stringResource(R.string.lists_list_settings), tag = "listSettingsButton", onClick = onListSettings)
    }
}

@Composable
private fun HeaderButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    /** A state to show and say (ADEV-739): accent tint, read after the label. Null is the plain button. */
    stateWords: String? = null,
    tag: String? = null,
    onClick: () -> Unit,
) {
    val colors = AstridTheme.colors
    Icon(
        icon, label, tint = if (stateWords != null) colors.accentInk else colors.textPrimary,
        modifier = Modifier.padding(start = Spacing.s8).size(CircleSize.sm).clip(CircleShape).clickable(onClick = onClick).padding(Gap.s5)
            .then(if (stateWords != null) Modifier.semantics { stateDescription = stateWords } else Modifier)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value -> if (value == SwipeToDismissBoxValue.EndToStart) { onDelete(); true } else false },
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Only while a swipe is under way: the cards are translucent (white 0.8 on Ocean), so a
            // background drawn at rest would tint every row red.
            if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) Box(
                Modifier.fillMaxSize().background(Error, RoundedCornerShape(Radius.medium)).padding(horizontal = Spacing.s20),
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(Icons.Filled.Delete, stringResource(R.string.tasks_delete), tint = AstridTheme.colors.onFill) }
        },
    ) { content() }
}

/**
 * iOS's QuickAddTaskView: a floating bar (white 0.8 on Ocean, radius 12, shadow) holding the
 * leading control — the checkbox in the next task's priority, or the chosen assignee's face — a
 * white bordered field that grows, and the plus. Return adds and keeps the keyboard; the plus adds
 * and opens the task; Return on an empty field puts the keyboard away. The text clears at once and
 * comes back if the core refuses (AATD-37).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAddBar(
    defaults: QuickAddDefaults,
    onAdd: suspend (String) -> String?,
    onOpen: (String) -> Unit,
    onPickPriority: (Int) -> Unit,
    onPickAssignee: (String?) -> Unit,
    onConnectAgents: () -> Unit,
    /** A project view's target list (ADEV-787): "Add a task to {list}" instead of the plain words. */
    targetList: String? = null,
) {
    val colors = AstridTheme.colors
    var text by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val field = remember { FocusRequester() }
    fun submit(open: Boolean) {
        val title = text.replace("\n", "")
        if (title.isBlank()) { focus.clearFocus(); return }
        if (sending) return
        sending = true
        text = ""
        scope.launch {
            val made = onAdd(title)
            sending = false
            if (made == null) text = title
            else {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (open && made.isNotEmpty()) { focus.clearFocus(); onOpen(made) }
            }
        }
    }
    val shape = RoundedCornerShape(Radius.large)
    Row(
        Modifier.navigationBarsPadding().imePadding().padding(start = Spacing.s8, end = Spacing.s8, bottom = Spacing.s8)
            .fillMaxWidth().shadow(AstridShadows.bottomBar, shape)
            .clip(shape).background(colors.floatingBar).padding(horizontal = Spacing.s16, vertical = Spacing.s12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        val pickLabel = stringResource(R.string.quick_add_picker_a11y)
        Box(
            Modifier.size(TouchSize.leadingControl).clip(RoundedCornerShape(Radius.medium)).clickable { focus.clearFocus(); picker = true }
                .semantics { contentDescription = pickLabel },
        ) {
            val chosen = defaults.options.firstOrNull { it.userId != null && it.userId == defaults.assigneeId }
            if (defaults.leading.kind == "avatar" && chosen != null) {
                Avatar(chosen.image, chosen.initials, TouchSize.leadingControl, shape = RowFaceShape, border = colors.priority.getOrElse(defaults.priority) { colors.priority[0] })
            } else {
                CheckboxArt(defaults.priority, repeating = false, checked = false)
            }
        }
        BasicTextField(
            value = text,
            onValueChange = { value -> if (value.contains('\n')) { text = value.replace("\n", ""); submit(open = false) } else text = value },
            textStyle = TextStyles.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit(open = false) }),
            maxLines = 6,
            modifier = Modifier.weight(1f).focusRequester(field).testTag("quickAdd"),
            decorationBox = { inner ->
                Box(
                    Modifier.clip(RoundedCornerShape(Radius.medium)).background(colors.field)
                        .border(BorderWidth.thin, colors.fieldBorder, RoundedCornerShape(Radius.medium))
                        .heightIn(min = TouchSize.hitTarget).padding(horizontal = Spacing.s12, vertical = Gap.s10),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (text.isEmpty()) Text(targetList?.let { stringResource(R.string.tasks_add_task_to_list, it) } ?: stringResource(R.string.tasks_add_task_placeholder), style = TextStyles.body, color = colors.inputPlaceholder)
                    inner()
                }
            },
        )
        Icon(
            Icons.Filled.AddCircle, stringResource(R.string.tasks_add_task),
            tint = if (text.isBlank()) colors.textMuted else colors.accentInk,
            modifier = Modifier.size(CircleSize.sm).clip(CircleShape).clickable(enabled = text.isNotBlank()) { submit(open = true) },
        )
    }
    if (picker) {
        ModalBottomSheet(onDismissRequest = { picker = false }, containerColor = colors.sheet) {
            QuickAddPicker(
                defaults,
                onPriority = { onPickPriority(it); picker = false },
                onAssignee = { onPickAssignee(it); picker = false },
                onConnectAgents = { picker = false; onConnectAgents() },
            )
        }
    }
}

/**
 * iOS's QuickAddPickerSheet: Priority (○ ! !! !!!), then Assignee: nobody first, then the core's
 * people in the core's order, the same as the task details' picker (ADEV-1205, register AN7).
 */
@Composable
private fun QuickAddPicker(defaults: QuickAddDefaults, onPriority: (Int) -> Unit, onAssignee: (String?) -> Unit, onConnectAgents: () -> Unit) {
    val colors = AstridTheme.colors
    val haptics = LocalHapticFeedback.current
    // Scrolls, so the last people of a long list can be reached.
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.s16).padding(bottom = Spacing.s24), verticalArrangement = Arrangement.spacedBy(Spacing.s12)) {
        Text(stringResource(R.string.tasks_priority), style = TextStyles.headline, color = colors.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s12)) {
            listOf("○", "!", "!!", "!!!").forEachIndexed { p, glyph ->
                val tint = colors.priority[p]
                val selected = defaults.priority == p
                Box(
                    Modifier.weight(1f).heightIn(min = TouchSize.hitTarget).clip(RoundedCornerShape(Radius.small))
                        .background(if (selected) colors.priorityFill[p] else Color.Transparent)
                        .border(BorderWidth.mark, tint, RoundedCornerShape(Radius.small))
                        .clickable { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPriority(p) },
                    contentAlignment = Alignment.Center,
                ) { Text(glyph, fontSize = IosTypeSize.glyph, fontWeight = FontWeight.SemiBold, color = if (selected) colors.onFill else tint) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = Spacing.s12), color = colors.border)
        Text(stringResource(R.string.tasks_assignee), style = TextStyles.headline, color = colors.textPrimary)
        // Unassigned is always offered, even before the core has answered.
        AssigneeChoice(AssigneeOption(), defaults.assigneeId == null, onConnectAgents) { onAssignee(null) }
        for (person in defaults.options.filter { it.userId != null }) {
            AssigneeChoice(person, defaults.assigneeId == person.userId, onConnectAgents) { onAssignee(person.userId) }
        }
    }
}

@Composable
private fun AssigneeChoice(person: AssigneeOption, selected: Boolean, onConnectAgents: () -> Unit, onClick: () -> Unit) {
    val colors = AstridTheme.colors
    val name = if (person.userId == null) stringResource(R.string.assignee_unassigned) else person.name ?: person.userId
    val caption = assigneeCaption(person)
    val shape = RoundedCornerShape(Radius.medium)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(if (selected) colors.bgSecondary else Color.Transparent)
            .border(BorderWidth.thin, if (selected) colors.accent else Color.Transparent, shape)
            .clickable(enabled = person.isAssignable, onClick = onClick).padding(horizontal = Spacing.s12, vertical = Spacing.s8),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
    ) {
        if (person.userId == null) {
            Box(Modifier.size(AvatarSize.lg).clip(CircleShape).background(colors.bgSecondary), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.PersonOff, null, tint = colors.textMuted, modifier = Modifier.size(IconSize.lg))
            }
        } else Avatar(person.image, person.initials, AvatarSize.lg, grayscale = !person.isAssignable)
        Column(Modifier.weight(1f)) {
            Text(name, style = TextStyles.body, color = if (person.isAssignable) colors.textPrimary else colors.textMuted)
            if (caption != null) Text(caption, style = TextStyles.caption2, color = colors.textMuted)
        }
        if (!person.isAssignable) ConnectToUse(onConnectAgents)
        if (selected) Icon(Icons.Filled.Check, null, tint = colors.accentInk, modifier = Modifier.size(IconSize.lg))
    }
}


/** A row being carried: which, where the finger is (in the list), how far it has gone sideways. */
private data class RowDrag(
    val row: TaskRow, val pointer: androidx.compose.ui.geometry.Offset, val startX: Float, val grabY: Float,
    /** Where the press began: a release still within touch slop of it is a hold, not a drop (ADEV-696). */
    val start: androidx.compose.ui.geometry.Offset = pointer,
)

/** Where a carried row would land — iOS's three targets. */
private sealed interface DropTarget {
    data class OnRow(val id: String) : DropTarget
    data class Line(val index: Int) : DropTarget
    data object Outdent : DropTarget
}

/**
 * The rows, with iOS's drag (AATD-42): press and hold a row, then drop it ON a row to make it that
 * row's subtask (an accent ring), on the LINE between rows to promote a subtask or — sorted by hand
 * — to reorder (an accent line), or pull it left past 40dp into the gutter to move it out a level
 * (the band with its arrow). The list follows the finger itself; TalkBack gets the same moves as
 * actions.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RowDragArea(
    state: TaskListState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onDrop: (String, String, String?, Int?) -> Unit,
    onDelete: (TaskRow) -> Unit,
    onComplete: (TaskRow) -> Unit,
    onOpenTask: (String) -> Unit,
    selectedTaskId: String?,
    focus: androidx.compose.ui.focus.FocusManager,
    rows: RowSelection,
) {
    val colors = AstridTheme.colors
    val density = androidx.compose.ui.platform.LocalDensity.current
    var menuFor by remember { mutableStateOf<String?>(null) }
    val slop = androidx.compose.ui.platform.LocalViewConfiguration.current.touchSlop
    val bounds = remember { androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>() }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var drag by remember { mutableStateOf<RowDrag?>(null) }
    val outdentPx = with(density) { DragDistance.outdent.toPx() }
    val manual = state.sortBy == "manual"
    fun target(d: RowDrag): DropTarget? {
        if (d.pointer.x - d.startX <= -outdentPx) return DropTarget.Outdent
        val y = d.pointer.y
        val rows = state.rows.withIndex().mapNotNull { (i, r) -> bounds[r.id]?.let { Triple(i, r, it) } }
        val hit = rows.firstOrNull { (_, _, b) -> y >= b.top && y <= b.bottom } ?: return null
        val (index, row, b) = hit
        val band = minOf(with(density) { DragDistance.dropBand.toPx() }, b.height * 0.3f)
        return when {
            y < b.top + band -> DropTarget.Line(index)
            y > b.bottom - band -> DropTarget.Line(index + 1)
            row.id == d.row.id -> null
            else -> DropTarget.OnRow(row.id)
        }
    }
    val current = drag?.let(::target)
    fun finish() {
        val d = drag ?: return
        drag = null
        // Held still (Jon's Decision A, ADEV-696): selecting, not a drop.
        if ((d.pointer - d.start).getDistance() < slop && rows.holdStill(d.row.id)) { menuFor = d.row.id; return }
        when (val t = target(d)) {
            is DropTarget.OnRow -> onDrop(d.row.id, "row", t.id, null)
            is DropTarget.Line -> {
                // The index among the other rows: the carried one leaves its old place first.
                val from = state.rows.indexOfFirst { it.id == d.row.id }
                onDrop(d.row.id, "line", null, if (from in 0 until t.index) t.index - 1 else t.index)
            }
            DropTarget.Outdent -> onDrop(d.row.id, "outdent", null, null)
            null -> Unit
        }
    }
    Box(
        Modifier.fillMaxSize()
            .selectionKeys(rows.selection, rows.multi) { rows.displayed }
            .reportOrigin { origin = it }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val d = drag ?: continue
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.pressed) { drag = d.copy(pointer = change.position); change.consume() } else finish()
                    }
                }
            },
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = Spacing.s8, end = Spacing.s8, top = Spacing.s8, bottom = Spacing.s8),
            verticalArrangement = Arrangement.spacedBy(Spacing.s8),
            modifier = Modifier.fillMaxSize().testTag("taskList").nestedScroll(dismissKeyboardOnDrag { focus.clearFocus() }),
        ) {
            itemsIndexed(state.rows, key = { _, it -> it.id }) { index, row ->
                val indentLabel = stringResource(R.string.tasks_nest_under_previous)
                val outdentLabel = stringResource(R.string.tasks_move_out_a_level)
                val upLabel = stringResource(R.string.tasks_move_up)
                val downLabel = stringResource(R.string.tasks_move_down)
                Box(
                    Modifier
                        .onGloballyPositionedCompat(relativeTo = origin) { bounds[row.id] = it }
                        .alpha(if (drag?.row?.id == row.id) 0.3f else 1f)
                        .pointerInput(row.id, row.action) {
                            if (row.action == "copy") return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = { at ->
                                    val b = bounds[row.id] ?: return@detectDragGesturesAfterLongPress
                                    val p = androidx.compose.ui.geometry.Offset(b.left + at.x, b.top + at.y)
                                    drag = RowDrag(row, p, p.x, at.y)
                                },
                                onDrag = { change, _ -> change.consume() },
                            )
                        }
                        .semantics {
                            customActions = buildList {
                                add(androidx.compose.ui.semantics.CustomAccessibilityAction(indentLabel) { onDrop(row.id, "indent", null, null); true })
                                if (row.depth > 0) add(androidx.compose.ui.semantics.CustomAccessibilityAction(outdentLabel) { onDrop(row.id, "outdent", null, null); true })
                                if (manual && index > 0) add(androidx.compose.ui.semantics.CustomAccessibilityAction(upLabel) { onDrop(row.id, "line", null, index - 1); true })
                                if (manual && index < state.rows.lastIndex) add(androidx.compose.ui.semantics.CustomAccessibilityAction(downLabel) { onDrop(row.id, "line", null, index + 1); true })
                            }
                        },
                ) {
                    val face: @Composable () -> Unit = {
                        TaskRowView(
                            row, onLeading = { onComplete(row) }, onOpen = { rows.tap(row.id, onOpenTask) },
                            isSelected = rows.isSelected(row.id, selectedTaskId), compact = selectedTaskId != null,
                        )
                    }
                    // Someone else's task in a public list is read-only: its control copies it (the
                    // core's `copy`), and it can be neither swiped away nor moved (iOS 1227-1241).
                    if (row.action == "copy") face() else SwipeToDelete(onDelete = { onDelete(row) }) { face() }
                    RowSelectionMenu(rows, row.id, menuFor == row.id) { menuFor = null }
                    if (current == DropTarget.OnRow(row.id)) {
                        Box(Modifier.matchParentSize().border(BorderWidth.thick, colors.accent, RoundedCornerShape(Radius.medium)))
                    }
                }
            }
        }
        val d = drag
        if (d != null) {
            // The insertion line, the outdent band, and the lifted row under the finger.
            when (val t = current) {
                is DropTarget.Line -> {
                    val y = state.rows.getOrNull(t.index)?.let { bounds[it.id]?.top?.minus(with(density) { DragDistance.insertionLine.toPx() }) }
                        ?: state.rows.lastOrNull()?.let { bounds[it.id]?.bottom?.plus(with(density) { DragDistance.insertionLine.toPx() }) } ?: 0f
                    Box(
                        Modifier.offset { androidx.compose.ui.unit.IntOffset(0, y.toInt()) }.padding(horizontal = Spacing.s8)
                            .fillMaxWidth().heightIn(min = ControlHeight.dropLine).clip(CircleShape).background(colors.accent),
                    )
                }
                DropTarget.Outdent -> Row(
                    Modifier.fillMaxHeight().width(FrameSize.outdentZone).background(colors.accent.copy(alpha = 0.12f)),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardTab, null, tint = colors.accentInk, modifier = Modifier.graphicsLayerRotate180()) }
                else -> Unit
            }
            val height = bounds[d.row.id]?.height ?: 0f
            Box(
                Modifier.zIndex(1f).offset { androidx.compose.ui.unit.IntOffset(0, (d.pointer.y - d.grabY).toInt()) }
                    .padding(horizontal = Spacing.s8).fillMaxWidth().heightIn(min = with(density) { height.toDp() })
                    .shadow(AstridShadows.liftedCard, RoundedCornerShape(Radius.medium)),
            ) { TaskRowView(d.row, onLeading = {}, onOpen = {}) }
        }
    }
}

/** Bounds relative to [relativeTo] (the drag area's window position). */
private fun Modifier.onGloballyPositionedCompat(
    relativeTo: androidx.compose.ui.geometry.Offset = androidx.compose.ui.geometry.Offset.Zero,
    onBounds: (androidx.compose.ui.geometry.Rect) -> Unit,
) = this.then(Modifier.onGloballyPositioned { coords ->
    val b = coords.boundsInWindow()
    onBounds(b.translate(-relativeTo))
})

private fun Modifier.reportOrigin(onOrigin: (androidx.compose.ui.geometry.Offset) -> Unit) =
    this.then(Modifier.onGloballyPositioned { onOrigin(it.boundsInWindow().topLeft) })

/** The outdent arrow points left: KeyboardTab mirrored. */
private fun Modifier.graphicsLayerRotate180() = this.then(Modifier.graphicsLayer { rotationZ = 180f })

/**
 * A project view's rows (ADEV-712): a section per list under its name when sorted by List, else one
 * run with no head. A task in two lists is a row in each section, so keys carry the section. A
 * project has no order of its own, so the flat run has no drag; a list's section reorders that list
 * (ADEV-873, spec rule 6): press and hold a row, then drop it on the line between two of the same
 * section's rows. TalkBack gets Move up / Move down.
 */
@Composable
private fun SectionedRows(
    sections: List<RowSection>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onDelete: (TaskRow) -> Unit,
    onComplete: (TaskRow) -> Unit,
    onOpenTask: (String) -> Unit,
    selectedTaskId: String?,
    rows: RowSelection,
    onReorder: (String, String, Int) -> Unit,
) {
    val colors = AstridTheme.colors
    val density = androidx.compose.ui.platform.LocalDensity.current
    val slop = androidx.compose.ui.platform.LocalViewConfiguration.current.touchSlop
    var menuFor by remember { mutableStateOf<String?>(null) }
    val bounds = remember { androidx.compose.runtime.mutableStateMapOf<String, androidx.compose.ui.geometry.Rect>() }
    var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // The carried row, and which section it belongs to: a drop only ever lands in that one.
    var drag by remember { mutableStateOf<Pair<Int, RowDrag>?>(null) }
    /** The line the carried row would land on: its index among the section's rows (0 the top). */
    fun line(at: Int, d: RowDrag): Int? {
        val section = sections.getOrNull(at) ?: return null
        val y = d.pointer.y
        section.rows.forEachIndexed { i, r ->
            val b = bounds["$at:${r.id}"] ?: return@forEachIndexed
            if (y >= b.top && y <= b.bottom) return if (y < b.center.y) i else i + 1
        }
        return null
    }
    fun finish() {
        val (at, d) = drag ?: return
        drag = null
        if ((d.pointer - d.start).getDistance() < slop) {
            if (rows.holdStill(d.row.id)) menuFor = "$at:${d.row.id}"
            return
        }
        val section = sections.getOrNull(at) ?: return
        val listId = section.listId ?: return
        val t = line(at, d) ?: return
        val from = section.rows.indexOfFirst { it.id == d.row.id }
        val insertAt = if (from in 0 until t) t - 1 else t
        if (insertAt != from) onReorder(listId, d.row.id, insertAt)
    }
    Box(
        Modifier.fillMaxSize()
            .reportOrigin { origin = it }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val carried = drag ?: continue
                        val change = event.changes.firstOrNull() ?: continue
                        if (change.pressed) { drag = carried.first to carried.second.copy(pointer = change.position); change.consume() } else finish()
                    }
                }
            },
    ) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = Spacing.s8, end = Spacing.s8, top = Spacing.s8, bottom = Spacing.s8),
        verticalArrangement = Arrangement.spacedBy(Spacing.s8),
        modifier = Modifier.fillMaxSize().testTag("taskList").selectionKeys(rows.selection, rows.multi) { rows.displayed },
    ) {
        sections.forEachIndexed { at, section ->
            section.title?.let { title ->
                item(key = "section:$at:${section.listId}") {
                    Text(
                        title, style = TextStyles.headline, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Spacing.s8).semantics { heading() },
                    )
                }
            }
            itemsIndexed(section.rows, key = { _, row -> "$at:${row.id}" }) { index, row ->
                val face: @Composable () -> Unit = {
                    TaskRowView(
                        row, onLeading = { onComplete(row) }, onOpen = { rows.tap(row.id, onOpenTask) },
                        isSelected = rows.isSelected(row.id, selectedTaskId), compact = selectedTaskId != null,
                    )
                }
                val key = "$at:${row.id}"
                val reorders = section.canReorder && row.action != "copy"
                val upLabel = stringResource(R.string.tasks_move_up)
                val downLabel = stringResource(R.string.tasks_move_down)
                Box(
                    Modifier
                        .onGloballyPositionedCompat(relativeTo = origin) { bounds[key] = it }
                        .alpha(if (drag?.let { (a, d) -> a == at && d.row.id == row.id } == true) 0.3f else 1f)
                        .pointerInput(row.id, row.action, reorders) {
                            if (row.action == "copy") return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = { at0 ->
                                    if (!reorders) { if (rows.holdStill(row.id)) menuFor = key; return@detectDragGesturesAfterLongPress }
                                    val b = bounds[key] ?: return@detectDragGesturesAfterLongPress
                                    val p = androidx.compose.ui.geometry.Offset(b.left + at0.x, b.top + at0.y)
                                    drag = at to RowDrag(row, p, p.x, at0.y)
                                },
                                onDrag = { change, _ -> change.consume() },
                            )
                        }
                        .semantics {
                            val listId = section.listId
                            if (reorders && listId != null) customActions = buildList {
                                if (index > 0) add(androidx.compose.ui.semantics.CustomAccessibilityAction(upLabel) { onReorder(listId, row.id, index - 1); true })
                                if (index < section.rows.lastIndex) add(androidx.compose.ui.semantics.CustomAccessibilityAction(downLabel) { onReorder(listId, row.id, index + 1); true })
                            }
                        },
                ) {
                    if (row.action == "copy") face() else SwipeToDelete(onDelete = { onDelete(row) }) { face() }
                    RowSelectionMenu(rows, row.id, menuFor == key) { menuFor = null }
                }
            }
        }
    }
    val carried = drag
    if (carried != null) {
        val (at, d) = carried
        // The insertion line in the carried row's own section, and the lifted row under the finger.
        val section = sections.getOrNull(at)
        val t = line(at, d)
        if (section != null && t != null) {
            val y = section.rows.getOrNull(t)?.let { bounds["$at:${it.id}"]?.top?.minus(with(density) { DragDistance.insertionLine.toPx() }) }
                ?: section.rows.lastOrNull()?.let { bounds["$at:${it.id}"]?.bottom?.plus(with(density) { DragDistance.insertionLine.toPx() }) } ?: 0f
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset(0, y.toInt()) }.padding(horizontal = Spacing.s8)
                    .fillMaxWidth().heightIn(min = ControlHeight.dropLine).clip(CircleShape).background(colors.accent),
            )
        }
        val height = bounds["$at:${d.row.id}"]?.height ?: 0f
        Box(
            Modifier.zIndex(1f).offset { androidx.compose.ui.unit.IntOffset(0, (d.pointer.y - d.grabY).toInt()) }
                .padding(horizontal = Spacing.s8).fillMaxWidth().heightIn(min = with(density) { height.toDp() })
                .shadow(AstridShadows.liftedCard, RoundedCornerShape(Radius.medium)),
        ) { TaskRowView(d.row, onLeading = {}, onOpen = {}) }
    }
    }
}
