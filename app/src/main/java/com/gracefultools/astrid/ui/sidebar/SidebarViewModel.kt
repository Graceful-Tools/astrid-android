package com.gracefultools.astrid.ui.sidebar

import com.gracefultools.astrid.core.movesLists
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.model.ListSummary
import com.gracefultools.astrid.ui.common.CoreViewModel
import com.gracefultools.astrid.ui.publiclists.publicListPictures
import com.gracefultools.astrid.ui.publiclists.publicLists
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.contentOrNull

data class SidebarState(
    val myTasks: ListSummary? = null,
    val favorites: List<ListSummary> = emptyList(),
    val lists: List<ListSummary> = emptyList(),
    val selectedId: String? = null,
    val error: String? = null,
    /** Task counts by list id, the core's `listCounts` — My Tasks included (AITD-460). */
    val counts: Map<String, Int> = emptyMap(),
    /** The signed-in person, for the account card at the foot (iOS SidebarAccountEntry). */
    val user: com.gracefultools.astrid.model.UserSummary? = null,
    /** Where each list's picture comes from (`listImage`), by id. */
    val images: Map<String, String> = emptyMap(),
    /** iOS ListImagesVisibility: pictures, or a `#` in the list's colour (core `features`). */
    val showListImages: Boolean = true,
    /** The core's `publicLists`: the sidebar's two public sections (iOS ListSidebarView 349-429). */
    val publicLists: List<com.gracefultools.astrid.ui.publiclists.PublicListSummary> = emptyList(),
    /** A public list being viewed from the featured sections or the browser (iOS isViewingFromFeatured). */
    val featured: com.gracefultools.astrid.ui.publiclists.PublicListSummary? = null,
    /** The core's Projects section (AWTD-1681): empty when it draws none (no Project Mode, no projects). */
    val projects: List<SidebarProject> = emptyList(),
    /** The project opened as a project view (ADEV-712); null while a list is open. */
    val selectedProjectId: String? = null,
    /** The public sections the reader has hidden on this device (core D79, ADEV-891). */
    val hiddenSections: Set<SidebarSection> = emptySet(),
) {
    val selectedProject: SidebarProject? get() = selectedProjectId?.let { id -> projects.firstOrNull { it.id == id } }

    val selected: ListSummary? get() = (listOfNotNull(myTasks) + favorites + lists).firstOrNull { it.id == selectedId }
        ?: featured?.takeIf { it.id == selectedId }?.asListSummary()

    /** Whether the open list is a featured public one: read-only rows, Copy List, no rotator. */
    val isViewingFeatured: Boolean get() = featured != null && featured.id == selectedId

    val collaborativeLists get() = com.gracefultools.astrid.ui.publiclists.PublicListSections.collaborative(publicLists)
    val suggestedLists get() = com.gracefultools.astrid.ui.publiclists.PublicListSections.browsable(publicLists)
}

/**
 * The sidebar: My Tasks first and selected by default, then favourites, then every other place —
 * iOS's sidebar. Which lists are places, their order and their badges are the core's `sidebar`
 * command (astrid-rules `rows::sidebar`), never decided here (AATD-89).
 */
/** The core's `sidebar` answer (astrid-rules `rows::sidebar::Sections`). */
@Serializable
data class SidebarSections(
    val myTasks: ListSummary? = null,
    val favorites: List<ListSummary> = emptyList(),
    val lists: List<ListSummary> = emptyList(),
    /** Null when the core draws no Projects section. */
    val projects: List<SidebarProject>? = null,
)

/** One project in the sidebar (astrid-rules `rows::sidebar::SidebarProject`): its name opens the project view. */
@Serializable
data class SidebarProject(
    val id: String = "",
    val name: String = "",
    val color: String = "#3b82f6",
    val lists: List<ListSummary> = emptyList(),
)

class SidebarViewModel(
    private val core: Core,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    /** Where a hidden public section is remembered: the device's [com.gracefultools.astrid.Preferences]. */
    private val sections: SidebarSectionStore = SidebarSectionStore.InMemory(),
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(
        SidebarState(hiddenSections = SidebarSection.entries.filter { sections.isSidebarSectionHidden(it) }.toSet()),
    )
    val state: StateFlow<SidebarState> = _state.asStateFlow()

    init {
        work { core.changes.collect { if (it.movesLists) load() } }
    }

    fun load() = work { reload() }

    private suspend fun reload() {
        try {
            val sections = CoreJson.decodeFromJsonElement(SidebarSections.serializer(), core.run(command("sidebar")))
            val mine = sections.myTasks
            val favorites = sections.favorites
            val others = sections.lists
            val everything = listOfNotNull(mine) + favorites + others
            followNewId(everything)
            _state.update { old ->
                SidebarState(
                    myTasks = mine, favorites = favorites, lists = others,
                    selectedId = old.selectedId?.takeIf { id -> everything.any { it.id == id } || old.featured?.id == id }
                        ?: everything.firstOrNull()?.id,
                    publicLists = old.publicLists,
                    featured = old.featured,
                    projects = sections.projects.orEmpty(),
                    selectedProjectId = old.selectedProjectId?.takeIf { id -> sections.projects.orEmpty().any { it.id == id } },
                    // iOS's ListTaskCount: the badge the core put on each entry, My Tasks the reader's own.
                    counts = (listOfNotNull(mine) + favorites + others)
                        .mapNotNull { list -> list.taskCount?.let { list.id to it } }.toMap(),
                    user = old.user, images = old.images, showListImages = old.showListImages,
                    hiddenSections = old.hiddenSections,
                )
            }
            loadDecorations(favorites + others)
        } catch (failure: CoreFailure) {
            _state.update { it.copy(error = if (failure.isStillPending) null else failure.message) }
        }
    }

    /** A list made here is opened by its temporary id; once the server names it, stay on it (ADEV-718). */
    private suspend fun followNewId(lists: List<ListSummary>) {
        val open = _state.value.selectedId?.takeIf { id -> id.startsWith("temp") && lists.none { it.id == id } } ?: return
        val real = runCatching {
            ((core.run(command("resolveIds", "ids" to listOf(open))) as? kotlinx.serialization.json.JsonObject)?.get(open) as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
        }.getOrNull() ?: return
        _state.update { if (it.selectedId == open) it.copy(selectedId = real) else it }
    }

    /** The reader and list pictures: best effort, each on its own, after the lists draw. */
    private suspend fun loadDecorations(lists: List<ListSummary>) {
        val user = runCatching {
            CoreJson.decodeFromJsonElement(com.gracefultools.astrid.model.UserSummary.serializer(), core.run(command("currentUser")))
        }.getOrNull()
        val showImages = runCatching {
            ((core.run(command("features")) as? kotlinx.serialization.json.JsonObject)?.get("showListImages") as? kotlinx.serialization.json.JsonPrimitive)?.content != "false"
        }.getOrDefault(true)
        _state.update { it.copy(user = user ?: it.user, showListImages = showImages) }
        val images = lists.associate { list ->
            list.id to runCatching {
                ((core.run(command("listImage", "listId" to list.id)) as? kotlinx.serialization.json.JsonObject)
                    ?.get("source") as? kotlinx.serialization.json.JsonPrimitive)?.content
            }.getOrNull()
        }.mapNotNull { (id, source) -> source?.let { id to it } }.toMap()
        _state.update { it.copy(images = images) }
        // Online-only: offline, the public sections stay as they were (iOS shows none).
        val public = runCatching { core.publicLists() }.getOrNull() ?: return
        _state.update { it.copy(publicLists = public) }
        val publicImages = core.publicListPictures(public)
        _state.update { it.copy(images = it.images + publicImages) }
    }

    /** iOS's long press on a list row: favourite or unfavourite it. */
    fun toggleFavorite(list: ListSummary) = work {
        try {
            core.run(command("setListFavorite", "listId" to list.id, "favorite" to (list.isFavorite != true)))
        } catch (failure: CoreFailure) {
            if (!failure.isStillPending) _state.update { it.copy(error = failure.message) }
        }
        reload()
    }

    fun select(id: String) = _state.update { it.copy(selectedId = id, featured = it.featured?.takeIf { f -> f.id == id }, selectedProjectId = null) }

    /** A public section's heading: hide its rows and "See all", or show them again (core D79). */
    fun toggleSection(section: SidebarSection) {
        val hide = section !in _state.value.hiddenSections
        sections.setSidebarSectionHidden(section, hide)
        _state.update { it.copy(hiddenSections = if (hide) it.hiddenSections + section else it.hiddenSections - section) }
    }

    /** A project's name in the sidebar: open its project view (ADEV-712, spec rule 10). */
    fun selectProject(id: String) = _state.update { it.copy(selectedProjectId = id) }

    /** Open a public list from the featured sections or the browser (iOS isViewingFromFeatured). */
    fun selectFeatured(list: com.gracefultools.astrid.ui.publiclists.PublicListSummary) =
        _state.update { it.copy(selectedId = list.id, featured = list, selectedProjectId = null) }

    /** A new private list, opened once made — iOS's "Add List". */
    fun create(name: String) = work {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@work
        try {
            val made = CoreJson.decodeFromJsonElement(ListSummary.serializer(), core.run(command("createList", "name" to trimmed)))
            reload()
            _state.update { it.copy(selectedId = made.id.ifEmpty { it.selectedId }) }
        } catch (failure: CoreFailure) {
            _state.update { it.copy(error = if (failure.isStillPending) null else failure.message) }
        }
    }
}
