package com.gracefultools.astrid.ui.project

import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.ui.common.CoreViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The core's `projectBoardRows` answer, the parts the editor draws (AWTD-1676). */
@Serializable
data class ProjectBoardRowsAnswer(
    val projectId: String = "",
    val rowListIds: List<String> = emptyList(),
    val candidateListIds: List<String> = emptyList(),
    val canAddRow: Boolean = false,
)

data class ProjectListRow(val id: String, val name: String)

data class ProjectListsState(
    /** The lists the project draws, in order. */
    val rows: List<ProjectListRow> = emptyList(),
    /** Lists that could be added. */
    val candidates: List<ProjectListRow> = emptyList(),
    val canAdd: Boolean = false,
    /** The list a new task goes to when nothing narrower says (spec rule 7), as the core resolves it. */
    val defaultListId: String? = null,
    /** iOS's `saveFailed`: the last save did not take; the rows are as they were. */
    val saveFailed: Boolean = false,
)

/**
 * iOS's `BoardRowsEditor` (ADEV-541) for a project, with the default-list mark (ADEV-873, spec rule
 * 7): which lists the project shows, in what order, and which one new tasks go to. Reads the core's
 * `projectBoardRows`; every change is a `saveProjectBoardRows` — the whole `listIds` for a move,
 * `addListId`, `removeListId`, or `view: { defaultListId }`. Which list is the default (the chosen
 * one, else the first) is the core's `projectView.defaultListId`; nothing is decided here.
 */
class ProjectListsEditor(
    private val core: Core,
    private val projectId: String,
    /** A list's name, from the lists this person has. */
    private val nameOf: (String) -> String?,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(ProjectListsState())
    val state: StateFlow<ProjectListsState> = _state.asStateFlow()

    fun load() = work {
        runCatching { core.run(command("projectBoardRows", "projectId" to projectId)) }.getOrNull()?.let(::show)
        readDefault()
    }

    fun makeDefault(listId: String) = save("view" to mapOf("defaultListId" to listId))

    fun move(listId: String, up: Boolean) {
        val ids = _state.value.rows.map { it.id }.toMutableList()
        val from = ids.indexOf(listId)
        val to = if (up) from - 1 else from + 1
        if (from < 0 || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        save("listIds" to ids)
    }

    fun add(listId: String) = save("addListId" to listId)

    fun remove(listId: String) = save("removeListId" to listId)

    private fun save(change: Pair<String, Any?>) = work {
        val answer = try {
            core.run(command("saveProjectBoardRows", "projectId" to projectId, change))
        } catch (_: CoreFailure) {
            // Online only, like web: a failure is not queued, so say so and keep the rows.
            _state.update { it.copy(saveFailed = true) }
            return@work
        }
        _state.update { it.copy(saveFailed = false) }
        if (answer is JsonObject && "rowListIds" in answer) show(answer)
        else runCatching { core.run(command("projectBoardRows", "projectId" to projectId)) }.getOrNull()?.let(::show)
        readDefault()
    }

    private fun show(answer: JsonElement) {
        val rows = runCatching { CoreJson.decodeFromJsonElement(ProjectBoardRowsAnswer.serializer(), answer) }.getOrNull() ?: return
        fun named(id: String) = ProjectListRow(id, nameOf(id) ?: "")
        _state.update {
            it.copy(rows = rows.rowListIds.map(::named), candidates = rows.candidateListIds.map(::named), canAdd = rows.canAddRow)
        }
    }

    private suspend fun readDefault() {
        val view = try {
            CoreJson.decodeFromJsonElement(ProjectViewAnswer.serializer(), core.run(command("projectView", "projectId" to projectId, "wide" to false)))
        } catch (_: Exception) { return }
        _state.update { it.copy(defaultListId = view.defaultListId) }
    }
}
