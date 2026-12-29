package com.gracefultools.astrid.ui.filters

import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.core.movesLists
import com.gracefultools.astrid.ui.common.CoreViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

@Serializable
data class FilterPick(
    val field: String = "",
    val value: String = "",
    val titleKey: String = "",
    val isSelected: Boolean = false,
    /** Core D77 (ADEV-736): the list's name an "Also in {list}" pick puts in its key; absent elsewhere. */
    val title: String? = null,
) {
    /** What the pick says: its key's words, with the list's name when it carries one (ADEV-703). */
    fun label(context: android.content.Context): String =
        title?.let { com.gracefultools.astrid.ui.common.CoreLabels.resolve(context, titleKey, it) }
            ?: com.gracefultools.astrid.ui.common.CoreLabels.resolve(context, titleKey)
}

/** One filter, and how it is chosen: one of [picks], or any number of [multi]'s switches (core ADEV-1448). */
@Serializable
data class FilterGroup(
    val field: String = "",
    val titleKey: String = "",
    val kind: String = SINGLE,
    val picks: List<FilterPick> = emptyList(),
    val multi: FilterToggles? = null,
) {
    /** A group chosen in a way this build does not know is left out, never drawn as a choice of one. */
    val canDraw: Boolean get() = kind == SINGLE || (kind == MULTI && multi != null)

    companion object {
        const val SINGLE = "single"
        const val MULTI = "multi"
    }
}

/** A `multi` group: its switches, the closed row's words, and its way back to everything. */
@Serializable
data class FilterToggles(
    val toggles: List<FilterToggle> = emptyList(),
    val summary: FilterSummary = FilterSummary(),
    /** Only while something is hidden. */
    val showAll: FilterShowAll? = null,
)

/** One switch. [value] is what a tap writes to the group's field; null shows everything. */
@Serializable
data class FilterToggle(val id: String = "", val title: String = "", val isShown: Boolean = true, val value: String? = null)

/** The closed row's words: [title] as it is, or else [titleKey] with how many of how many are shown. */
@Serializable
data class FilterSummary(val titleKey: String? = null, val title: String? = null, val shown: Int = 0, val total: Int = 0) {
    fun label(context: android.content.Context): String =
        title ?: titleKey?.let { com.gracefultools.astrid.ui.common.CoreLabels.resolve(context, it, shown, total) }.orEmpty()
}

@Serializable
data class FilterShowAll(val titleKey: String = "", val value: String? = null)

@Serializable
data class FilterOptions(
    val listId: String = "",
    val isFiltered: Boolean = false,
    val groups: List<FilterGroup> = emptyList(),
    /** Core ADEV-694: may this person make their view the list's default (owner or admin). */
    val canSetDefaultView: Boolean = false,
    /** Core ADEV-694: is this person looking at the list's default, with no view of their own. */
    val followsDefaultView: Boolean = false,
)

data class FiltersState(
    val groups: List<FilterGroup> = emptyList(),
    val isFiltered: Boolean = false,
    val error: String? = null,
    /** A list's own switches (not My Tasks'): subtasks inline, and a saved filter. */
    val showSubtasks: Boolean = true,
    val isSavedFilter: Boolean = false,
    /**
     * The one control the list default view adds (ADEV-699): "Make this the default for everyone".
     * Core decides who may (`canSetDefaultView`). It is not offered to someone already looking at
     * the default.
     */
    val offersMakeDefault: Boolean = false,
    /**
     * Whether the list's payload says anything about a default view (`followsDefaultView` present).
     * When it does, Clear All Filters returns to the default. When it says nothing (a server from
     * before the default), clearing stays what it was.
     */
    val knowsDefaultView: Boolean = false,
    val followsDefaultView: Boolean = false,
) {
    /** Clear All Filters does something: filters to clear, or a view of one's own to leave for the default. */
    val canClear: Boolean get() = isFiltered || (knowsDefaultView && !followsDefaultView)
}

/**
 * iOS's ListSortFiltersTab and MyTasksFilterSheet, one model for both (AATD-41): the core answers
 * the groups and their choices in iOS's order, for a list or for My Tasks (`virtual:my-tasks`), and
 * writes a pick wherever that filter lives (`setFilter`).
 */
class FiltersViewModel(
    private val core: Core,
    private val listId: String,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    /**
     * A project view's Sort & Filters instead of a list's (ADEV-712, core ADEV-786): read from
     * `projectViewFilterOptions`, each pick written back as the person's saved project view.
     */
    private val projectId: String? = null,
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(FiltersState())
    val state: StateFlow<FiltersState> = _state.asStateFlow()

    init {
        load()
        // A cleared view keeps its old filters until the server answers with the default's (core
        // `returnToListDefaultView`), so the screen reads again when the lists move (ADEV-718).
        work { core.changes.collect { if (it.movesLists) load() } }
    }

    fun load() = work {
        val read = projectId?.let { command("projectViewFilterOptions", "projectId" to it, "wide" to false) }
            ?: command("filterOptions", "listId" to listId)
        runCatching { CoreJson.decodeFromJsonElement(FilterOptions.serializer(), core.run(read)) }
            .onSuccess { options ->
                _state.update {
                    it.copy(
                        groups = options.groups.filter { group -> group.canDraw },
                        isFiltered = options.isFiltered,
                        offersMakeDefault = options.canSetDefaultView && !options.followsDefaultView,
                        followsDefaultView = options.followsDefaultView,
                    )
                }
            }
        if (listId != MY_TASKS && projectId == null) runCatching { core.run(command("list", "listId" to listId)) as? kotlinx.serialization.json.JsonObject }.getOrNull()?.let { list ->
            fun flag(name: String) = (list[name] as? kotlinx.serialization.json.JsonPrimitive)?.content
            _state.update {
                it.copy(
                    showSubtasks = flag("showSubtasks") != "false",
                    isSavedFilter = flag("isVirtual") == "true",
                    knowsDefaultView = flag("followsDefaultView") != null,
                )
            }
        }
    }

    /** iOS's "Show subtasks" for this list (updateList showSubtasks). */
    fun setShowSubtasks(on: Boolean) = change("showSubtasks" to on)

    /** iOS's "Saved Filter": the list shows what its filters keep, not its members (isVirtual). */
    fun setSavedFilter(on: Boolean) = change("isVirtual" to on)

    private fun change(vararg changes: Pair<String, Any?>) = work {
        try {
            core.run(command("updateList", "listId" to listId, "changes" to changes.toMap()))
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
        load()
    }

    /** "Make this the default for everyone" (ADEV-699): core `setListDefaultView`, journaled offline. */
    fun makeDefault() = work {
        run(command("setListDefaultView", "listId" to listId))
        load()
    }

    companion object {
        private const val MY_TASKS = "virtual:my-tasks"

        /** A project view's Sort & Filters (ADEV-712). */
        fun forProject(core: Core, projectId: String, dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate) =
            FiltersViewModel(core, "project:$projectId", dispatcher, projectId)
    }

    /** Writes [value] exactly as the core gave it; a `multi` group's may be null, "show everything". */
    fun pick(field: String, value: String?) = work {
        set(field, value)
        load()
    }

    /**
     * iOS's "Clear All Filters". On a list that knows a default view it drops this person's own view
     * and follows the list's default (core `returnToListDefaultView`, ADEV-699). Otherwise every
     * filter goes back to its first choice ("any") and the sort stays, as before.
     */
    fun clearAll() = work {
        if (_state.value.knowsDefaultView) {
            run(command("returnToListDefaultView", "listId" to listId))
            load()
            return@work
        }
        for (group in _state.value.groups) {
            if (group.field == "sortBy") continue
            if (group.multi != null) {
                group.multi.showAll?.let { set(group.field, it.value) }
                continue
            }
            val first = group.picks.firstOrNull() ?: continue
            if (!first.isSelected) set(group.field, first.value)
        }
        load()
    }

    // A project's pick is its `field` and `value` as the core gave them (ADEV-786): no translation.
    private suspend fun set(field: String, value: String?) = run(
        projectId?.let { command("saveProjectBoardRows", "projectId" to it, "view" to mapOf(field to value)) }
            ?: command("setFilter", "listId" to listId, "field" to field, "value" to value),
    )

    private suspend fun run(request: kotlinx.serialization.json.JsonObject) {
        try {
            core.run(request)
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
    }
}
