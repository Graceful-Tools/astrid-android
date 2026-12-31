package com.gracefultools.astrid.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The words astrid-core says when its cache moves — `astrid_core::realtime::Change::to_json`, all of
 * them. Screens ask the questions below instead of spelling kinds: they spelled `outbox`,
 * `taskDeleted` and `comment`, which the core never sends, and missed `delivered`, so a sent task
 * kept saying "Waiting to send" for up to a minute (AATD-30).
 */
object ChangeKind {
    const val TASK = "task"
    const val LIST = "list"
    const val COMMENTS = "comments"
    const val CHAT = "chat"
    const val AGENT_TYPING = "agentTyping"
    /** What the person's own computer is doing in a channel moved (ADEV-1287): ask `chatComputer`. */
    const val CHAT_COMPUTER = "chatComputer"
    const val SETTINGS = "settings"
    const val REMINDERS_DUE = "remindersDue"
    const val NEEDS_SYNC = "needsSync"
    const val SYNCED = "synced"
    const val DELIVERED = "delivered"
    const val NOTIFICATIONS = "notifications"
    const val STREAM = "stream"
    /** A project's goals and guardrails moved in the cache (ADEV-187); `id` is the project. */
    const val PROJECT_GOALS = "projectGoals"
    /**
     * A background pass or the live stream was refused (ADEV-1336). Not proof the session is over:
     * ask the server, and only its answer sends anybody to sign in.
     */
    const val SESSION_REFUSED = "sessionRefused"

    val ALL = setOf(TASK, LIST, COMMENTS, CHAT, AGENT_TYPING, CHAT_COMPUTER, SETTINGS, REMINDERS_DUE, NEEDS_SYNC, SYNCED, DELIVERED, NOTIFICATIONS, STREAM, PROJECT_GOALS, SESSION_REFUSED)
}

private fun CoreChange.string(key: String) = (raw[key] as? JsonPrimitive)?.contentOrNull
private fun CoreChange.ids(key: String) = (raw[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
private val CoreChange.undescribed get() = (raw["undescribed"] as? JsonPrimitive)?.contentOrNull == "true"

/** Any task's rows may have moved: a list, a board, search, the reminder alarm. */
val CoreChange.movesTasks: Boolean
    get() = kind == ChangeKind.TASK || kind == ChangeKind.SYNCED || kind == ChangeKind.DELIVERED

/** Lists or their counts may have moved: the sidebar. A task's change moves a count. */
val CoreChange.movesLists: Boolean
    get() = movesTasks || kind == ChangeKind.LIST

/**
 * The rows of list [listId] may have moved: a list screen or a board re-reads only then (AATD-113).
 * A `task` change names the lists the task is in and any it just left (astrid-core b83f179), so one
 * in a list nobody is drawing costs nothing. Two guards, both from the core's contract:
 * - an **empty** (or absent) `listIds` means "could not say", which is refresh — never "no list";
 * - a [virtual] list (My Tasks, Today) is assembled across the account and is in no task's
 *   `listIds`, so membership alone would freeze the view the app opens on.
 */
fun CoreChange.touchesList(listId: String, virtual: Boolean): Boolean = when (kind) {
    ChangeKind.TASK -> virtual || ids("listIds").let { it.isEmpty() || listId in it }
    else -> movesTasks
}

/** This task, or its comments, may have moved. */
fun CoreChange.concernsTask(id: String): Boolean = when (kind) {
    ChangeKind.SYNCED -> true
    ChangeKind.TASK -> string("id") == id
    ChangeKind.COMMENTS -> string("taskId") == id
    ChangeKind.DELIVERED -> undescribed || id in ids("taskIds") || id in ids("commentTaskIds")
    else -> false
}

/** A chat channel may have moved; [channelId] null means "any". */
fun CoreChange.concernsChat(channelId: String? = null): Boolean = when (kind) {
    ChangeKind.SYNCED -> true
    ChangeKind.CHAT -> channelId == null || string("channelId") == channelId
    ChangeKind.DELIVERED -> undescribed || (if (channelId == null) ids("channelIds").isNotEmpty() else channelId in ids("channelIds"))
    else -> false
}

/**
 * What the person's own computer is doing in channel [channelId] may have moved (ADEV-1287): the
 * server said so, or the live stream dropped or came back and an event may have been missed.
 */
fun CoreChange.concernsChatComputer(channelId: String): Boolean = when (kind) {
    ChangeKind.CHAT_COMPUTER -> string("channelId") == channelId
    ChangeKind.STREAM, ChangeKind.SYNCED -> true
    else -> false
}

/** Project [projectId]'s goals and guardrails moved (ADEV-184). */
fun CoreChange.concernsProjectGoals(projectId: String): Boolean = kind == ChangeKind.PROJECT_GOALS && string("id") == projectId

/**
 * Who is on list [listId], or what they may do, may have moved (ADEV-1641). A change to a project's
 * people is a `synced` naming its lists, or naming none when the reader was taken out of it; for
 * somebody on one list only it is that `list`.
 */
fun CoreChange.concernsListPeople(listId: String): Boolean = when (kind) {
    ChangeKind.SYNCED -> ids("listIds").let { it.isEmpty() || listId in it }
    ChangeKind.LIST -> string("id").let { it == null || it == listId }
    else -> false
}

/** The Outbox's counts moved. */
val CoreChange.movesOutbox: Boolean get() = kind == ChangeKind.DELIVERED

/** Account settings moved. */
val CoreChange.movesSettings: Boolean get() = kind == ChangeKind.SETTINGS

/** `agentTyping`: an agent started (`active`) or stopped thinking about a task or in a channel. */
data class AgentTyping(val channelId: String?, val taskId: String?, val agentName: String?, val active: Boolean)

/** This change as an agent's typing, or null when it is something else. */
val CoreChange.agentTyping: AgentTyping?
    get() = if (kind != ChangeKind.AGENT_TYPING) null else AgentTyping(
        channelId = string("channelId"),
        taskId = string("taskId"),
        agentName = string("agentName")?.takeIf { it.isNotBlank() },
        active = string("active") == "true",
    )
