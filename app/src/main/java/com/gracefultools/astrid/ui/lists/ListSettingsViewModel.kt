package com.gracefultools.astrid.ui.lists

import kotlinx.serialization.json.booleanOrNull
import com.gracefultools.astrid.ui.agents.WorkFromSetting
import com.gracefultools.astrid.ui.agents.CustomAgent
import com.gracefultools.astrid.core.CoreRules
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.core.concernsListPeople
import com.gracefultools.astrid.R
import com.gracefultools.astrid.model.AccessChange
import com.gracefultools.astrid.model.ListAgentOptions
import com.gracefultools.astrid.model.ListDetail
import com.gracefultools.astrid.model.ListInvite
import com.gracefultools.astrid.model.ListRoleChoice
import com.gracefultools.astrid.model.ListSettings
import com.gracefultools.astrid.model.Member
import com.gracefultools.astrid.model.ProjectDeparture
import com.gracefultools.astrid.model.ProjectGoals
import com.gracefultools.astrid.model.ProjectPeople
import com.gracefultools.astrid.model.RosterPerson
import com.gracefultools.astrid.model.TransferAvailability
import com.gracefultools.astrid.model.UserSummary
import com.gracefultools.astrid.ui.common.CoreViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One of the account's own agents, against this list. [workFrom] only while it is on it. */
data class OwnAgent(val agent: CustomAgent, val onList: Boolean, val workFrom: WorkFromSetting?)

/** A board operation that failed, and why — the screen words it. */
data class BoardFailure(val creating: Boolean, val message: String)

/** A change that takes access away, and what it takes, waiting for the reader to agree (ADEV-1586). */
sealed interface PeoplePrompt {
    data class Remove(val person: RosterPerson, val departure: ProjectDeparture) : PeoplePrompt
    data class Leave(val departure: ProjectDeparture) : PeoplePrompt

    /** [loses] is how many people lose the project's lists with its board. */
    data class DisableBoard(val loses: Int) : PeoplePrompt
}

/**
 * iOS ListSettingsModal's tabs. Insights is for everyone who can see the list (saved filters reach
 * this screen too since ADEV-699, so people can be added to them); Admin only for those who may
 * manage it.
 */
enum class ListSettingsTab { FILTERS, MEMBERS, INSIGHTS, ADMIN }

data class ListSettingsState(
    val settings: ListSettings? = null,
    val detail: ListDetail? = null,
    /** iOS ListImagesVisibility (core `features.showListImages`): no image row while hidden. */
    val showListImages: Boolean = true,
    /** Where the list's picture can be drawn from (`listImage`). */
    val imageSource: String? = null,
    val imageUploading: Boolean = false,
    val agentOptions: ListAgentOptions? = null,
    /** The account's own agents that are on this list or may be put on it (ADEV-1383). */
    val ownAgents: List<OwnAgent> = emptyList(),
    val transfer: TransferAvailability? = null,
    val transferring: Boolean = false,
    val boardBusy: Boolean = false,
    /** iOS's inline "Couldn't create board: …" / "Couldn't disable board: …". */
    val boardError: BoardFailure? = null,
    /** The Share List sheet's minted link (`shareList`), and whether minting it failed. */
    val shareLink: String? = null,
    val shareFailed: Boolean = false,
    /** People found for the Add Member sheet (`searchUsers`). */
    val suggestions: List<UserSummary> = emptyList(),
    val searching: Boolean = false,
    val gone: Boolean = false,
    val error: String? = null,
    /** The app's own words for [error], when the refusal is one it knows by name. */
    val errorWords: Int? = null,
    /** The server's `project_members` flag as the core keeps it. Null is off: until the server has said so, a list's people are its own members. */
    val projectPeopleOn: Boolean = false,
    /** Invitations to the whole project nobody has accepted yet, for those who may manage it. */
    val projectInvitations: List<ListInvite> = emptyList(),
    val prompt: PeoplePrompt? = null,
    /** The goals and guardrails being edited (ADEV-184); null unless the list is a project and the core says `canEdit`. */
    val goalsDraft: GoalsDraft? = null,
    /** What the draft was when read or last saved. */
    val goalsLoaded: GoalsDraft? = null,
    val goalsSaving: Boolean = false,
    val goalsSaveFailed: Boolean = false,
) {
    val goalsChanged: Boolean get() = goalsDraft != null && goalsDraft != goalsLoaded

    /** Whether the Members tab is the two groups of a list in a project, instead of the list's own members. */
    val showsProjectPeople: Boolean get() = projectPeopleOn && settings?.roster?.fromProject?.isNotEmpty() == true

    /** Whether adding somebody asks "Only this list" or "The whole project". */
    val canAddToProject: Boolean get() = showsProjectPeople && settings?.roster?.canAddToProject == true

    /** Whether Leave means leaving the project, because that is how the reader is here. */
    val canLeaveProject: Boolean get() = showsProjectPeople && settings?.roster?.leave == "project"

    /** The owner first, as a person: the list's own record, else their member row. */
    val owner: UserSummary?
        get() = detail?.owner ?: settings?.let { s -> s.members.firstOrNull { it.who == s.ownerId }?.user }

    /** Member rows without the owner, who is drawn first (iOS filters the same way). */
    val otherMembers: List<Member>
        get() = settings?.let { s -> s.members.filter { it.who != null && it.who != (s.ownerId ?: detail?.owner?.id) } }.orEmpty()

    /** Invitations nobody has accepted yet — the core's roster leaves out anyone already a member. */
    val pendingInvitations: List<ListInvite>
        get() = detail?.invitations.orEmpty()

    val tabs: List<ListSettingsTab>
        get() = listOf(ListSettingsTab.FILTERS, ListSettingsTab.MEMBERS, ListSettingsTab.INSIGHTS) + if (settings?.canManageList == true) listOf(ListSettingsTab.ADMIN) else emptyList()

    val recentlyCompletedPreset: RecentlyCompletedPreset get() = RecentlyCompletedPreset.forWindow(detail?.recentlyCompletedWindow)

    /** The `since-date` window's date (`yyyy-MM-dd`), when that is the window. */
    val recentlyCompletedSince: String?
        get() = detail?.recentlyCompletedWindow?.takeIf { (it["kind"] as? JsonPrimitive)?.content == "since-date" }
            ?.let { (it["date"] as? JsonPrimitive)?.content }

    /** Whether this account has an agent at all — iOS shows the coding-agent repository only then. */
    val hasAgents: Boolean get() = agentOptions?.agents?.isNotEmpty() == true

    fun isMember(userId: String): Boolean =
        settings?.ownerId == userId || settings?.members?.any { it.who == userId } == true
}

/**
 * The list's settings, members and admin (iOS ListSettingsModal: ListSortFiltersTab,
 * ListMembershipTab, ListAdminTab). What this account may change is the core's answer
 * (`canManageList`, `canManageMembers`, `canDeleteList`, `canLeave`, `canTransferOwnership`) —
 * never a role comparison here (ASTRID.md rule 9). Membership is online-only on purpose (D31): a
 * refusal shows. Destructive actions are confirmed by the screen before they reach here.
 */
class ListSettingsViewModel(
    private val core: Core,
    private val listId: String,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(ListSettingsState())
    val state: StateFlow<ListSettingsState> = _state.asStateFlow()

    private var pendingInfo: Job? = null
    private var pendingName: String? = null
    private var pendingDescription: String? = null
    private var pendingColor: Job? = null
    private var pendingColorValue: String? = null
    private var searchJob: Job? = null

    init {
        load()
        work {
            _state.update { it.copy(showListImages = showListImages()) }
            loadImage()
        }
        // The cache opens the screen; the network corrects it.
        work {
            runCatching { core.run(command("refreshListMembers", "listId" to listId)) }
            read()
            val projectId = _state.value.settings?.projectId
            if (projectId != null && _state.value.canAddToProject) {
                runCatching { core.run(command("refreshProjectMembers", "projectId" to projectId)) }
                readInvitations()
            }
        }
        // Somebody changed the people on another device (ADEV-1641); the core has them by the time it says so.
        work { core.changes.collect { if (it.concernsListPeople(listId)) readPeople() } }
    }

    /** One answer, the core's `listMembers`: settings, roster, description and window (AATD-44). */
    fun load() = work { read() }

    private suspend fun read() {
        val on = projectPeopleOn()
        val answer = runCatching { core.run(command("listMembers", "listId" to listId)) }.getOrNull() ?: return
        runCatching { CoreJson.decodeFromJsonElement(ListSettings.serializer(), answer) }
            .onSuccess { settings ->
                _state.update { it.copy(settings = settings, projectPeopleOn = on) }
                goalsFor(settings.projectId)
            }
        runCatching { CoreJson.decodeFromJsonElement(ListDetail.serializer(), answer) }
            .onSuccess { detail -> _state.update { it.copy(detail = detail) } }
        readInvitations()
    }

    /**
     * Only the people, from the cache: this can come at any moment, and reading the rest again would
     * put back a name being typed. A list the reader has lost with the project closes the screen.
     */
    private suspend fun readPeople() {
        if (_state.value.settings == null) return
        val on = projectPeopleOn()
        val answer = try {
            core.run(command("listMembers", "listId" to listId))
        } catch (failure: CoreFailure) {
            if (failure.kind == FailureKind.NOT_FOUND) _state.update { it.copy(gone = true) }
            return
        }
        val now = runCatching { CoreJson.decodeFromJsonElement(ListSettings.serializer(), answer) }.getOrNull() ?: return
        val detail = runCatching { CoreJson.decodeFromJsonElement(ListDetail.serializer(), answer) }.getOrNull()
        _state.update { state ->
            state.copy(
                projectPeopleOn = on,
                settings = state.settings?.copy(
                    ownerId = now.ownerId, members = now.members, roster = now.roster, canManageMembers = now.canManageMembers,
                    canManageList = now.canManageList, canDeleteList = now.canDeleteList, canLeave = now.canLeave,
                    canTransferOwnership = now.canTransferOwnership,
                ),
                detail = state.detail?.copy(owner = detail?.owner, invitations = detail?.invitations.orEmpty()),
            )
        }
        readInvitations()
    }

    private suspend fun projectPeopleOn(): Boolean = runCatching {
        ((core.run(command("features")) as? JsonObject)?.get("projectMembers") as? JsonPrimitive)?.booleanOrNull == true
    }.getOrDefault(false)

    /** The project's pending invitations as the core last read them. */
    private suspend fun readInvitations() {
        val projectId = _state.value.settings?.projectId
        val invitations = if (projectId == null || !_state.value.canAddToProject) emptyList() else runCatching {
            CoreJson.decodeFromJsonElement(ProjectPeople.serializer(), core.run(command("projectMembers", "projectId" to projectId))).invitations
        }.getOrDefault(emptyList())
        _state.update { it.copy(projectInvitations = invitations) }
    }

    private var goalsProjectId: String? = null

    /** Read the project's goals once per project (ADEV-184); a list that stops being a project drops the editor. */
    private fun goalsFor(projectId: String?) {
        if (projectId == goalsProjectId) return
        goalsProjectId = projectId
        if (projectId == null) {
            _state.update { it.copy(goalsDraft = null, goalsLoaded = null, goalsSaveFailed = false) }
            return
        }
        work {
            val goals = runCatching { CoreJson.decodeFromJsonElement(ProjectGoals.serializer(), core.run(command("getProjectGoals", "projectId" to projectId))) }.getOrNull()
            if (goalsProjectId != projectId) return@work
            // Only whoever the core says may edit them gets the editor (`canEdit`, never a role check here).
            val draft = goals?.takeIf { it.canEdit }?.let(GoalsDraft::of)
            _state.update { it.copy(goalsDraft = draft, goalsLoaded = draft) }
        }
    }

    fun editGoals(draft: GoalsDraft) = _state.update { it.copy(goalsDraft = draft, goalsSaveFailed = false) }

    /**
     * Replace the project's goals and guardrails with the draft (`setProjectGoals`, the whole value).
     * The core sends it at once and journals it only when offline; the server's echo, with the ids
     * it assigned, becomes the new draft. A refusal says so and keeps the edit, as iOS does.
     */
    fun saveGoals() = work {
        val projectId = goalsProjectId ?: return@work
        val draft = _state.value.goalsDraft ?: return@work
        _state.update { it.copy(goalsSaving = true, goalsSaveFailed = false) }
        try {
            val answer = core.run(command("setProjectGoals", "projectId" to projectId, "goals" to draft.goalsWire(), "guardrails" to draft.guardrailsWire()))
            val echo = runCatching { CoreJson.decodeFromJsonElement(ProjectGoals.serializer(), answer) }
                .getOrNull()?.takeIf { it.canEdit }?.let(GoalsDraft::of) ?: draft
            _state.update { it.copy(goalsSaving = false, goalsDraft = echo, goalsLoaded = echo) }
        } catch (failure: CoreFailure) {
            if (failure.isStillPending) _state.update { it.copy(goalsSaving = false, goalsLoaded = draft) }
            else _state.update { it.copy(goalsSaving = false, goalsSaveFailed = true) }
        }
    }

    /** The Admin tab's network-backed choices: the coding-agent options. Best effort. */
    fun loadAgentOptions() = work {
        runCatching { CoreJson.decodeFromJsonElement(ListAgentOptions.serializer(), core.run(command("listAgentOptions", "listId" to listId))) }
            .onSuccess { options -> _state.update { it.copy(agentOptions = options) } }
    }

    /**
     * The owner's Transfer control asks the server who it may go to — only when the core says this
     * account is the owner, since the endpoint refuses everybody else (iOS ListMembershipTab).
     */
    fun loadTransfer() = work {
        if (_state.value.settings?.canTransferOwnership != true) return@work
        runCatching { CoreJson.decodeFromJsonElement(TransferAvailability.serializer(), core.run(command("eligibleNewOwners", "listId" to listId))) }
            .onSuccess { transfer -> _state.update { it.copy(transfer = transfer) } }
            .onFailure { _state.update { it.copy(transfer = TransferAvailability("unavailable")) } }
    }

    // ---- Filters tab (the Favorite toggle until the lead's filters land) ----

    fun setFavorite(favorite: Boolean) = act { core.run(command("setListFavorite", "listId" to listId, "favorite" to favorite)) }

    // ---- Admin: List Information (saved as typed, debounced) ----

    fun editName(name: String) {
        pendingName = name
        scheduleInfo()
    }

    fun editDescription(description: String) {
        pendingDescription = description
        scheduleInfo()
    }

    /** Send whatever is still waiting on the debounce — the screen calls this as it closes. */
    fun flushEdits() {
        if (pendingInfo?.isActive == true) {
            pendingInfo?.cancel()
            saveInfo()
        }
        if (pendingColor?.isActive == true) {
            pendingColor?.cancel()
            pendingColorValue?.let { saveColor(it) }
        }
    }

    private fun scheduleInfo() {
        pendingInfo?.cancel()
        pendingInfo = work {
            delay(INFO_DEBOUNCE_MS)
            saveInfo()
        }
    }

    private fun saveInfo() {
        val changes = mutableMapOf<String, Any?>()
        pendingName?.trim()?.let { name ->
            if (name.isNotEmpty() && name != _state.value.settings?.name) changes["name"] = name
        }
        pendingDescription?.let { description ->
            if (description != _state.value.detail?.description.orEmpty()) changes["description"] = description
        }
        pendingName = null
        pendingDescription = null
        if (changes.isNotEmpty()) change(changes)
    }

    // ---- Admin: List Appearance ----

    /** A palette swatch: sent at once, unless it is the colour the list already has. */
    fun pickColor(color: String) {
        pendingColor?.cancel()
        saveColor(color)
    }

    /** iOS's custom ColorPicker fires on every drag step, so it saves once the drag settles (400ms). */
    fun pickCustomColor(color: String) {
        pendingColorValue = color
        pendingColor?.cancel()
        pendingColor = work {
            delay(CUSTOM_COLOR_DEBOUNCE_MS)
            saveColor(color)
        }
    }

    private fun saveColor(color: String) {
        if (color.equals(_state.value.settings?.color, ignoreCase = true)) return
        change(mapOf("color" to color.lowercase()))
    }

    /** A picture chosen with the photo picker, already copied to [path] in app storage. */
    fun setImage(path: String) = work {
        _state.update { it.copy(imageUploading = true) }
        try {
            core.run(command("setListImage", "listId" to listId, "path" to path))
            loadImage()
            load()
        } catch (failure: CoreFailure) {
            refused(failure)
        } finally {
            _state.update { it.copy(imageUploading = false) }
        }
    }

    // ---- Admin: Default Task Settings (each choice through updateList's default* fields) ----

    fun setDefaultPriority(priority: Int) = change(mapOf("defaultPriority" to priority))

    /** null = Task Creator, `"unassigned"` = Unassigned, else a member's id. */
    fun setDefaultAssignee(assigneeId: String?) = change(mapOf("defaultAssigneeId" to assigneeId))

    /** `none`, `today`, `tomorrow`, `next_week`, `next_month`. */
    fun setDefaultDueDate(dueDate: String) = change(mapOf("defaultDueDate" to dueDate))

    /** null = All day, else `HH:mm`. */
    fun setDefaultDueTime(dueTime: String?) = change(mapOf("defaultDueTime" to dueTime))

    /** `never`, `daily`, `weekly`, `monthly`. */
    fun setDefaultRepeating(repeating: String) = change(mapOf("defaultRepeating" to repeating))

    // ---- Admin: AI coding agent ----

    fun setGithubRepository(fullName: String?) = change(mapOf("githubRepositoryId" to fullName))

    // ---- Admin: Project board ----

    fun createBoard() = board(creating = true) {
        core.run(command("createBoardForList", "listId" to listId))
    }

    /** Ask first: the board goes with its project, and people here only through that lose its lists. */
    fun askDisableBoard() {
        val projectId = _state.value.settings?.projectId ?: return
        if (!_state.value.projectPeopleOn) {
            _state.update { it.copy(prompt = PeoplePrompt.DisableBoard(0)) }
            return
        }
        ask {
            val change = CoreJson.decodeFromJsonElement(AccessChange.serializer(), core.run(command("previewProjectDeletion", "projectId" to projectId)))
            PeoplePrompt.DisableBoard(change.loses.size)
        }
    }

    /** Only after "Disable board?" has been confirmed. */
    fun disableBoard() {
        val projectId = _state.value.settings?.projectId ?: return
        board(creating = false) { core.run(command("deleteProject", "projectId" to projectId)) }
    }

    private fun board(creating: Boolean, block: suspend () -> Unit) = work {
        _state.update { it.copy(boardBusy = true, boardError = null) }
        try {
            block()
            load()
            _state.update { it.copy(boardBusy = false) }
        } catch (failure: CoreFailure) {
            _state.update { it.copy(boardBusy = false, boardError = BoardFailure(creating, failure.message.orEmpty())) }
        }
    }

    // ---- Admin: Advanced — recently completed window ----

    /** A preset; [sinceDate] (`yyyy-MM-dd`) for "Since a specific date…". */
    fun setRecentlyCompleted(preset: RecentlyCompletedPreset, sinceDate: String? = null) {
        val window: JsonObject? = when (preset) {
            RecentlyCompletedPreset.SINCE_SPECIFIC_DATE -> buildJsonObject {
                put("kind", "since-date"); put("date", sinceDate ?: java.time.LocalDate.now().toString())
            }
            else -> preset.window
        }
        change(mapOf("recentlyCompletedWindow" to window))
    }

    // ---- Danger Zone ----

    /** Only after the "Delete list" alert has been confirmed. */
    fun delete() = act(goneAfter = true) { core.run(command("deleteList", "listId" to listId)) }

    // ---- Members ----

    /** iOS's single privacy button: Make Public, or Make Private — which sets SHARED. */
    fun togglePublic() {
        val isPublic = _state.value.settings?.privacy.equals("PUBLIC", ignoreCase = true)
        change(mapOf("privacy" to if (isPublic) "SHARED" else "PUBLIC"))
    }

    fun invite(email: String, role: String = "member", wholeProject: Boolean = false) {
        val trimmed = email.trim()
        if (!trimmed.contains('@')) return
        if (wholeProject) {
            return changeProject { core.run(command("inviteToProject", "projectId" to it, "email" to trimmed, "role" to role)) }
        }
        act { core.run(command("inviteToList", "listId" to listId, "email" to trimmed, "role" to role)) }
    }

    fun setRole(userId: String, role: String) = act { core.run(command("setMemberRole", "listId" to listId, "userId" to userId, "role" to role)) }
    fun remove(userId: String) = act { core.run(command("removeMember", "listId" to listId, "userId" to userId)) }
    fun cancelInvitation(email: String) = act { core.run(command("cancelInvitation", "listId" to listId, "email" to email)) }

    // ---- Members: the people in the list's project (ADEV-1586) ----

    fun setProjectRole(userId: String, role: String) =
        changeProject { core.run(command("setProjectMemberRole", "projectId" to it, "userId" to userId, "role" to role)) }

    /**
     * Give somebody a role on this list. The core names the seat it takes; a project member set back
     * to member needs none, so theirs is taken away.
     */
    fun chooseListRole(userId: String, choice: ListRoleChoice) {
        if (choice.seat == null) remove(userId) else setRole(userId, choice.seat)
    }

    fun setProjectInvitationRole(id: String, role: String) =
        changeProject { core.run(command("setProjectInvitationRole", "projectId" to it, "invitationId" to id, "role" to role)) }

    fun cancelProjectInvitation(id: String) =
        changeProject { core.run(command("cancelProjectInvitation", "projectId" to it, "invitationId" to id)) }

    fun askRemoveFromProject(person: RosterPerson) {
        val projectId = _state.value.settings?.projectId ?: return
        ask { PeoplePrompt.Remove(person, departure(core.run(command("previewProjectDeparture", "projectId" to projectId, "userId" to person.userId)))) }
    }

    fun askLeaveProject() {
        val projectId = _state.value.settings?.projectId ?: return
        ask { PeoplePrompt.Leave(departure(core.run(command("previewProjectDeparture", "projectId" to projectId)))) }
    }

    fun dismissPrompt() = _state.update { it.copy(prompt = null) }

    /** Only after the lists they lose and keep have been shown. */
    fun removeFromProject(userId: String, alsoFromLists: Boolean) =
        changeProject { core.run(command("removeProjectMember", "projectId" to it, "userId" to userId, "alsoFromLists" to alsoFromLists)) }

    /** Only after "Leave project" has been confirmed. The list may be gone with it, so the screen closes. */
    fun leaveProject() = changeProject(goneAfter = true) { core.run(command("leaveProject", "projectId" to it)) }

    private fun departure(answer: JsonElement) = CoreJson.decodeFromJsonElement(ProjectDeparture.serializer(), answer)

    /** Show what a change takes away. One whose effect cannot be read is not offered. */
    private fun ask(preview: suspend () -> PeoplePrompt) {
        work {
            try {
                val prompt = preview()
                _state.update { it.copy(prompt = prompt) }
            } catch (failure: CoreFailure) {
                refused(failure)
            }
        }
    }

    /**
     * Send one change to the project's people. The core never journals these, so offline is a failure
     * here and not "waiting to send". Everybody is read again after a refusal too: it usually means
     * somebody else changed the people first.
     */
    private fun changeProject(goneAfter: Boolean = false, block: suspend (projectId: String) -> Unit) {
        val projectId = _state.value.settings?.projectId ?: return
        work {
            try {
                block(projectId)
                if (goneAfter) {
                    _state.update { it.copy(gone = true) }
                    return@work
                }
            } catch (failure: CoreFailure) {
                refused(failure)
                if (failure.isStillPending) return@work
            }
            runCatching { core.run(command("refreshListMembers", "listId" to listId)) }
            read()
        }
    }

    /** The Add Member sheet's suggestions: people the server knows, as you type (from 2 characters). */
    fun search(query: String) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _state.update { it.copy(suggestions = emptyList(), searching = false) }
            return
        }
        searchJob = work {
            delay(SEARCH_DEBOUNCE_MS)
            _state.update { it.copy(searching = true) }
            val found = runCatching {
                CoreJson.decodeFromJsonElement(
                    ListSerializer(UserSummary.serializer()),
                    core.run(command("searchUsers", "query" to trimmed, "listIds" to listOf(listId))) as? JsonArray ?: JsonArray(emptyList()),
                )
            }.getOrDefault(emptyList())
            val s = _state.value
            val taken = buildSet {
                s.settings?.members?.forEach { m -> (m.user?.email ?: m.email)?.let { add(it.lowercase()) } }
                s.owner?.email?.let { add(it.lowercase()) }
                if (s.showsProjectPeople) s.settings?.roster?.fromProject?.forEach { p -> p.user?.email?.let { add(it.lowercase()) } }
                s.pendingInvitations.forEach { add(it.email.lowercase()) }
            }
            _state.update { it.copy(suggestions = found.filter { u -> !u.email.isNullOrBlank() && u.email.lowercase() !in taken }, searching = false) }
        }
    }

    fun clearSuggestions() {
        searchJob?.cancel()
        _state.update { it.copy(suggestions = emptyList(), searching = false) }
    }

    // ---- Members: Share List ----

    /** Mint a share link for the list, as iOS's ShareTargetView does. Online-only. */
    fun requestShareLink() = work {
        _state.update { it.copy(shareLink = null, shareFailed = false) }
        try {
            val url = ((core.run(command("shareList", "listId" to listId)) as? JsonObject)?.get("url") as? JsonPrimitive)?.content
            _state.update { it.copy(shareLink = url, shareFailed = url == null) }
        } catch (failure: CoreFailure) {
            _state.update { it.copy(shareFailed = true) }
        }
    }

    // ---- Members: AI agents ----

    /**
     * The account's own agents (ADEV-1383). Whether one may be added is the core's `mayAddAgent`:
     * anybody who can edit the list may add their own, an admin or not. One already here stays
     * shown, to be taken off. Best effort: a server without personal agents answers none.
     */
    fun loadOwnAgents() = work { readOwnAgents() }

    private suspend fun readOwnAgents() {
        val mine = runCatching {
            CoreJson.decodeFromJsonElement(ListSerializer(CustomAgent.serializer()), core.run(command("customAgents")))
        }.getOrNull() ?: return
        val settings = _state.value.settings ?: return
        val shown = runCatching {
            mine.mapNotNull { agent ->
                val here = agent.lists.firstOrNull { it.id == listId }
                val onList = here != null || _state.value.isMember(agent.id)
                if (!onList && !mayAdd(agent, settings)) return@mapNotNull null
                val setting = if (!onList) null
                else CoreJson.decodeFromJsonElement(WorkFromSetting.serializer(), CoreRules.ask(command("personalAgentWorkFrom", "chosen" to here?.workFrom)))
                OwnAgent(agent, onList, setting)
            }
        }.getOrDefault(emptyList())
        _state.update { it.copy(ownAgents = shown) }
    }

    private fun mayAdd(agent: CustomAgent, settings: ListSettings): Boolean {
        val me = settings.currentUserId ?: return false
        val list = mapOf(
            "ownerId" to settings.ownerId.orEmpty(), "privacy" to (settings.privacy ?: "PRIVATE"),
            "listMembers" to settings.members.filter { it.who != null && !it.isPending && !it.isInvitation }.map { mapOf("userId" to it.who, "role" to it.role) },
        )
        // `customAgents` answers the account's own, so the owner is whoever asked.
        val answer = CoreRules.ask(command("mayAddAgent", "agent" to mapOf("id" to agent.id, "ownerId" to me), "list" to list, "actorId" to me))
        return ((answer as? JsonObject)?.get("allowed") as? JsonPrimitive)?.booleanOrNull == true
    }

    fun addOwnAgent(agent: CustomAgent) = act { core.run(command("inviteToList", "listId" to listId, "email" to agent.email, "role" to "member")); readOwnAgents() }
    fun removeOwnAgent(agent: CustomAgent) = act { core.run(command("removeMember", "listId" to listId, "userId" to agent.id)); readOwnAgents() }

    /** "Who can give it work", for this list alone: `onlyMe` or `everyoneOnList`. */
    fun setWorkFrom(agent: CustomAgent, workFrom: String) = act {
        core.run(command("updateCustomAgent", "agentId" to agent.id, "workFrom" to mapOf(listId to workFrom)))
        readOwnAgents()
    }

    fun addAgent(email: String) = invite(email, "member")
    fun removeAgent(userId: String) = remove(userId)

    // ---- Leaving ----

    /** Only after "Leave List" has been confirmed. */
    fun leave() = act(goneAfter = true) { core.run(command("leaveList", "listId" to listId)) }

    /** Only after the Transfer ownership confirmation: hands the list over and leaves, in one call. */
    fun transferOwnership(newOwnerId: String) {
        if (newOwnerId.isBlank()) return
        _state.update { it.copy(transferring = true) }
        act(goneAfter = true) {
            try {
                core.run(command("transferListOwnership", "listId" to listId, "newOwnerId" to newOwnerId))
            } finally {
                _state.update { it.copy(transferring = false) }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null, errorWords = null) }

    private fun refused(failure: CoreFailure) = _state.update { it.copy(error = failure.message, errorWords = REFUSALS[failure.code]) }

    private fun change(changes: Map<String, Any?>) = act { core.run(command("updateList", "listId" to listId, "changes" to changes)) }

    private suspend fun showListImages(): Boolean = runCatching {
        ((core.run(command("features")) as? JsonObject)?.get("showListImages") as? JsonPrimitive)?.content != "false"
    }.getOrDefault(true)

    private suspend fun loadImage() {
        val source = runCatching { ((core.run(command("listImage", "listId" to listId)) as? JsonObject)?.get("source") as? JsonPrimitive)?.content }.getOrNull()
        _state.update { it.copy(imageSource = source) }
    }

    private fun act(goneAfter: Boolean = false, block: suspend () -> Unit) = work {
        try {
            block()
            if (goneAfter) _state.update { it.copy(gone = true) } else load()
        } catch (failure: CoreFailure) {
            if (failure.isStillPending) {
                if (goneAfter) _state.update { it.copy(gone = true) } else load()
            } else {
                refused(failure)
            }
        }
    }

    companion object {
        const val INFO_DEBOUNCE_MS = 500L
        const val CUSTOM_COLOR_DEBOUNCE_MS = 400L
        const val SEARCH_DEBOUNCE_MS = 300L

        /** The core's words for the server's refusals about a project's people (`astrid_rules::project_people`). */
        private val REFUSALS = mapOf(
            "PROJECT_MEMBERS_FORBIDDEN" to R.string.project_people_refused_forbidden,
            "PROJECT_OWNER_FIXED" to R.string.project_people_refused_owner_fixed,
            "AGENTS_JOIN_LISTS" to R.string.project_people_refused_agent,
            "PROJECT_MEMBERS_ON_GITHUB" to R.string.project_people_refused_on_github,
            "PROJECT_IS_GOALS_ONLY" to R.string.project_people_refused_goals_only,
            "MEMBER_VIA_PROJECT" to R.string.project_people_here_through_project,
        )
    }
}
