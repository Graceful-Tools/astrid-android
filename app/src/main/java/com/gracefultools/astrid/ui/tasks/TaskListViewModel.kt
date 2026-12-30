package com.gracefultools.astrid.ui.tasks

import com.gracefultools.astrid.core.touchesList
import com.gracefultools.astrid.core.ChangeKind
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.model.RowWindow
import com.gracefultools.astrid.model.TaskRow
import com.gracefultools.astrid.ui.common.CoreViewModel
import com.gracefultools.astrid.ui.common.MY_TASKS_ID
import com.gracefultools.astrid.ui.common.hidesTasks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.gracefultools.astrid.ui.publiclists.publicListsOn
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

data class TaskListState(
    val listId: String? = null,
    /** A filter (My Tasks, Today), not a place: a task made there goes into no list. */
    val isVirtual: Boolean = false,
    val rows: List<TaskRow> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    /** A refusal to show. Never set for an offline write — that is still going to happen. */
    val error: String? = null,
    /** Open when a row's leading control asked for the status picker. */
    val statusPicker: com.gracefultools.astrid.ui.common.LeadingOutcome.PickStatus? = null,
    /** The sort in force — `manual` lets a drag reorder (AATD-42). */
    val sortBy: String? = null,
    /** Whether the reader may add here; quick add hides when not (AATD-37). */
    val canAdd: Boolean = true,
    /** What the quick-add bar's leading control shows and its picker offers (`quickAddDefaults`). */
    val quickAdd: QuickAddDefaults = QuickAddDefaults(),
    /** A featured public list the reader is not in (AATD-46): Copy List in the header, no rotator. */
    val featured: Boolean = false,
    /** iOS isCopyingList: the Copy List button's spinner. */
    val copyingList: Boolean = false,
    /** iOS lists.copy_failed: "Couldn't copy that list. Please try again." */
    val copyListFailed: Boolean = false,
    /**
     * The open list's filters narrow it (core `filterOptions.isFiltered`, ADEV-739): the header's
     * funnel says so, as Windows' Filters button does (ADEV-704). A named list's gear does not (ADEV-1194).
     */
    val filtersOn: Boolean = false,
    /** No rows are drawn, though there are tasks here: a filter hides every one (ADEV-1521). */
    val tasksHidden: Boolean = false,
    /**
     * A project view's sections (ADEV-712): one per list when sorted by List, else one with no
     * head. Null for a list, which draws [rows] as they are.
     */
    val sections: List<RowSection>? = null,
    /**
     * A project view's composer target (ADEV-787, spec rule 7): the name of the list a quick-added
     * task goes to, from the core's `projectViewNewTaskList`, so the field says "Add a task to …".
     */
    val newTaskListName: String? = null,
)

/** A run of rows under a list's name; [title] is null for the flat project view's one section. */
data class RowSection(val listId: String?, val title: String?, val rows: List<TaskRow>) {
    /** A list's section (sorted by List) reorders that list by drag (ADEV-873, spec rule 6); the flat run has no order. */
    val canReorder: Boolean get() = listId != null
}

/** The core's answer for a new task's starting priority and assignee, and who may be chosen. */
@kotlinx.serialization.Serializable
data class QuickAddDefaults(
    val priority: Int = 0,
    val assigneeId: String? = null,
    val leading: com.gracefultools.astrid.model.LeadingControl = com.gracefultools.astrid.model.LeadingControl("checkbox"),
    val options: List<com.gracefultools.astrid.model.AssigneeOption> = emptyList(),
)

/**
 * One list's rows. The core filters, sorts, splices subtasks and projects each row; this holds
 * the window and dispatches what the person did.
 */
class TaskListViewModel(
    private val core: Core,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val locale: () -> String = { Locale.getDefault().toLanguageTag() },
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(TaskListState())
    val state: StateFlow<TaskListState> = _state.asStateFlow()
    private var generation = 0

    init {
        // A colleague's edit, a sync pass, a write landing: re-read what is on screen — unless the
        // change names only lists that are not this one (AATD-113).
        work {
            core.changes.collect { change ->
                val open = _state.value
                if (open.listId != null && change.touchesList(open.listId, open.isVirtual)) reload()
                else if (open.listId != null && change.kind == ChangeKind.LIST) refreshFilterMark()
            }
        }
    }

    /**
     * Open a list. [featured] is a public list the reader is not in, which the cache does not hold:
     * it travels with every `rowsForList` as the core's `list` input (iOS's featured mode).
     */
    fun open(listId: String, isVirtual: Boolean = false, featured: com.gracefultools.astrid.ui.publiclists.PublicListSummary? = null) {
        if (_state.value.listId == listId && (featured != null) == _state.value.featured) return
        generation++
        chosenPriority = null
        chosenAssignee = null
        featuredList = featured?.asTaskList()
        _state.value = TaskListState(listId = listId, isVirtual = isVirtual, loading = true, featured = featured != null)
        reload()
        loadQuickAdd()
    }

    private var featuredList: JsonObject? = null

    /**
     * The open list's rows. A featured list's come from `featuredRows` (core e2d0534): its tasks
     * fetched from the server, never cached, someone else's read-only — iOS's featuredListTasks.
     */
    private fun rowsCommand(listId: String, offset: Int, limit: Int) = featuredList?.let { list ->
        command("featuredRows", "listId" to listId, "list" to list)
    } ?: command("rowsForList", "listId" to listId, "offset" to offset, "limit" to limit)

    // What the person picked in the quick-add picker; null = not said, so the list's default stands.
    private var chosenPriority: Int? = null
    private var chosenAssignee: String? = null

    /**
     * The quick-add picker opened: ask the server about the agents this list may use, as the task
     * details' picker does for its task, then read the options again (ADEV-1383).
     */
    fun openQuickAdd() = work {
        val listId = _state.value.listId
        val lists = listOfNotNull(listId?.takeUnless { it.startsWith("virtual:") })
        runCatching { core.run(command("searchUsers", "query" to "", "listIds" to lists, "includeAgents" to true)) }
            .onSuccess { if (_state.value.listId == listId) readQuickAdd() }
    }

    /** The quick-add control's face and options, from the core: the list's defaults under what was chosen. */
    fun loadQuickAdd() = work { readQuickAdd() }

    private suspend fun readQuickAdd() {
        val listId = _state.value.listId
        val answer = runCatching {
            CoreJson.decodeFromJsonElement(
                QuickAddDefaults.serializer(),
                core.run(
                    command(
                        "quickAddDefaults",
                        *listOfNotNull(
                            listId?.let { "listId" to it },
                            chosenAssignee?.let { "assigneeId" to it },
                            chosenPriority?.let { "priority" to it },
                        ).toTypedArray(),
                    ),
                ),
            )
        }.getOrNull() ?: return
        _state.update { it.copy(quickAdd = answer) }
    }

    /** iOS's QuickAddPickerSheet: a priority for the next task. */
    fun choosePriority(priority: Int) { chosenPriority = priority; loadQuickAdd() }

    /** …and an assignee; null is "Unassigned", a choice the core spells `unassigned`. */
    fun chooseAssignee(userId: String?) { chosenAssignee = userId ?: "unassigned"; loadQuickAdd() }

    /** Bulk edit (ADEV-696): the selection, and one action for every task in it. */
    val selection = com.gracefultools.astrid.ui.common.TaskSelection(core)
    fun applySelection(taskIds: List<String>, action: Map<String, Any?>) = work { selection.apply(taskIds, action); reload() }

    fun reload() = work {
        val listId = _state.value.listId ?: return@work
        val mine = generation
        val wanted = maxOf(PAGE, _state.value.rows.size)
        try {
            val window = CoreJson.decodeFromJsonElement(
                RowWindow.serializer(),
                core.run(rowsCommand(listId, 0, wanted)),
            )
            // My Tasks is asked whatever its window says: that does not count its priorities (ADEV-1523).
            // Before the rows are shown, so the wrong words are never drawn first.
            val hidden = window.rows.isEmpty() && (window.isFiltered || listId == MY_TASKS_ID) && core.hidesTasks(listId)
            if (mine != generation) return@work
            _state.update { it.copy(rows = window.rows, tasksHidden = hidden, total = window.total, loading = false, sortBy = window.sortBy, canAdd = window.canAddTasks) }
        } catch (failure: CoreFailure) {
            if (mine == generation) _state.update { it.copy(loading = false, error = failure.shown()) }
        }
        readFilterMark()
    }

    /**
     * Re-read whether the open list is filtered (ADEV-739), for a change that touches no row of it.
     * A local `setFilter` raises no change until it is delivered, so closing the filter sheet reloads.
     */
    fun refreshFilterMark() = work { readFilterMark() }

    private suspend fun readFilterMark() {
        val open = _state.value
        val listId = open.listId ?: return
        // A featured list is someone else's, never cached: it has no filters of the reader's.
        if (open.featured) return
        val mine = generation
        val on = runCatching {
            (core.run(command("filterOptions", "listId" to listId)) as? JsonObject)?.get("isFiltered")?.let { it as? JsonPrimitive }?.contentOrNull == "true"
        }.getOrDefault(false)
        if (mine == generation) _state.update { it.copy(filtersOn = on) }
    }

    /** The next page, when the list is scrolled near its end. */
    fun loadMore() = work {
        val state = _state.value
        val listId = state.listId ?: return@work
        if (state.rows.size >= state.total) return@work
        val mine = generation
        runCatching {
            CoreJson.decodeFromJsonElement(
                RowWindow.serializer(),
                core.run(rowsCommand(listId, state.rows.size, PAGE)),
            )
        }.onSuccess { window ->
            if (mine == generation) _state.update { it.copy(rows = it.rows + window.rows, total = window.total) }
        }
    }

    /** Pull to refresh: a sync pass, then the rows again. */
    fun refresh() = work {
        _state.update { it.copy(refreshing = true) }
        runCatching { core.run(command("sync")) }
        _state.update { it.copy(refreshing = false) }
        reload()
    }

    /**
     * Complete or reopen a row — ONLY through `completeTask`, which owns repeat rollover (ASTRID.md
     * rule 3). The row flips on the tap and flips back only if the core refuses.
     */
    fun setCompleted(taskId: String, completed: Boolean) = work {
        flip(taskId, completed)
        try {
            core.run(command("completeTask", "taskId" to taskId, "completed" to completed, "source" to "android"))
        } catch (failure: CoreFailure) {
            if (failure.isStillPending) return@work
            flip(taskId, !completed)
            _state.update { it.copy(error = failure.message) }
        }
        reload()
    }

    /**
     * Add a task from the quick-add bar. `quickAdd` lets the core read `#list`, dates and priority
     * out of the words, as the account's smart parsing says; the reader's language decides which
     * words those are. Answers the new task's id, or null when none was made.
     */
    suspend fun create(title: String): String? {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        val state = _state.value
        val listIds = listOfNotNull(state.listId?.takeUnless { state.isVirtual })
        // In a real list the core applies that list's defaults itself. A virtual list has no row
        // for it to read them from, so the core's own quick-add answer for it is forwarded — in
        // My Tasks that is the reader, without whom the new task would leave the list it was
        // added to (D25: My Tasks is only what is assigned to you). A choice made in the picker
        // is sent as said; an unchosen priority is left to the words ("!!") and the list.
        val assigneeId = chosenAssignee ?: if (state.isVirtual && state.listId != null) {
            runCatching {
                ((core.run(command("quickAddDefaults", "listId" to state.listId)) as? JsonObject)?.get("assigneeId") as? JsonPrimitive)?.contentOrNull
            }.getOrNull()
        } else null
        return try {
            val made = core.run(
                command(
                    "createTask", "title" to trimmed, "listIds" to listIds, "quickAdd" to true, "locale" to locale(),
                    *listOfNotNull(assigneeId?.let { "assigneeId" to it }, chosenPriority?.let { "priority" to it }).toTypedArray(),
                ),
            )
            reload()
            ((made as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull ?: ""
        } catch (failure: CoreFailure) {
            if (failure.isStillPending) { reload(); return "" }
            _state.update { it.copy(error = failure.message) }
            null
        }
    }

    /**
     * A row dragged and dropped (AATD-42). The core decides what the drop means (iOS's rules,
     * `nestTask`); a drop on the line in a manually sorted list also writes the new order, the rows
     * as they now stand on screen (`setManualOrder`).
     */
    fun drop(taskId: String, zone: String, targetId: String? = null, insertAt: Int? = null) = work {
        val state = _state.value
        val listId = state.listId ?: return@work
        val rows = state.rows.map { it.id }
        try {
            core.run(
                command(
                    "nestTask", "taskId" to taskId, "zone" to zone,
                    *listOfNotNull(targetId?.let { "targetId" to it }, ("rowIds" to rows).takeIf { zone == "indent" }).toTypedArray(),
                ),
            )
            if (zone == "line" && insertAt != null && state.sortBy == "manual") {
                val order = rows.filter { it != taskId }.toMutableList().apply { add(insertAt.coerceIn(0, size), taskId) }
                core.run(command("setManualOrder", "listId" to listId, "order" to order))
            }
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
        reload()
    }

    /** AATD-98: asks what a task moved into Waiting waits for. */
    val waiting = com.gracefultools.astrid.ui.common.WaitingMoves(core) { reload() }

    private val rowActions = com.gracefultools.astrid.ui.common.RowActions(core, waiting)

    /** A tap on a row's leading control — whatever the core says that control does. */
    fun leading(row: com.gracefultools.astrid.model.TaskRow) = work {
        when (val outcome = rowActions.leading(row)) {
            is com.gracefultools.astrid.ui.common.LeadingOutcome.PickStatus -> _state.update { it.copy(statusPicker = outcome) }
            is com.gracefultools.astrid.ui.common.LeadingOutcome.Refused -> _state.update { it.copy(error = outcome.message) }
            com.gracefultools.astrid.ui.common.LeadingOutcome.Done -> reload()
        }
    }

    fun pickStatus(columnId: String) = work {
        val picker = _state.value.statusPicker ?: return@work
        _state.update { it.copy(statusPicker = null) }
        rowActions.setStatus(picker.taskId, columnId)?.let { message -> _state.update { it.copy(error = message) } }
        reload()
    }

    fun dismissStatusPicker() = _state.update { it.copy(statusPicker = null) }

    /** The picker's "Mark as done" / "Mark as to-do" row (ADEV-150): completes or reopens the row it opened from. */
    fun completeFromPicker() = work {
        val picker = _state.value.statusPicker ?: return@work
        _state.update { it.copy(statusPicker = null) }
        (rowActions.complete(picker.row) as? com.gracefultools.astrid.ui.common.LeadingOutcome.Refused)
            ?.let { refused -> _state.update { it.copy(error = refused.message) } }
        reload()
    }

    fun dismissError() = _state.update { it.copy(error = null, copyListFailed = false) }

    /**
     * iOS's Copy List (TaskListView.copyList): the featured list, with its tasks, into this account
     * through the core's `copyList`. Answers whether it was copied, so the sidebar can re-read.
     */
    suspend fun copyList(): Boolean {
        val state = _state.value
        val listId = state.listId?.takeIf { state.featured } ?: return false
        if (state.copyingList) return false
        // The server's public_lists flag off: refused without asking the core (ADEV-891).
        if (!core.publicListsOn()) { _state.update { it.copy(copyListFailed = true) }; return false }
        _state.update { it.copy(copyingList = true, copyListFailed = false) }
        val copied = try { core.run(command("copyList", "listId" to listId)); true } catch (_: CoreFailure) { false }
        _state.update { it.copy(copyingList = false, copyListFailed = !copied) }
        return copied
    }

    private fun flip(taskId: String, completed: Boolean) =
        _state.update { s -> s.copy(rows = s.rows.map { if (it.id == taskId) it.copy(completed = completed) else it }) }

    private fun CoreFailure.shown(): String? = if (isStillPending) null else message

    companion object {
        const val PAGE = 200
    }
}

/** The title the core answered a created task with — what the parser left after reading tags. */
internal fun createdTitle(answer: kotlinx.serialization.json.JsonElement): String? =
    ((answer as? JsonObject)?.get("title") as? JsonPrimitive)?.contentOrNull
