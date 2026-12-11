package com.gracefultools.astrid.ui.common

import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.CoreRules
import com.gracefultools.astrid.core.command
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** The core's selection (`astrid_rules::selection::Selection`): task ids, by id, with its two ends. */
@Serializable
data class TaskSelectionState(val ids: List<String> = emptyList(), val anchor: String? = null, val focus: String? = null)

/** One reason some tasks were skipped, and how many: `cannotEdit`, `needsWaitCondition`, `notFound`, or `failed`. */
@Serializable
data class SelectionReason(val reason: String, val count: Int)

/** The data for the one line that says what an action skipped. The wording is the shell's. */
@Serializable
data class SelectionNotice(val skipped: Int, val reasons: List<SelectionReason> = emptyList())

@Serializable
private data class SelectionAnswer(
    val applied: List<String> = emptyList(),
    val failed: List<JsonElement> = emptyList(),
    val notice: SelectionNotice? = null,
)

/** The `applySelection` actions the shell offers: the existing single-task actions (core `SelectionAction`). */
object SelectionActions {
    val COMPLETE: Map<String, Any?> = mapOf("kind" to "complete")
    val DELETE: Map<String, Any?> = mapOf("kind" to "delete")
    fun priority(priority: Int): Map<String, Any?> = mapOf("kind" to "setPriority", "priority" to priority)
    fun moveToColumn(columnId: String, waiting: Boolean): Map<String, Any?> =
        mapOf("kind" to "moveToColumn", "columnId" to columnId, "waiting" to waiting)
}

/**
 * Bulk edit by extending the selection (ADEV-696). Not a mode and no toolbar: one task's selection
 * grows to several, and the surfaces that act on one task act on all of them. Every gesture asks the
 * core's `selection` rule; acting is the core's `applySelection`, one single-task write per task.
 *
 * Touch is Jon's Decision A (2026-12-10): a long-press that holds still starts selecting with that
 * task, and a tap then adds or removes; a long-press that moves still drags.
 */
class TaskSelection(
    private val core: Core,
    private val rules: (JsonObject) -> JsonElement = CoreRules::ask,
) {
    private val _state = MutableStateFlow(TaskSelectionState())
    val state: StateFlow<TaskSelectionState> = _state.asStateFlow()

    private val _touch = MutableStateFlow(false)
    /** A held-still long-press started selecting: a tap now adds or removes instead of opening. */
    val touch: StateFlow<Boolean> = _touch.asStateFlow()

    private val _notice = MutableStateFlow<SelectionNotice?>(null)
    val notice: StateFlow<SelectionNotice?> = _notice.asStateFlow()

    /** Whether the selection is more than the one task a click opens: rows then show it. */
    val isMulti: Boolean get() = isMulti(_state.value, _touch.value)

    /**
     * A tap or click on a task. Shift extends, Ctrl toggles, and while touch selecting a tap toggles;
     * answers true when the selection took the tap. Otherwise the selection is that one task and the
     * caller opens it, as before.
     */
    fun tap(id: String, displayed: List<String>, shift: Boolean = false, ctrl: Boolean = false, visible: List<String>? = null): Boolean {
        when {
            shift -> gesture(mapOf("kind" to "extend", "id" to id), displayed, visible)
            ctrl || _touch.value -> toggle(id, displayed, visible)
            else -> {
                gesture(mapOf("kind" to "click", "id" to id), displayed, visible)
                return false
            }
        }
        return true
    }

    /** A long-press that did not move: start (or keep) touch selecting, with this task in it. */
    fun holdStill(id: String, displayed: List<String>, visible: List<String>? = null) {
        val current = _state.value
        when {
            (_touch.value || current.ids.size > 1) && id !in current.ids -> toggle(id, displayed, visible)
            _touch.value || current.ids.size > 1 -> Unit
            else -> gesture(mapOf("kind" to "click", "id" to id), displayed, visible)
        }
        _touch.value = _state.value.ids.isNotEmpty()
    }

    /** Shift+arrow: extend to the neighbour of the focus. */
    fun step(down: Boolean, displayed: List<String>) =
        gesture(mapOf("kind" to "step", "direction" to if (down) "down" else "up"), displayed, null)

    /** Escape (and Back while touch selecting): back to the focused task alone. */
    fun clear() {
        gesture(mapOf("kind" to "clear"), emptyList(), null)
        _touch.value = false
    }

    /** The view changed: drop the tasks that are no longer shown. */
    fun refresh(visible: List<String>) {
        if (_state.value.ids.isEmpty()) return
        gesture(mapOf("kind" to "refresh"), visible, null)
        if (_state.value.ids.isEmpty()) _touch.value = false
    }

    /** What an action started on `id` reaches: the whole selection when `id` is in it, else `id` alone. */
    fun targetsFor(id: String): List<String> = _state.value.ids.takeIf { isMulti && id in it } ?: listOf(id)

    /** Do `action` to every task in `ids`. Skipped and failed tasks become the one notice line. */
    suspend fun apply(ids: List<String>, action: Map<String, Any?>) {
        val answer = try {
            core.run(command("applySelection", "taskIds" to ids, "action" to action))
        } catch (failure: com.gracefultools.astrid.core.CoreFailure) {
            _notice.value = SelectionNotice(ids.size, listOf(SelectionReason("failed", ids.size)))
            return
        }
        if (answer is JsonNull) return
        val result = CoreJson.decodeFromJsonElement(SelectionAnswer.serializer(), answer)
        val skipped = result.notice
        val failed = result.failed.size
        _notice.value = if (skipped == null && failed == 0) null else SelectionNotice(
            (skipped?.skipped ?: 0) + failed,
            skipped?.reasons.orEmpty() + if (failed > 0) listOf(SelectionReason("failed", failed)) else emptyList(),
        )
        if (action["kind"] == "delete") refresh(_state.value.ids - ids.toSet())
    }

    fun dismissNotice() { _notice.value = null }

    private fun toggle(id: String, displayed: List<String>, visible: List<String>?) {
        gesture(mapOf("kind" to "toggle", "id" to id), displayed, visible)
        if (_state.value.ids.isEmpty()) _touch.value = false
    }

    private fun gesture(gesture: Map<String, Any?>, displayed: List<String>, visible: List<String>?) {
        val current = _state.value
        val answer = runCatching {
            rules(
                command(
                    "selection",
                    "selection" to mapOf("ids" to current.ids, "anchor" to current.anchor, "focus" to current.focus),
                    "gesture" to gesture, "displayed" to displayed, "visible" to visible,
                ),
            )
        }.getOrNull() ?: return
        _state.value = CoreJson.decodeFromJsonElement(TaskSelectionState.serializer(), answer)
    }

    companion object {
        fun isMulti(state: TaskSelectionState, touch: Boolean) = state.ids.size > 1 || (touch && state.ids.isNotEmpty())
    }
}
