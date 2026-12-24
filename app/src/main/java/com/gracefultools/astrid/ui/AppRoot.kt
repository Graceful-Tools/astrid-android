package com.gracefultools.astrid.ui

import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gracefultools.astrid.AppGraph
import com.gracefultools.astrid.Arrival
import com.gracefultools.astrid.DeepLinks
import com.gracefultools.astrid.ui.tasks.NewTaskSheet
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import com.gracefultools.astrid.R
import com.gracefultools.astrid.factory
import com.gracefultools.astrid.ui.board.BoardContent
import com.gracefultools.astrid.ui.common.StatusPicker
import com.gracefultools.astrid.ui.board.BoardViewModel
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import com.gracefultools.astrid.ui.detail.TaskDetailScreen
import com.gracefultools.astrid.ui.detail.TaskDetailViewModel
import com.gracefultools.astrid.ui.lists.ListSettingsScreen
import com.gracefultools.astrid.ui.lists.ListSettingsViewModel
import com.gracefultools.astrid.ui.lists.NewListScreen
import com.gracefultools.astrid.ui.lists.NewListViewModel
import com.gracefultools.astrid.ui.account.ProfileScreen
import com.gracefultools.astrid.ui.account.ProfileViewModel
import com.gracefultools.astrid.ui.chat.ChatScreen
import com.gracefultools.astrid.ui.chat.ChatViewModel
import com.gracefultools.astrid.ui.search.SearchScreen
import com.gracefultools.astrid.ui.search.SearchViewModel
import com.gracefultools.astrid.ui.settings.SettingsScreen
import com.gracefultools.astrid.ui.settings.SettingsViewModel
import com.gracefultools.astrid.ui.sidebar.SidebarDrawer
import com.gracefultools.astrid.ui.sidebar.SidebarViewModel
import com.gracefultools.astrid.ui.tasks.TaskListScreen
import com.gracefultools.astrid.ui.tasks.TaskListViewModel
import kotlinx.coroutines.launch

/** iOS PublicListBrowserView, "Featured Lists" (AATD-46). */
const val PUBLIC_LISTS_ROUTE = "public-lists"

/** The core's id for My Tasks' filters (astrid_rules::filters::my_tasks::VIRTUAL_ID). */
private const val MY_TASKS_FILTER_ID = "virtual:my-tasks"

/** iOS's My Tasks title: " - Today !! !" for the due filter and priorities chosen, marks in their colours. */
@Composable
private fun myTasksSuffix(state: com.gracefultools.astrid.ui.filters.FiltersState, priorityColors: List<androidx.compose.ui.graphics.Color>): androidx.compose.ui.text.AnnotatedString? {
    val due = state.groups.firstOrNull { it.field == "filterDueDate" }?.picks?.firstOrNull { it.isSelected && it.value != "all" }
    val priority = state.groups.firstOrNull { it.field == "filterPriority" }?.picks?.firstOrNull { it.isSelected && it.value != "all" }
    if (due == null && priority == null) return null
    val dueWord = due?.let { com.gracefultools.astrid.ui.common.coreLabel(it.titleKey) }
    return androidx.compose.ui.text.buildAnnotatedString {
        append(" - ")
        if (dueWord != null) append(dueWord)
        priority?.value?.toIntOrNull()?.let { p ->
            if (dueWord != null) append(" ")
            pushStyle(androidx.compose.ui.text.SpanStyle(color = priorityColors[p.coerceIn(0, 3)]))
            append(if (p == 0) "○" else "!".repeat(p))
            pop()
        }
    }
}

/** iOS's getEmptyStateMessage: what an empty list says, by what kind of list it is. */
@Composable
private fun emptyMessage(list: com.gracefultools.astrid.model.ListSummary?, isMyTasks: Boolean): String = when {
    list == null -> stringResource(R.string.empty_state_default)
    isMyTasks || list.virtualListType == "my-tasks" -> stringResource(R.string.empty_state_my_tasks, stringResource(R.string.app_name))
    list.isVirtual == true -> if (list.virtualListType == "today") stringResource(R.string.empty_state_today) else stringResource(R.string.empty_state_default)
    list.privacy == "PUBLIC" -> stringResource(R.string.empty_state_public_list)
    list.privacy == "SHARED" -> stringResource(R.string.empty_state_shared_list)
    else -> stringResource(R.string.empty_state_list_with_name, list.name)
}

/** The signed-in app: the sidebar drawer over a list, with detail, search and settings pushed on top. */
@Composable
fun AppRoot(graph: AppGraph, onSignedOut: () -> Unit, onDeepLink: DeepLinks) {
    val nav = rememberNavController()
    val sidebar: SidebarViewModel = viewModel(factory = factory { SidebarViewModel(graph.core, sections = graph.preferences) })
    val tasks: TaskListViewModel = viewModel(factory = factory { TaskListViewModel(graph.core) })
    val side by sidebar.state.collectAsStateWithLifecycle()
    // The inbox (ADEV-794): one for the app, so the sidebar's badge and the screen agree. The cache
    // first, then the server; the core says when a sync pass moves it.
    val inbox: com.gracefultools.astrid.ui.notifications.NotificationsViewModel =
        viewModel(factory = factory { com.gracefultools.astrid.ui.notifications.NotificationsViewModel(graph.core) })
    val inboxState by inbox.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { inbox.load(); inbox.refresh() }
    val list by tasks.state.collectAsStateWithLifecycle()
    val boardVm: BoardViewModel = viewModel(factory = factory { BoardViewModel(graph.core) })
    val boardState by boardVm.state.collectAsStateWithLifecycle()
    // A project opened from the sidebar (ADEV-712): the core's project view, in list or board.
    val projectVm: com.gracefultools.astrid.ui.project.ProjectViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.project.ProjectViewModel(graph.core) })
    val projectList by projectVm.state.collectAsStateWithLifecycle()
    val projectBoard by projectVm.board.collectAsStateWithLifecycle()
    val projectMode by projectVm.mode.collectAsStateWithLifecycle()
    // List, messages or board, per list, on this device. A list with a board opens on it, as iOS's
    // does when a list with a project is selected (TaskListView 742-746).
    val viewModes = remember { mutableStateMapOf<String, com.gracefultools.astrid.ui.tasks.ViewMode>() }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { sidebar.load() }
    LaunchedEffect(side.selectedId, side.isViewingFeatured) {
        side.selected?.let { tasks.open(it.id, isVirtual = it.isVirtual == true, featured = side.featured?.takeIf { side.isViewingFeatured }) }
    }
    LaunchedEffect(side.selectedProject?.id) {
        side.selectedProject?.let { project -> projectVm.open(project.id, project.lists.associate { it.id to it.name }) }
    }
    val pending by onDeepLink.pending.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var newTask by remember { mutableStateOf<Arrival.NewTask?>(null) }
    var reminder by remember { mutableStateOf<Arrival.Reminder?>(null) }
    // Each arrival gets its own view model, even one identical to the last.
    var serial by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // A link, a share or a reminder: the screen it names (iOS DeepLinkManager / presenters, AATD-59).
    suspend fun arrive(arrival: Arrival) {
        when (arrival) {
            is Arrival.OpenTask -> nav.navigate("task/${arrival.ref}")
            is Arrival.OpenList -> { nav.popBackStack("list", inclusive = false); sidebar.select(arrival.id) }
            is Arrival.OpenPublicList -> { nav.popBackStack("list", inclusive = false); sidebar.selectFeatured(arrival.list) }
            // Somebody's profile; your own id turns into your own, editable one (AATD-69).
            is Arrival.OpenProfile -> nav.navigate("user/${arrival.userId}")
            is Arrival.OpenSettings -> nav.navigate(arrival.route)
            is Arrival.Shortcode -> arrive(DeepLinks.resolveShortcode(graph.core, arrival.code))
            is Arrival.OpenWeb -> runCatching {
                androidx.browser.customtabs.CustomTabsIntent.Builder().setShowTitle(true).build()
                    .launchUrl(context, android.net.Uri.parse(arrival.url))
            }
            is Arrival.NewTask -> { serial++; newTask = arrival }
            is Arrival.Reminder -> { serial++; reminder = arrival }
        }
    }
    LaunchedEffect(pending) { onDeepLink.take()?.let { arrive(it) } }
    newTask?.let { arrival ->
        val share: com.gracefultools.astrid.ui.share.ShareTaskViewModel =
            viewModel(key = "share-$serial", factory = factory { com.gracefultools.astrid.ui.share.ShareTaskViewModel(graph.core) })
        val shareState by share.state.collectAsStateWithLifecycle()
        LaunchedEffect(shareState.done) { if (shareState.done) { newTask = null; tasks.refresh() } }
        NewTaskSheet(
            initial = arrival.text, file = arrival.file, saving = shareState.saving, error = shareState.error,
            onDismiss = { newTask = null },
            onSave = { title, description, priority -> share.save(title, description, priority, arrival.file) },
        )
    }
    reminder?.let { arrival ->
        val vm: com.gracefultools.astrid.ui.reminders.ReminderViewModel = viewModel(
            key = "reminder-$serial",
            factory = factory { com.gracefultools.astrid.ui.reminders.ReminderViewModel(graph.core, arrival.taskIds) },
        )
        com.gracefultools.astrid.ui.reminders.ReminderOverlay(
            vm,
            onOpenTask = { nav.navigate("task/$it") },
            onFinished = { handled ->
                com.gracefultools.astrid.platform.ReminderNotifier.dismiss(context, handled)
                reminder = null
            },
        )
    }

    NavHost(nav, startDestination = "list") {
        composable("list") {
            // iPhone, iPad portrait, iPad landscape — by width, at the size classes every client
            // shares (AATD-61, ADEV-1093, iOS iPadPaneLayout): see PaneLayout.
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            val width = config.screenWidthDp
            val height = config.screenHeightDp
            val twoPane = PaneLayout.showsDetailPane(width)
            var paneTaskId by rememberSaveable { mutableStateOf<String?>(null) }
            val rowAnchor = remember { com.gracefultools.astrid.ui.common.SelectedRowAnchor() }
            var boardFullScreen by remember { mutableStateOf(graph.preferences.boardFullScreen) }
            var messagesHidden by remember { mutableStateOf(graph.preferences.messagesPaneHidden) }
            // iOS's search is a mode of the main pane, entered from the sidebar's magnifier.
            var searching by rememberSaveable { mutableStateOf(false) }
            // A second tap on the open task closes its pane (iOS TaskListView 871-872).
            val openTask: (String) -> Unit = { id -> if (twoPane) paneTaskId = PaneLayout.toggle(paneTaskId, id) else nav.navigate("task/$id") }
            LaunchedEffect(side.selectedId, side.selectedProjectId) { paneTaskId = null }

            val project = side.selectedProject
            val selected = side.selected
            val featured = side.featured?.takeIf { side.isViewingFeatured }
            val isMyTasks = selected != null && selected.id == side.myTasks?.id
            val hasBoard = selected?.projectId != null && featured == null
            // Messages for a list, and for My Tasks through the reader's virtual channel (AATD-62);
            // a saved filter has none, nor a featured list the reader is not in.
            // A project has no channel of its own: messages are a list's.
            val hasChannel = project == null && selected != null && (selected.isVirtual != true || isMyTasks) && featured == null
            val pinned = PaneLayout.pinsMessages(width, height) && hasChannel && !searching
            val storedMode = selected?.let { viewModes[it.id] }
                ?: if (hasBoard) com.gracefultools.astrid.ui.tasks.ViewMode.BOARD else com.gracefultools.astrid.ui.tasks.ViewMode.LIST
            val mode = when {
                project != null -> projectMode
                featured != null -> com.gracefultools.astrid.ui.tasks.ViewMode.LIST
                else -> PaneLayout.effectiveMode(storedMode, pinned)
            }
            val offersFullScreen = !searching && PaneLayout.offersFullScreen(width, mode)
            val fullScreen = offersFullScreen && boardFullScreen
            val permanentSidebar = PaneLayout.permanentSidebar(width, fullScreen)
            val showsMessages = !searching && PaneLayout.showsMessagesPane(width, height, mode, hasChannel, fullScreen)

            val sidebarContent: @Composable () -> Unit = {
                SidebarDrawer(
                    side,
                    onSelect = { searching = false; sidebar.select(it.id); scope.launch { drawer.close() } },
                    onSettings = { scope.launch { drawer.close() }; nav.navigate("settings") },
                    onSearch = { scope.launch { drawer.close() }; searching = true },
                    onProfile = { scope.launch { drawer.close() }; nav.navigate("profile") },
                    onToggleFavorite = sidebar::toggleFavorite,
                    onCreate = { sidebar.create(it); scope.launch { drawer.close() } },
                    onAddList = { scope.launch { drawer.close() }; nav.navigate("new-list") },
                    onSelectPublic = { searching = false; sidebar.selectFeatured(it); scope.launch { drawer.close() } },
                    onSeeAllPublic = { scope.launch { drawer.close() }; nav.navigate(PUBLIC_LISTS_ROUTE) },
                    onToggleSection = sidebar::toggleSection,
                    onSelectProject = { searching = false; sidebar.selectProject(it.id); scope.launch { drawer.close() } },
                    onNotifications = { scope.launch { drawer.close() }; nav.navigate("notifications") },
                    notificationsBadge = inboxState.badge,
                )
            }
            val chat: @Composable () -> Unit = {
                selected?.let { list ->
                    val vm: ChatViewModel = viewModel(key = "chat-${list.id}", factory = factory { ChatViewModel(graph.core, list.id) })
                    com.gracefultools.astrid.ui.chat.ChatPanel(vm)
                }
            }
            val listContent: @Composable () -> Unit = if (searching) ({
                val search: SearchViewModel = viewModel(factory = factory { SearchViewModel(graph.core) })
                SearchScreen(
                    search, onBack = { searching = false }, onOpenTask = openTask,
                    onMenu = if (permanentSidebar) null else ({ scope.launch { drawer.open() } }),
                )
            }) else if (project != null) ({
                // The project view (ADEV-712): the list screen and board, fed by the core's projectView.
                // The rotator is list ⇄ board; the filter button is the project's Sort & Filters.
                val projectFilters: com.gracefultools.astrid.ui.filters.FiltersViewModel = viewModel(
                    key = "filters-project-${project.id}",
                    factory = factory { com.gracefultools.astrid.ui.filters.FiltersViewModel.forProject(graph.core, project.id) },
                )
                // The project's lists, their order and the default list (ADEV-873), under its filters.
                val projectLists: com.gracefultools.astrid.ui.project.ProjectListsEditor = viewModel(
                    key = "lists-project-${project.id}",
                    factory = factory {
                        com.gracefultools.astrid.ui.project.ProjectListsEditor(graph.core, project.id, { id ->
                            (project.lists.map { it.id to it.name } + (side.favorites + side.lists).map { it.id to it.name })
                                .firstOrNull { it.first == id }?.second
                        })
                    },
                )
                var filtering by remember { mutableStateOf(false) }
                if (filtering) com.gracefultools.astrid.ui.filters.MyTasksFilterSheet(
                    projectFilters, onDismiss = { filtering = false; projectVm.reload() },
                    extra = { com.gracefultools.astrid.ui.project.ProjectListsSection(projectLists) },
                )
                projectList.statusPicker?.let { picker ->
                    StatusPicker(
                        picker.options, onPick = projectVm::pickStatus, onDismiss = projectVm::dismissStatusPicker,
                        row = picker.row, onComplete = projectVm::completeFromPicker,
                    )
                }
                com.gracefultools.astrid.ui.common.WaitingConditionPrompt(projectVm.waiting)
                TaskListScreen(
                    title = project.name,
                    state = projectList,
                    onMenu = if (permanentSidebar) null else ({ scope.launch { drawer.open() } }),
                    onOpenTask = openTask,
                    onComplete = { row -> if (row.action == "complete") projectVm.setCompleted(row.id, !row.completed) else projectVm.leading(row) },
                    onDelete = { projectVm.delete(it.id) },
                    onAdd = projectVm::create,
                    onRefresh = projectVm::refresh,
                    onLoadMore = {},
                    onDismissError = projectVm::dismissError,
                    emptyMessage = emptyMessage(null, false),
                    viewMode = mode,
                    hasBoard = true,
                    includesMessages = false,
                    onViewMode = { next -> projectVm.setMode(next) },
                    onFilter = { projectFilters.load(); projectLists.load(); filtering = true },
                    board = {
                        BoardContent(
                            projectBoard,
                            onOpenTask = openTask,
                            onMove = projectVm::moveTo,
                            onComplete = projectVm::leading,
                            onDrop = projectVm::drop,
                            onAddCard = projectVm::addCard,
                            onDismissError = projectVm::dismissError,
                            selectedTaskId = paneTaskId,
                            selection = projectVm.selection,
                            onApplySelection = projectVm::applySelection,
                        )
                    },
                    selectedTaskId = paneTaskId,
                    selection = projectVm.selection,
                    onApplySelection = projectVm::applySelection,
                    canAdd = projectList.canAdd,
                    onSectionReorder = projectVm::reorderInSection,
                    boardFullScreen = if (offersFullScreen) fullScreen else null,
                    onToggleBoardFullScreen = { boardFullScreen = !boardFullScreen; graph.preferences.boardFullScreen = boardFullScreen },
                )
            }) else ({
                val title = selected?.let { if (isMyTasks) stringResource(R.string.navigation_my_tasks) else it.name } ?: ""
                if (mode == com.gracefultools.astrid.ui.tasks.ViewMode.BOARD) LaunchedEffect(selected!!.id) { boardVm.open(selected.id, isVirtual = selected.isVirtual == true) }
                (list.statusPicker ?: boardState.statusPicker)?.let { picker ->
                    val fromBoard = boardState.statusPicker != null
                    StatusPicker(
                        picker.options,
                        onPick = { if (fromBoard) boardVm.pickStatus(it) else tasks.pickStatus(it) },
                        onDismiss = { if (fromBoard) boardVm.dismissStatusPicker() else tasks.dismissStatusPicker() },
                        row = picker.row,
                        onComplete = { if (fromBoard) boardVm.completeFromPicker() else tasks.completeFromPicker() },
                    )
                }
                // AATD-98: a move into Waiting with nothing to wait on asks what it waits for.
                com.gracefultools.astrid.ui.common.WaitingConditionPrompt(tasks.waiting)
                com.gracefultools.astrid.ui.common.WaitingConditionPrompt(boardVm.waiting)
                var filtering by remember { mutableStateOf(false) }
                val myFilters: com.gracefultools.astrid.ui.filters.FiltersViewModel? = if (isMyTasks) viewModel(
                    key = "filters-my-tasks", factory = factory { com.gracefultools.astrid.ui.filters.FiltersViewModel(graph.core, MY_TASKS_FILTER_ID) },
                ) else null
                val myFilterState = myFilters?.state?.collectAsStateWithLifecycle()?.value
                if (filtering && myFilters != null) {
                    com.gracefultools.astrid.ui.filters.MyTasksFilterSheet(myFilters, onDismiss = { filtering = false; tasks.reload() })
                }
                TaskListScreen(
                    title = title,
                    titleSuffix = myFilterState?.let { myTasksSuffix(it, com.gracefultools.astrid.ui.theme.AstridTheme.colors.priority) },
                    onFilter = if (isMyTasks) ({ myFilters?.load(); filtering = true }) else null,
                    viewMode = mode,
                    hasBoard = hasBoard,
                    // Pinned beside the list, messages are not a step of the rotator (iOS a34d0163).
                    includesMessages = hasChannel && !pinned,
                    onViewMode = { next -> selected?.let { viewModes[it.id] = next } },
                    onListSettings = selected?.takeIf {
                        com.gracefultools.astrid.ui.lists.ListSettingsEntry.opens(it.id, isMyTasks = isMyTasks, isFeatured = featured != null)
                    }?.let { list -> { nav.navigate("list/${list.id}") } },
                    board = {
                        androidx.compose.foundation.layout.Column {
                            // The project's goals and guardrails, folded; nothing when it has none (ADEV-184).
                            com.gracefultools.astrid.ui.board.ProjectGoalsStrip(boardState.goals)
                            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                                BoardContent(
                                    boardState,
                                    onOpenTask = openTask,
                                    onMove = boardVm::moveTo,
                                    onComplete = boardVm::leading,
                                    onDrop = boardVm::drop,
                                    onAddCard = boardVm::addCard,
                                    onDismissError = boardVm::dismissError,
                                    selectedTaskId = paneTaskId,
                                    selection = boardVm.selection,
                                    onApplySelection = boardVm::applySelection,
                                )
                            }
                        }
                    },
                    messages = chat,
                    emptyMessage = emptyMessage(selected, isMyTasks),
                    state = list,
                    // A permanent sidebar has nothing to open: no button that does nothing.
                    onMenu = if (permanentSidebar) null else ({ scope.launch { drawer.open() } }),
                    onOpenTask = openTask,
                    onComplete = { row -> if (row.action == "complete") tasks.setCompleted(row.id, !row.completed) else tasks.leading(row) },
                    onDelete = { tasks.delete(it.id) },
                    onAdd = tasks::create,
                    onRefresh = tasks::refresh,
                    onLoadMore = tasks::loadMore,
                    onDismissError = tasks::dismissError,
                    onPickPriority = tasks::choosePriority,
                    onPickAssignee = tasks::chooseAssignee,
                    onConnectAgents = { nav.navigate(com.gracefultools.astrid.ui.agentsconnections.ROUTE_AGENTS_CONNECTIONS) },
                    onDrop = { id, zone, target, at -> tasks.drop(id, zone, target, at) },
                    selectedTaskId = paneTaskId,
                    selection = tasks.selection,
                    onApplySelection = tasks::applySelection,
                    // iOS shows quick add where the reader may add: a collaborative public list, not a copy-only one.
                    canAdd = list.canAdd,
                    onCopyList = featured?.let { { scope.launch { if (tasks.copyList()) sidebar.load() } } },
                    boardFullScreen = if (offersFullScreen) fullScreen else null,
                    onToggleBoardFullScreen = { boardFullScreen = !boardFullScreen; graph.preferences.boardFullScreen = boardFullScreen },
                )
            })
            val detailPane: @Composable (String) -> Unit = { id ->
                val detail: TaskDetailViewModel = viewModel(key = "pane-$id", factory = factory { TaskDetailViewModel(graph.core, id) })
                detail.onDueDateSet = graph.notificationPrompt::request
                TaskDetailScreen(
                    detail, onBack = { paneTaskId = null }, onOpenTask = { paneTaskId = it }, onOpenList = { sidebar.select(it) },
                    onConnectAgents = { nav.navigate(com.gracefultools.astrid.ui.agentsconnections.ROUTE_AGENTS_CONNECTIONS) },
                )
            }
            val panes: @Composable () -> Unit = {
                androidx.compose.foundation.layout.BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize()) {
                  androidx.compose.runtime.CompositionLocalProvider(com.gracefultools.astrid.ui.common.LocalSelectedRowAnchor provides rowAnchor.takeIf { twoPane }) {
                    val openId = paneTaskId?.takeIf { twoPane }
                    val layout = PaneLayout.widths(
                        maxWidth, showsMessages, messagesHidden,
                        besideBoard = mode == com.gracefultools.astrid.ui.tasks.ViewMode.BOARD, detailOpen = openId != null,
                    )
                    val divider = com.gracefultools.astrid.ui.theme.AstridTheme.colors.border
                    androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.fillMaxSize()) {
                        // The list keeps the width left over, so it never reflows for a divider.
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { listContent() }
                        if (layout.messages > 0.dp) {
                            androidx.compose.material3.VerticalDivider(color = divider)
                            MessagesPane(
                                messagesHidden,
                                onToggle = { messagesHidden = !messagesHidden; graph.preferences.messagesPaneHidden = messagesHidden },
                                modifier = androidx.compose.ui.Modifier.width(layout.messages).testTag("messagesPane"),
                                chat = chat,
                            )
                        }
                        // Details open out of the selected row (DS7): the panel wears its outline and
                        // points at it, entering and leaving over motion.panel. The last task and width
                        // are kept so the panel can animate out after it is closed.
                        var shownId by remember { mutableStateOf(openId) }
                        var shownWidth by remember { mutableStateOf(layout.detail) }
                        if (openId != null && layout.detail > 0.dp) { shownId = openId; shownWidth = layout.detail }
                        val panelMotion = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntSize>(com.astrid.design.AstridTokens.Motion.panelDurationMillis)
                        val panelFade = androidx.compose.animation.core.tween<Float>(com.astrid.design.AstridTokens.Motion.panelDurationMillis)
                        // Under reduced motion (DS17) it fades without growing sideways.
                        val panelStill = com.gracefultools.astrid.ui.theme.LocalReducedMotion.current
                        androidx.compose.animation.AnimatedVisibility(
                            visible = openId != null && layout.detail > 0.dp,
                            enter = if (panelStill) androidx.compose.animation.fadeIn(panelFade) else androidx.compose.animation.expandHorizontally(panelMotion) + androidx.compose.animation.fadeIn(panelFade),
                            exit = if (panelStill) androidx.compose.animation.fadeOut(panelFade) else androidx.compose.animation.shrinkHorizontally(panelMotion) + androidx.compose.animation.fadeOut(panelFade),
                        ) {
                            shownId?.let { id ->
                                com.gracefultools.astrid.ui.detail.DetailsPanel(rowAnchor, androidx.compose.ui.Modifier.width(shownWidth).fillMaxHeight()) { detailPane(id) }
                            }
                        }
                    }
                  }
                }
            }
            if (permanentSidebar) {
                androidx.compose.material3.PermanentNavigationDrawer(drawerContent = sidebarContent) { panes() }
            } else {
                ModalNavigationDrawer(drawerState = drawer, drawerContent = sidebarContent) { panes() }
            }
        }
        composable(PUBLIC_LISTS_ROUTE) {
            val vm: com.gracefultools.astrid.ui.publiclists.PublicListsViewModel =
                viewModel(factory = factory { com.gracefultools.astrid.ui.publiclists.PublicListsViewModel(graph.core) })
            com.gracefultools.astrid.ui.publiclists.PublicListsScreen(
                vm, onBack = { nav.popBackStack() },
                onView = { list -> nav.popBackStack("list", inclusive = false); sidebar.selectFeatured(list) },
            )
        }
        composable("task/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            val detail: TaskDetailViewModel = viewModel(key = "detail-$id", factory = factory { TaskDetailViewModel(graph.core, id) })
            detail.onDueDateSet = graph.notificationPrompt::request
            TaskDetailScreen(
                detail, onBack = { nav.popBackStack() },
                onOpenTask = { nav.navigate("task/$it") },
                onOpenList = { sidebar.select(it); nav.popBackStack("list", inclusive = false) },
                onConnectAgents = { nav.navigate(com.gracefultools.astrid.ui.agentsconnections.ROUTE_AGENTS_CONNECTIONS) },
            )
        }
        composable("list/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            val vm: ListSettingsViewModel = viewModel(key = "list-$id", factory = factory { ListSettingsViewModel(graph.core, id) })
            ListSettingsScreen(vm, onBack = { nav.popBackStack() }, onOpenProfile = { nav.navigate("user/$it") }, onGone = {
                nav.popBackStack()
                side.myTasks?.let { sidebar.select(it.id) }
                sidebar.load()
            },
                filters = {
                    val filters: com.gracefultools.astrid.ui.filters.FiltersViewModel = viewModel(key = "filters-$id", factory = factory { com.gracefultools.astrid.ui.filters.FiltersViewModel(graph.core, id) })
                    val fs by filters.state.collectAsStateWithLifecycle()
                    com.gracefultools.astrid.ui.filters.FiltersPanel(filters, androidx.compose.ui.Modifier.padding(horizontal = com.gracefultools.astrid.ui.theme.Spacing.s16)) {
                        com.gracefultools.astrid.ui.filters.ListSwitches(fs, filters)
                    }
                },
                integrations = { com.gracefultools.astrid.ui.sync.ListIntegrationsSections(graph.core, id) },
                insights = {
                    val insights: com.gracefultools.astrid.ui.lists.ListInsightsViewModel = viewModel(key = "insights-$id", factory = factory { com.gracefultools.astrid.ui.lists.ListInsightsViewModel(graph.core, id) })
                    com.gracefultools.astrid.ui.lists.ListInsightsTab(insights)
                },
            )
        }
        composable("new-list") {
            val vm: NewListViewModel = viewModel(key = "new-list", factory = factory { NewListViewModel(graph.core) })
            // Android opens the new list once it is made; iOS's ListEditView only dismisses (PARITY).
            NewListScreen(vm, onCancel = { nav.popBackStack() }, onCreated = { id ->
                nav.popBackStack()
                sidebar.select(id)
                sidebar.load()
            })
        }
        composable("chat/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            val vm: ChatViewModel = viewModel(key = "chat-$id", factory = factory { ChatViewModel(graph.core, id) })
            val name = (listOfNotNull(side.myTasks) + side.favorites + side.lists).firstOrNull { it.id == id }?.name
            ChatScreen(vm, title = name ?: stringResource(R.string.chat_title), onBack = { nav.popBackStack() })
        }
        composable("notifications") {
            com.gracefultools.astrid.ui.notifications.NotificationsScreen(
                inbox, onBack = { nav.popBackStack() }, onOpenTask = { nav.navigate("task/$it") },
            )
        }
        composable("search") {
            val search: SearchViewModel = viewModel(factory = factory { SearchViewModel(graph.core) })
            SearchScreen(search, onBack = { nav.popBackStack() }, onOpenTask = { nav.navigate("task/$it") })
        }
        composable("settings") {
            val settings: SettingsViewModel = viewModel(factory = factory { SettingsViewModel(graph.core, graph.preferences) })
            val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
            val contacts: com.gracefultools.astrid.ui.settings.ContactsViewModel = viewModel(factory = factory {
                com.gracefultools.astrid.ui.settings.ContactsViewModel(graph.core, { com.gracefultools.astrid.platform.DeviceContacts.read(appContext) })
            })
            SettingsScreen(
                settings, onBack = { nav.popBackStack() }, onSignedOut = onSignedOut, onOpen = { nav.navigate(it) },
                canOpen = { route -> nav.graph.findNode(route) != null },
                contacts = contacts,
            )
        }
        composable("settings/reminders") {
            val settings: SettingsViewModel = viewModel(factory = factory { SettingsViewModel(graph.core, graph.preferences) })
            com.gracefultools.astrid.ui.settings.ReminderSettingsScreen(settings, onBack = { nav.popBackStack() })
        }
        composable("settings/appearance") {
            val settings: SettingsViewModel = viewModel(factory = factory { SettingsViewModel(graph.core, graph.preferences) })
            com.gracefultools.astrid.ui.settings.AppearanceSettingsScreen(settings, onBack = { nav.popBackStack() })
        }
        composable("settings/language") {
            com.gracefultools.astrid.ui.settings.LanguageSettingsScreen(onBack = { nav.popBackStack() })
        }
        composable("profile") {
            val vm: ProfileViewModel = viewModel(key = "profile", factory = factory { ProfileViewModel(graph.core) })
            ProfileScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("user/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            val vm: com.gracefultools.astrid.ui.account.PersonProfileViewModel =
                viewModel(key = "user-$id", factory = factory { com.gracefultools.astrid.ui.account.PersonProfileViewModel(graph.core, id) })
            com.gracefultools.astrid.ui.account.PersonProfileScreen(
                vm, onBack = { nav.popBackStack() },
                onOwnProfile = { nav.navigate("profile") { popUpTo("user/{id}") { inclusive = true } } },
                onOpenTask = { nav.navigate("task/$it") },
            )
        }
        composable("account") {
            val vm: ProfileViewModel = viewModel(key = "profile", factory = factory { ProfileViewModel(graph.core) })
            com.gracefultools.astrid.ui.account.AccountAccessScreen(vm, onBack = { nav.popBackStack() }, onDelete = { nav.navigate("account/delete") })
        }
        composable("account/delete") {
            val vm: ProfileViewModel = viewModel(key = "profile", factory = factory { ProfileViewModel(graph.core) })
            com.gracefultools.astrid.ui.account.DeleteAccountScreen(vm, onBack = { nav.popBackStack() }, onSignedOut = onSignedOut)
        }
        // Agents & Connections, the one settings entry (ADEV-443); it opens the per-agent controls
        // and the connection editor below for Connect and Manage.
        composable(com.gracefultools.astrid.ui.agentsconnections.ROUTE_AGENTS_CONNECTIONS) {
            val vm: com.gracefultools.astrid.ui.agentsconnections.AgentsConnectionsViewModel =
                viewModel(factory = factory { com.gracefultools.astrid.ui.agentsconnections.AgentsConnectionsViewModel(graph.core) })
            com.gracefultools.astrid.ui.agentsconnections.AgentsConnectionsScreen(vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate(it) })
        }
        // AI Agents, Connections, and GitHub Issues / Google Tasks sync (AATD-57).
        composable(com.gracefultools.astrid.ui.agents.AgentRoutes.HUB) {
            val vm: com.gracefultools.astrid.ui.agents.AgentsViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.agents.AgentsViewModel(graph.core) })
            com.gracefultools.astrid.ui.agents.AgentsScreen(vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate(it) })
        }
        composable(com.gracefultools.astrid.ui.agents.AgentRoutes.WEBHOOK) {
            val vm: com.gracefultools.astrid.ui.agents.WebhookViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.agents.WebhookViewModel(graph.core) })
            com.gracefultools.astrid.ui.agents.WebhookSettingsScreen(vm, onBack = { nav.popBackStack() })
        }
        composable(com.gracefultools.astrid.ui.agents.AgentRoutes.CUSTOM) {
            val vm: com.gracefultools.astrid.ui.agents.CustomAgentsViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.agents.CustomAgentsViewModel(graph.core) })
            com.gracefultools.astrid.ui.agents.CustomAgentsScreen(vm, onBack = { nav.popBackStack() })
        }
        composable(com.gracefultools.astrid.ui.agents.AgentRoutes.MODEL) {
            val vm: com.gracefultools.astrid.ui.agents.AstridModelViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.agents.AstridModelViewModel(graph.core) })
            com.gracefultools.astrid.ui.agents.AstridModelScreen(vm, onBack = { nav.popBackStack() }, onAddKey = { nav.popBackStack() })
        }
        composable(com.gracefultools.astrid.ui.agents.AgentRoutes.CONNECTIONS) {
            val vm: com.gracefultools.astrid.ui.connections.ConnectionsViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.connections.ConnectionsViewModel(graph.core) })
            com.gracefultools.astrid.ui.connections.ConnectionsScreen(vm, graph.core, onBack = { nav.popBackStack() })
        }
        composable(com.gracefultools.astrid.ui.sync.SyncRoutes.GITHUB) {
            val vm: com.gracefultools.astrid.ui.sync.ExternalSyncViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.sync.ExternalSyncViewModel(graph.core, com.gracefultools.astrid.ui.sync.SyncProvider.GITHUB) })
            com.gracefultools.astrid.ui.sync.ExternalSyncScreen(vm, onBack = { nav.popBackStack() })
        }
        composable(com.gracefultools.astrid.ui.sync.SyncRoutes.GOOGLE) {
            val vm: com.gracefultools.astrid.ui.sync.ExternalSyncViewModel = viewModel(factory = factory { com.gracefultools.astrid.ui.sync.ExternalSyncViewModel(graph.core, com.gracefultools.astrid.ui.sync.SyncProvider.GOOGLE) })
            com.gracefultools.astrid.ui.sync.ExternalSyncScreen(vm, onBack = { nav.popBackStack() })
        }
    }
}
