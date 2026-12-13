package com.gracefultools.astrid.model

import kotlinx.serialization.Serializable

/**
 * The inbox as the core last fetched it (`notifications`, astrid-core
 * `astrid_rules::model::notification::Inbox`): the rows, newest first, and the server's unread
 * count. Derived on the server from task events and never written by a client (ADEV-794).
 */
@Serializable
data class Inbox(
    val notifications: List<NotificationItem> = emptyList(),
    val unreadCount: Int = 0,
)

/** One row of the inbox. */
@Serializable
data class NotificationItem(
    val id: String,
    /**
     * `assigned` | `mentioned` | `replied` | `commented` | `status_changed` | `completed`, and
     * whatever a newer server adds: text, so an unknown kind still draws. A task that starts waiting
     * on the reader (an agent's question, a stalled agent) arrives as `assigned` (web ADEV-792).
     */
    val kind: String = "",
    val taskId: String? = null,
    val commentId: String? = null,
    val actorId: String? = null,
    val readAt: String? = null,
    val createdAt: String? = null,
    /** The task it is about, as the route summarises it. Absent when the task is gone. */
    val task: NotificationTask? = null,
) {
    val isRead: Boolean get() = readAt != null
}

/** What the inbox knows about a task without opening it. */
@Serializable
data class NotificationTask(
    val id: String,
    val identifier: String? = null,
    val title: String = "",
    val completed: Boolean = false,
)
