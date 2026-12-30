package com.gracefultools.astrid.platform

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.gracefultools.astrid.Arrival
import com.gracefultools.astrid.AstridApplication
import com.gracefultools.astrid.BuildConfig
import com.gracefultools.astrid.DeepLinks
import com.gracefultools.astrid.MainActivity
import com.gracefultools.astrid.R
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.command
import kotlin.coroutines.resume
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** This install's push address: Firebase's, or a test's. */
interface PushTokens {
    /** The current token, or null when there is none to be had (no Play services, no network). */
    suspend fun current(): String?
    /** Make the current token stop working, so nothing sent to it arrives. */
    suspend fun forget()
}

/** Firebase Cloud Messaging's token. Null from [of] in a build whose brand names no Firebase project. */
class FirebasePushTokens private constructor() : PushTokens {
    override suspend fun current(): String? = FirebaseMessaging.getInstance().token.orNull()
    override suspend fun forget() { FirebaseMessaging.getInstance().deleteToken().orNull() }

    companion object {
        fun of(context: Context): PushTokens? = if (FirebaseApp.getApps(context).isEmpty()) null else FirebasePushTokens()

        private suspend fun <T> Task<T>.orNull(): T? = suspendCancellableCoroutine { waiting ->
            addOnCompleteListener { waiting.resume(if (it.isSuccessful) it.result else null) }
        }
    }
}

/**
 * Tells the server which phone gets the signed-in account's push (ADEV-865), through the core's
 * `registerPushToken` and `unregisterPushToken`. Without [tokens] every call does nothing.
 */
class PushRegistration(
    private val core: Core,
    private val tokens: PushTokens?,
    private val packageName: String = BuildConfig.APPLICATION_ID,
) {
    /** One at a time, so a registration still on its way cannot land after the sign-out that ends it. */
    private val turn = Mutex()

    /** Each time the signed-in app appears. A failure is not shown: the next launch asks again. */
    suspend fun register() {
        val tokens = tokens ?: return
        turn.withLock { tokens.current()?.let { send(it) } }
    }

    /** Firebase replaced the token while the app ran. Signed out, it waits for the next sign-in. */
    suspend fun refreshed(token: String) = turn.withLock {
        val answer = runCatching { core.run(command("isSignedIn")) as? JsonObject }.getOrNull()
        if ((answer?.get("signedIn") as? JsonPrimitive)?.booleanOrNull == true) send(token)
    }

    /**
     * Before `signOut`, which drops the session this needs. When the server cannot be told, the
     * token itself is dropped. Never holds a sign-out for longer than [SIGN_OUT_WAIT_MS].
     */
    suspend fun unregister() {
        val tokens = tokens ?: return
        withTimeoutOrNull(SIGN_OUT_WAIT_MS) {
            turn.withLock {
                val token = tokens.current() ?: return@withLock
                val told = runCatching { core.run(command("unregisterPushToken", "token" to token)) }.isSuccess
                if (!told) tokens.forget()
            }
        }
    }

    private suspend fun send(token: String) {
        runCatching { core.run(command("registerPushToken", "token" to token, "packageName" to packageName)) }
    }

    companion object {
        const val SIGN_OUT_WAIT_MS = 5_000L
    }
}

/** A push as a notification, and what its tap opens. */
object PushNotifications {
    /** The server's `data.taskId`; Android hands a background push's data to the launcher intent as extras. */
    const val EXTRA_TASK = "taskId"
    private const val DATA_ACTION = "action"
    /** The server's own "due soon". This phone rings its reminders itself ([ReminderNotifier]). */
    private const val ACTION_REMINDER = "task_reminder"

    /**
     * The task a tapped push is about, once: a rotation or a return from Recents brings the same
     * intent back. Null when it is about no task, which just opens the app.
     */
    fun take(intent: Intent): Arrival? {
        if (intent.action != null && intent.action != Intent.ACTION_MAIN) return null
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        val taskId = intent.getStringExtra(EXTRA_TASK) ?: return null
        intent.removeExtra(EXTRA_TASK)
        return taskId.takeIf(DeepLinks::isValidId)?.let(Arrival::OpenTask)
    }

    /**
     * A push that came while the app was open. Android itself shows one that comes while it is not,
     * on the channel and with the icon the manifest names, so this looks and opens the same.
     */
    fun show(context: Context, id: String, title: String?, body: String?, data: Map<String, String>) {
        if (title.isNullOrBlank() && body.isNullOrBlank()) return
        if (data[DATA_ACTION] == ACTION_REMINDER) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        data[EXTRA_TASK]?.let { open.putExtra(EXTRA_TASK, it) }
        val code = id.hashCode()
        val notification = NotificationCompat.Builder(context, ReminderNotifier.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(PendingIntent.getActivity(context, code, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(TAG, code, notification) }
    }

    /** Apart from the reminders' ids, which are task ids' hashes too. */
    const val TAG = "push"
}

/** Firebase's way in. Both calls come on a thread of Firebase's own, so waiting for the core is allowed. */
class PushMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val graph = (applicationContext as AstridApplication).graph
        runBlocking { graph.push.refreshed(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val shown = message.notification ?: return
        PushNotifications.show(this, message.messageId ?: message.data.toString(), shown.title, shown.body, message.data)
    }
}
