package com.gracefultools.astrid.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.CoreRules
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.model.ListSummary
import com.gracefultools.astrid.model.RowWindow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The core's id for My Tasks (astrid_rules::filters::my_tasks::VIRTUAL_ID). */
const val MY_TASKS_ID = "virtual:my-tasks"

/**
 * What an empty list, project or search says: the core's `emptyState` rule (ADEV-945), whose keys are
 * the `core_empty_*` strings. `filtered` means there are tasks here and a filter or a search hides
 * every one (ADEV-1521), not that a filter is on.
 */
object EmptyWords {
    @Composable
    fun list(list: ListSummary?, isMyTasks: Boolean, featured: Boolean, canAdd: Boolean, filtered: Boolean): String = say(
        command(
            "emptyState", "surface" to "list", "system" to if (isMyTasks) "myTasks" else system(list?.virtualListType),
            "public" to (list?.privacy == "PUBLIC"), "memberCount" to (list?.memberCount ?: 0), "featured" to featured,
            "listName" to list?.name?.ifBlank { null }, "canAdd" to canAdd, "filtered" to filtered,
        ),
    )

    @Composable
    fun project(listCount: Int, canAdd: Boolean, filtered: Boolean): String =
        say(command("emptyState", "surface" to "project", "listCount" to listCount, "canAdd" to canAdd, "filtered" to filtered))

    /** A search that found nothing: no list at all, and nowhere to add. */
    @Composable
    fun search(): String = say(command("emptyState", "surface" to "list", "canAdd" to false, "filtered" to true))

    /** A default list's stored type, as the rule names it. */
    private fun system(virtualListType: String?): String? = when (virtualListType) {
        "today" -> "today"
        "my-tasks" -> "myTasks"
        "assigned" -> "assigned"
        "not-in-list" -> "notInList"
        else -> null
    }

    @Composable
    private fun say(question: JsonObject): String {
        val answer = remember(question) { CoreRules.ask(question) as? JsonObject }
        val key = (answer?.get("messageKey") as? JsonPrimitive)?.contentOrNull ?: "empty.default_no_name"
        val name = (answer?.get("listName") as? JsonPrimitive)?.contentOrNull
        return if (name == null) coreLabel(key) else coreLabel(key, name)
    }
}

/**
 * Whether [listId], which drew no rows, has tasks once nothing narrows it (ADEV-1521): the same
 * `rowsForList` over the list with no filters of its own. Those win over the cache for this answer
 * only, so nothing is saved, and what an unfiltered list shows stays the core's to say. No answer is no.
 */
suspend fun Core.hidesTasks(listId: String): Boolean = runCatching {
    val isMyTasks = listId == MY_TASKS_ID
    val answer = run(
        command(
            "rowsForList", "listId" to listId, "limit" to 0, "idsOnly" to true,
            "list" to (if (isMyTasks) null else mapOf("id" to listId)),
            "myTasks" to (if (isMyTasks) emptyMap<String, Any?>() else null),
        ),
    )
    CoreJson.decodeFromJsonElement(RowWindow.serializer(), answer).total > 0
}.getOrDefault(false)

/** Whether this person may add a task to [listId]: the core's `canAddTasks` (ADEV-1537). No answer is yes, as the list screen has it. */
suspend fun Core.mayAddTo(listId: String): Boolean = runCatching {
    val answer = run(command("rowsForList", "listId" to listId, "limit" to 0, "idsOnly" to true))
    CoreJson.decodeFromJsonElement(RowWindow.serializer(), answer).canAddTasks
}.getOrDefault(true)
