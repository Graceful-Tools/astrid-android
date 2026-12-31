package com.gracefultools.astrid.model

import kotlinx.serialization.Serializable

/**
 * `listMembers.roster` (ADEV-1586): everybody on a list, once each. Those here through its project,
 * then those only on this list. The groups, the roles and what the reader may do are the core's.
 */
@Serializable
data class ListRoster(
    /** Null when the server did not tell a guest what the project is called. */
    val projectName: String? = null,
    val fromProject: List<RosterPerson> = emptyList(),
    val onlyOnList: List<RosterPerson> = emptyList(),
    val canAddToList: Boolean = false,
    val canAddToProject: Boolean = false,
    /** What Leave means for the reader: `list`, `project`, or null for neither. */
    val leave: String? = null,
)

/** One person on a list, and what the reader may do to them. */
@Serializable
data class RosterPerson(
    val userId: String = "",
    /** What they can do on this list: the higher of the two below. */
    val role: String? = null,
    val projectRole: String? = null,
    /** The role of their own seat on this list, when they have one. */
    val listRole: String? = null,
    /** Their own seat gives them more than the project does. */
    val adminOnList: Boolean = false,
    val listRoleChoices: List<ListRoleChoice> = emptyList(),
    /** Never for somebody here through the project: they are taken out of that instead. */
    val canRemove: Boolean = false,
    val projectRoleChoices: List<String> = emptyList(),
    val canRemoveFromProject: Boolean = false,
    /** Without an address where the reader may not see it. */
    val user: UserSummary? = null,
    val initials: String = "",
) {
    /** Empty for somebody with no name whose address the reader may not see: an id is not a name. */
    val display: String get() = user?.display?.takeIf { it != userId }.orEmpty()

    /** The project's role in the project's group, except that this list's owner is its owner. */
    val shownRole: String? get() = if (listRole == "owner") listRole else projectRole ?: role

    val hasOptions: Boolean get() = canRemove || canRemoveFromProject || projectRoleChoices.isNotEmpty() || listRoleChoices.isNotEmpty()
}

/** A role somebody can be given on one list, and the seat that gives it; null for no seat. */
@Serializable
data class ListRoleChoice(val role: String = "", val seat: String? = null)

/** `projectMembers`, as far as this app draws it. [invitations] is empty for a reader who may not manage. */
@Serializable
data class ProjectPeople(val invitations: List<ListInvite> = emptyList())

/** `previewProjectDeparture`: what somebody going out of a project loses and keeps. */
@Serializable
data class ProjectDeparture(
    val loses: List<DepartureList> = emptyList(),
    val stillOnLists: List<DepartureList> = emptyList(),
    /** Of those, the ones "Remove from those too" covers. */
    val alsoRemovable: List<DepartureList> = emptyList(),
    val notRemovable: List<DepartureList> = emptyList(),
)

@Serializable
data class DepartureList(val id: String = "", val name: String = "")

/** `previewProjectDeletion`: the people who lose the project's lists with it. */
@Serializable
data class AccessChange(val loses: List<AccessPerson> = emptyList())

@Serializable
data class AccessPerson(val userId: String = "")
