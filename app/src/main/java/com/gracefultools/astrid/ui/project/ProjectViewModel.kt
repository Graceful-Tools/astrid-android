package com.gracefultools.astrid.ui.project

import com.gracefultools.astrid.core.ChangeKind
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.core.touchesList
import com.gracefultools.astrid.model.Board
import com.gracefultools.astrid.model.BoardColumn
import com.gracefultools.astrid.model.BoardColumnSection
import com.gracefultools.astrid.model.TaskRow
import com.gracefultools.astrid.ui.board.BoardState
import com.gracefultools.astrid.ui.common.CoreViewModel
import com.gracefultools.astrid.ui.common.hidesTasks
import com.gracefultools.astrid.ui.common.mayAddTo
import com.gracefultools.astrid.ui.tasks.RowSection
import com.gracefultools.astrid.ui.tasks.TaskListState
import com.gracefultools.astrid.ui.tasks.ViewMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/** One of the project's columns in a group: `board_cards::column_cards`, its cards by id (core D78). */
@Serializable
data class ProjectViewColumn(
    val id: String = "",
    val name: String = "",
    val description: String? = null,
    val kind: String = "status",
    val taskIds: List<String> = emptyList(),
)

/** A group: one list when sorted by List, else the whole project with no list. */
@Serializable
data class ProjectViewGroup(
    val listId: String? = null,
    val taskIds: List<String> = emptyList(),
    val columns: List<ProjectViewColumn> = emptyList(),
    /** For each task, the lists to draw as chips; a group drops its own list's chip. */
    val chips: Map<String, List<String>> = emptyMap(),
)

/** The core's `projectView` answer (astrid-core D78, ADEV-782). */
@Serializable
data class ProjectViewAnswer(
    val viewMode: String = "list",
    val sortBy: String? = null,
    val grouped: Boolean = false,
    val groups: List<ProjectViewGroup> = emptyList(),
    val defaultListId: String? = null,
    val rows: List<TaskRow> = emptyList(),
    val isFiltered: Boolean = false,
)

/**
 * How the core's answer is drawn, and nothing more: the groups, their order, which chips and which
 * column are all the core's. Pure, so the tests read it without a screen.
 */
object ProjectViewLayout {
    /** A row with only the chips the group names, in the group's order. */
    private fun TaskRow.withChips(ids: List<String>?): TaskRow =
        if (ids == null) this else copy(listChips = ids.mapNotNull { id -> listChips.firstOrNull { it.id == id } })

    /** List view: a section per group; a flat view's one section has no head. */
    fun sections(answer: ProjectViewAnswer, listNames: Map<String, String>): List<RowSection> {
        val byId = answer.rows.associateBy { it.id }
        return answer.groups.map { group ->
            RowSection(
                listId = group.listId,
                title = group.listId?.takeIf { answer.grouped }?.let { id -> listName(id, answer, listNames) },
                rows = group.taskIds.mapNotNull { id -> byId[id]?.withChips(group.chips[id]) },
            )
        }
    }

    /** A list's name: the project's own, else a chip that names it. */
    fun listName(id: String, answer: ProjectViewAnswer, listNames: Map<String, String>): String =
        listNames[id] ?: answer.rows.firstNotNullOfOrNull { row -> row.listChips.firstOrNull { it.id == id }?.name } ?: ""

    /**
     * Board view: the project's columns. Sorted by List on a phone, a column holds each group's cards
     * in the groups' order under the list's name (ADEV-787), a card once — under the first list it is
     * in, as Compose keys a column's cards by id.
     */
    fun board(answer: ProjectViewAnswer, projectId: String, listNames: Map<String, String> = emptyMap()): Board {
        val byId = answer.rows.associateBy { it.id }
        val single = answer.groups.size == 1
        val sectioned = answer.grouped && answer.groups.any { it.listId != null }
        val order = answer.groups.flatMap { it.columns }.map { it.id }.distinct()
        val columns = order.map { columnId ->
            val parts = answer.groups.mapNotNull { group -> group.columns.firstOrNull { it.id == columnId }?.let { group to it } }
            val head = parts.first().second
            val shown = mutableSetOf<String>()
            val cards = mutableListOf<TaskRow>()
            val sections = mutableListOf<BoardColumnSection>()
            parts.forEach { (group, column) ->
                val mine = column.taskIds.filter { it in byId && shown.add(it) }
                // Under a list's head the group's chips (its own list dropped) read right, as in the list view.
                cards += mine.map { id -> byId.getValue(id).withChips(if (single || sectioned) group.chips[id] else null) }
                val listId = group.listId
                if (sectioned && listId != null && mine.isNotEmpty()) sections += BoardColumnSection(listId, listName(listId, answer, listNames), mine)
            }
            BoardColumn(id = head.id, name = head.name, description = head.description, kind = head.kind, total = cards.size, cards = cards, sections = sections)
        }
        return Board(projectId = projectId, listId = null, columns = columns)
    }

    /** Where a drop lands, for `moveProjectViewCard`: the group list it reorders (null on the flat board) and the index. */
    data class Drop(val groupListId: String?, val index: Int)

    /**
     * A drop at [index] among [columnId]'s cards (the lifted one left out, as the board's geometry
     * counts them). Sorted by List it is the card's own list's reorder (rule 6), at its place among
     * that list's cards in the column, so a drag never moves a task to another list. The flat board
     * keeps the index as it is.
     */
    fun drop(board: Board, taskId: String, columnId: String, index: Int): Drop {
        val own = board.columns.flatMap { it.sections }.firstOrNull { taskId in it.taskIds } ?: return Drop(null, index)
        val target = board.columns.firstOrNull { it.id == columnId } ?: return Drop(own.listId, 0)
        val mine = target.sections.firstOrNull { it.listId == own.listId }?.taskIds.orEmpty().toSet()
        val before = target.cards.filter { it.id != taskId }.take(index.coerceAtLeast(0)).count { it.id in mine }
        return Drop(own.listId, before)
    }

    /**
     * A row dropped at [insertAt] inside a list view [section] (ADEV-873): the section's rows as they
     * now stand, the carried one at its new place among the others. `setManualOrder` takes them as the
     * rows on screen and completes the list's order itself. Null when the row is not in the section.
     */
    fun sectionOrder(section: RowSection, taskId: String, insertAt: Int): List<String>? {
        val ids = section.rows.map { it.id }.distinct()
        if (taskId !in ids) return null
        return ids.filter { it != taskId }.toMutableList().apply { add(insertAt.coerceIn(0, size), taskId) }
    }
}

/**
 * A project opened like a list of its lists' tasks (ADEV-712; astrid-web docs/specs/PROJECT_VIEW.md).
 * The core builds the whole view from its store (`projectView`), so it works offline; this asks, lays
 * it out through [ProjectViewLayout] and sends what the person did. A phone opens in list view with
 * the automatic sort (spec decision 4), so every read says `wide: false`.
 */
class ProjectViewModel(
    private val core: Core,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val locale: () -> String = { Locale.getDefault().toLanguageTag() },
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(TaskListState())
    /** The list view, in the shape the list screen draws (`sections` set). */
    val state: StateFlow<TaskListState> = _state.asStateFlow()

    private val _board = MutableStateFlow(BoardState())
    val board: StateFlow<BoardState> = _board.asStateFlow()

    private val _mode = MutableStateFlow(ViewMode.LIST)
    val mode: StateFlow<ViewMode> = _mode.asStateFlow()

    private var projectId: String? = null
    private var listNames: Map<String, String> = emptyMap()
    private var watched: Set<String> = emptySet()
    private var generation = 0

    init {
        work {
            core.changes.collect { change ->
                if (projectId == null) return@collect
                val touches = change.kind == ChangeKind.LIST || watched.any { change.touchesList(it, false) }
                if (touches) reload()
            }
        }
    }

    /** Open project [id]; [lists] names its lists, for the section heads. */
    fun open(id: String, lists: Map<String, String>) {
        listNames = lists
        if (projectId == id) { reload(); return }
        projectId = id
        generation++
        watched = lists.keys
        _state.value = TaskListState(listId = id, loading = true)
        _board.value = BoardState()
        reload()
        // The saved rows and view, fresh from the server when online; the core caches them, so the
        // next read (and an offline open) draws the person's own view. Best effort.
        work {
            runCatching { core.run(command("projectBoardRows", "projectId" to id)) }
            if (projectId == id) reload()
        }
    }

    fun reload() = work { read(null) }

    /** Bulk edit (ADEV-696): the selection, and one action for every task in it. */
    val selection = com.gracefultools.astrid.ui.common.TaskSelection(core)
    fun applySelection(taskIds: List<String>, action: Map<String, Any?>) = work { selection.apply(taskIds, action); read(null) }

    private suspend fun read(viewMode: String?) {
        val id = projectId ?: return
        val mine = generation
        try {
            val answer = CoreJson.decodeFromJsonElement(
                ProjectViewAnswer.serializer(),
                core.run(command("projectView", "projectId" to id, "wide" to false, *listOfNotNull(viewMode?.let { "viewMode" to it }).toTypedArray())),
            )
            if (mine != generation) return
            val sections = ProjectViewLayout.sections(answer, listNames)
            val rows = sections.flatMap { it.rows }.distinctBy { it.id }
            // Before the rows are shown, so the wrong words are never drawn first (ADEV-1521).
            val hidden = rows.isEmpty() && answer.isFiltered && listNames.keys.any { core.hidesTasks(it) }
            // The composer says where a new task goes (rule 7). Best effort: without it, the plain words.
            val target = if (answer.groups.isEmpty() && answer.defaultListId == null) null else try {
                ((core.run(command("projectViewNewTaskList", "projectId" to id)) as? JsonObject)?.get("listId") as? JsonPrimitive)?.contentOrNull
            } catch (_: CoreFailure) { null }
            // The words and the add box follow the core's answer for that list (ADEV-1537).
            val canAdd = (answer.groups.isNotEmpty() || answer.defaultListId != null) && (target == null || core.mayAddTo(target))
            if (mine != generation) return
            watched = watched + answer.groups.mapNotNull { it.listId } + answer.groups.flatMap { g -> g.chips.values.flatten() }
            _mode.value = if (answer.viewMode == "board") ViewMode.BOARD else ViewMode.LIST
            _state.update {
                it.copy(
                    rows = rows, total = rows.size, sections = sections, loading = false, sortBy = answer.sortBy,
                    filtersOn = answer.isFiltered, tasksHidden = hidden, canAdd = canAdd,
                    newTaskListName = target?.let { list -> ProjectViewLayout.listName(list, answer, listNames).ifEmpty { null } },
                )
            }
            _board.update { it.copy(listId = id, board = ProjectViewLayout.board(answer, id, listNames)) }
        } catch (failure: CoreFailure) {
            if (mine == generation && !failure.isStillPending) _state.update { it.copy(loading = false, error = failure.message) }
        }
    }

    /** The header's list/board switch: that mode now, and saved as this person's (ADEV-766). */
    fun setMode(next: ViewMode) = work {
        val id = projectId ?: return@work
        val wire = if (next == ViewMode.BOARD) "board" else "list"
        _mode.value = next
        try {
            core.run(command("saveProjectBoardRows", "projectId" to id, "view" to mapOf("viewMode" to wire)))
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
        read(wire)
    }

    /** Quick add: the core says which list a new task goes to (rule 7); the task lives in that one list. */
    suspend fun create(title: String): String? {
        val id = projectId ?: return null
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val target = ((core.run(command("projectViewNewTaskList", "projectId" to id)) as? JsonObject)?.get("listId") as? JsonPrimitive)?.contentOrNull
                ?: return null
            val made = core.run(command("createTask", "title" to trimmed, "listIds" to listOf(target), "quickAdd" to true, "locale" to locale()))
            read(null)
            ((made as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull ?: ""
        } catch (failure: CoreFailure) {
            if (failure.isStillPending) { read(null); return "" }
            _state.update { it.copy(error = failure.message) }
            null
        }
    }

    /** A card dropped on the board: the core's `moveProjectViewCard` writes what that means (rule 6). */
    fun drop(taskId: String, columnId: String, index: Int) {
        val at = ProjectViewLayout.drop(_board.value.board ?: return, taskId, columnId, index)
        move(taskId, columnId, at.index, at.groupListId)
    }

    /**
     * A row dragged inside a list view section, sorted by List (ADEV-873, spec rule 6): that list's
     * own order (`setManualOrder`), which the project's sections are arranged by. Never a status
     * change and never another list — `moveProjectViewCard` places a card among one column's cards,
     * and a list view section holds every column.
     */
    fun reorderInSection(listId: String, taskId: String, insertAt: Int) = work {
        val section = _state.value.sections?.firstOrNull { it.listId == listId && it.canReorder } ?: return@work
        val order = ProjectViewLayout.sectionOrder(section, taskId, insertAt) ?: return@work
        try {
            core.run(command("setManualOrder", "listId" to listId, "order" to order))
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
        read(null)
    }

    /** "Move to…" from a card's menu: a status change, never a reorder, so no group. */
    fun moveTo(taskId: String, columnId: String) = move(taskId, columnId, null, null)

    private fun move(taskId: String, columnId: String, index: Int?, groupListId: String?) = work {
        val id = projectId ?: return@work
        waiting.move(taskId) { wait ->
            core.run(
                command(
                    "moveProjectViewCard", "projectId" to id, "taskId" to taskId, "column" to columnId,
                    *listOfNotNull(index?.let { "index" to it.coerceAtLeast(0) }, groupListId?.let { "groupListId" to it }).toTypedArray(),
                    "dueDateTime" to wait?.dueDateTime, "isAllDay" to wait?.isAllDay, "waitOnTaskId" to wait?.waitOnTaskId,
                    "keepAssignee" to (wait?.keepAssignee == true),
                ),
            )
        }?.let { message -> _state.update { it.copy(error = message) } }
        read(null)
    }

    /** iOS's quick add at the foot of a column: a card in that column of the list a new task goes to. */
    suspend fun addCard(columnId: String, title: String): Boolean {
        val id = projectId ?: return false
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val target = ((core.run(command("projectViewNewTaskList", "projectId" to id)) as? JsonObject)?.get("listId") as? JsonPrimitive)?.contentOrNull
                ?: return false
            core.run(command("addBoardCard", "listId" to target, "columnId" to columnId, "title" to trimmed))
            read(null)
            true
        } catch (failure: CoreFailure) {
            if (failure.isStillPending) { read(null); true } else { _state.update { it.copy(error = failure.message) }; false }
        }
    }

    /** Complete or reopen — ONLY through `completeTask`, which owns repeat rollover. */
    fun setCompleted(taskId: String, completed: Boolean) = work {
        try {
            core.run(command("completeTask", "taskId" to taskId, "completed" to completed, "source" to "android"))
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
        read(null)
    }

    /** AATD-98: asks what a task moved into Waiting waits for. */
    val waiting = com.gracefultools.astrid.ui.common.WaitingMoves(core) { reload() }

    private val rowActions = com.gracefultools.astrid.ui.common.RowActions(core, waiting)

    /** A tap on a row's or card's leading control — whatever the core says it does. */
    fun leading(row: TaskRow) = work {
        when (val outcome = rowActions.leading(row)) {
            is com.gracefultools.astrid.ui.common.LeadingOutcome.PickStatus -> _state.update { it.copy(statusPicker = outcome) }
            is com.gracefultools.astrid.ui.common.LeadingOutcome.Refused -> _state.update { it.copy(error = outcome.message) }
            com.gracefultools.astrid.ui.common.LeadingOutcome.Done -> read(null)
        }
    }

    fun pickStatus(columnId: String) = work {
        val picker = _state.value.statusPicker ?: return@work
        _state.update { it.copy(statusPicker = null) }
        rowActions.setStatus(picker.taskId, columnId)?.let { message -> _state.update { it.copy(error = message) } }
        read(null)
    }

    fun dismissStatusPicker() = _state.update { it.copy(statusPicker = null) }

    fun completeFromPicker() = work {
        val picker = _state.value.statusPicker ?: return@work
        _state.update { it.copy(statusPicker = null) }
        (rowActions.complete(picker.row) as? com.gracefultools.astrid.ui.common.LeadingOutcome.Refused)
            ?.let { refused -> _state.update { it.copy(error = refused.message) } }
        read(null)
    }

    /** Pull to refresh: a sync pass, then the view again. */
    fun refresh() = work {
        _state.update { it.copy(refreshing = true) }
        runCatching { core.run(command("sync")) }
        _state.update { it.copy(refreshing = false) }
        read(null)
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
        _board.update { it.copy(error = null) }
    }
}
