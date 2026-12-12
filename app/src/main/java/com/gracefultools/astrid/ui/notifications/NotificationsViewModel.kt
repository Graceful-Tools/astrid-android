package com.gracefultools.astrid.ui.notifications

import com.gracefultools.astrid.core.ChangeKind
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreJson
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.model.Inbox
import com.gracefultools.astrid.model.NotificationItem
import com.gracefultools.astrid.ui.common.CoreViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

data class NotificationsState(
    /** Newest first, as the server orders them. */
    val items: List<NotificationItem> = emptyList(),
    val unreadCount: Int = 0,
    val loading: Boolean = false,
) {
    val isEmpty: Boolean get() = items.isEmpty()

    /** What the badge says, or null for none. Capped the way a badge is: nobody reads "137". */
    val badge: String? get() = when {
        unreadCount <= 0 -> null
        unreadCount > 99 -> "99+"
        else -> unreadCount.toString()
    }
}

/**
 * The inbox: what happened to work the reader is involved in, and how much of it is new (ADEV-794;
 * astrid-windows' NotificationsViewModel). This is where a task that starts waiting on the reader
 * reaches them on Android, which has no remote push.
 *
 * Reads the core's cache first, so the badge is right when the app opens, and asks the server when
 * told to: on opening the inbox, and after a sync pass the core reports as `notifications`. Marking
 * read clears the badge at once (the core updates its cache before it asks the server). A refusal
 * keeps what is on screen: an acknowledgement is not somebody's work, and un-reading it would be
 * more confusing than leaving it.
 */
class NotificationsViewModel(
    private val core: Core,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : CoreViewModel(dispatcher) {
    private val _state = MutableStateFlow(NotificationsState())
    val state: StateFlow<NotificationsState> = _state.asStateFlow()

    init {
        work { core.changes.collect { if (it.kind == ChangeKind.NOTIFICATIONS) read(command("notifications")) } }
    }

    /** Draw what the cache has. No network. */
    fun load() = work { read(command("notifications")) }

    /** Ask the server, then draw. Quiet when it cannot: the cache stands. */
    fun refresh() = work {
        _state.value = _state.value.copy(loading = true)
        read(command("refreshNotifications"))
        _state.value = _state.value.copy(loading = false)
    }

    /** Opening a notification marks it read and opens its task. */
    fun open(item: NotificationItem, onOpenTask: (String) -> Unit) {
        val taskId = item.task?.id ?: item.taskId
        if (!item.isRead) work { read(command("markNotificationsRead", "ids" to listOf(item.id))) }
        if (taskId != null) onOpenTask(taskId)
    }

    fun markAllRead() {
        if (_state.value.unreadCount <= 0) return
        work { read(command("markAllNotificationsRead")) }
    }

    private suspend fun read(command: JsonObject) {
        val answer: JsonElement = runCatching { core.run(command) }.getOrNull() ?: return
        val inbox = runCatching { CoreJson.decodeFromJsonElement(Inbox.serializer(), answer) }.getOrNull() ?: return
        _state.value = _state.value.copy(items = inbox.notifications, unreadCount = inbox.unreadCount)
    }
}
