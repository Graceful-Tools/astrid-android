package com.gracefultools.astrid.platform

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.gracefultools.astrid.Arrival
import com.gracefultools.astrid.BuildConfig
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.Preferences
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.ui.settings.SettingsViewModel
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.w3c.dom.Element

/** ADEV-865: bell notifications reach the phone while the app is closed. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PushTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private class FakeTokens(private val token: suspend () -> String?) : PushTokens {
        constructor(token: String?) : this({ token })
        var forgotten = 0
        override suspend fun current() = token()
        override suspend fun forget() { forgotten++ }
    }

    // ── Which phone gets the push ───────────────────────────────────────────────────────────

    @Test
    fun `ADEV-865 a signed-in app registers its token and package with the server`() = runTest {
        val core = FakeCore()
        PushRegistration(core, FakeTokens("tok-1")).register()
        assertEquals(listOf("registerPushToken"), core.kinds())
        assertEquals(JsonPrimitive("tok-1"), core.sent.single()["token"])
        assertEquals(JsonPrimitive(BuildConfig.APPLICATION_ID), core.sent.single()["packageName"])
    }

    @Test
    fun `ADEV-865 a build without Firebase, or a phone without a token, asks the server nothing`() = runTest {
        val core = FakeCore()
        for (tokens in listOf(null, FakeTokens(null))) {
            val push = PushRegistration(core, tokens)
            push.register()
            push.unregister()
        }
        assertEquals(emptyList<String>(), core.kinds())
    }

    @Test
    fun `ADEV-865 a replaced token is registered only while somebody is signed in`() = runTest {
        val core = FakeCore().apply { answer("isSignedIn", """{"signedIn":false}""") }
        val push = PushRegistration(core, FakeTokens("tok-2"))
        push.refreshed("tok-2")
        assertNull(core.last("registerPushToken"))
        core.answer("isSignedIn", """{"signedIn":true}""")
        push.refreshed("tok-2")
        assertEquals(JsonPrimitive("tok-2"), core.last("registerPushToken")!!["token"])
    }

    @Test
    fun `ADEV-865 signing out stops this phone's push before the session goes`() = runTest {
        val core = FakeCore()
        val tokens = FakeTokens("tok-1")
        val push = PushRegistration(core, tokens)
        val vm = SettingsViewModel(core, Preferences(context), UnconfinedTestDispatcher(testScheduler), beforeSignOut = push::unregister)
        vm.askSignOut()
        vm.signOut()
        assertEquals(listOf("unregisterPushToken", "signOut"), core.kinds().filter { it == "unregisterPushToken" || it == "signOut" })
        assertTrue(vm.state.value.signedOut)
        assertEquals("the server was told, so the token stays usable for the next person", 0, tokens.forgotten)
    }

    @Test
    fun `ADEV-865 when the server cannot be told, the token itself is dropped`() = runTest {
        val core = FakeCore().apply { answer("unregisterPushToken") { throw CoreFailure(FailureKind.OFFLINE, "no network") } }
        val tokens = FakeTokens("tok-1")
        PushRegistration(core, tokens).unregister()
        assertEquals(1, tokens.forgotten)
    }

    @Test
    fun `ADEV-865 a Firebase that never answers does not hold up signing out`() = runTest {
        val core = FakeCore()
        val push = PushRegistration(core, FakeTokens { CompletableDeferred<String>().await() })
        val launched = launch { push.register() }
        push.unregister()
        assertEquals(PushRegistration.SIGN_OUT_WAIT_MS, currentTime)
        launched.cancel()
    }

    // ── What a tap opens ────────────────────────────────────────────────────────────────────

    @Test
    fun `ADEV-865 tapping a push opens its task`() {
        // Android starts the launcher intent with the push's data as extras.
        fun tapped(action: String? = Intent.ACTION_MAIN, taskId: String? = "t-1") =
            PushNotifications.take(Intent(action).putExtra("taskId", taskId).putExtra("url", "/?task=t-1"))
        assertEquals(Arrival.OpenTask("t-1"), tapped())
        assertNull("about no task: the app just opens", tapped(taskId = null))
        assertNull("an id from outside is checked", tapped(taskId = "../lists/1"))
        assertNull("a reminder's own tap is not a push", tapped(action = ReminderNotifier.ACTION_OPEN))
    }

    @Test
    fun `ADEV-865 a tap opens its task once, not again on rotation or from Recents`() {
        val tap = Intent(Intent.ACTION_MAIN).putExtra("taskId", "t-1")
        assertEquals(Arrival.OpenTask("t-1"), PushNotifications.take(tap))
        assertNull(PushNotifications.take(tap))
        val recents = Intent(Intent.ACTION_MAIN).putExtra("taskId", "t-1").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(PushNotifications.take(recents))
    }

    @Test
    fun `ADEV-865 a push while the app is open is shown, and its tap opens the task`() {
        show(mapOf("action" to "waiting_on_you", "taskId" to "t-1"))
        val posted = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals(ReminderNotifier.CHANNEL, posted.channelId)
        assertEquals("Waiting on you", posted.extras.getCharSequence("android.title").toString())
        assertEquals("Book the vet", posted.extras.getCharSequence("android.text").toString())
        assertEquals(Arrival.OpenTask("t-1"), PushNotifications.take(shadowOf(posted.contentIntent).savedIntent))
    }

    @Test
    fun `ADEV-865 the server's reminder is not shown on top of the phone's own`() {
        show(mapOf("action" to "task_reminder", "taskId" to "t-1"))
        assertEquals(0, shadowOf(context.getSystemService(NotificationManager::class.java)).size())
    }

    private fun show(data: Map<String, String>) {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        ReminderNotifier.createChannel(context)
        PushNotifications.show(context, "m-1", "Waiting on you", "Book the vet", data)
    }

    // ── The build ───────────────────────────────────────────────────────────────────────────

    @Test
    fun `ADEV-865 Astrid's build names its Firebase project`() {
        fun value(name: String) = context.resources.getIdentifier(name, "string", context.packageName)
            .takeIf { it != 0 }?.let(context::getString)
        assertEquals("astrid-res", value("project_id"))
        assertEquals("195880614240", value("gcm_defaultSenderId"))
        assertEquals("1:195880614240:android:dd7c5dfa0f00afcd774605", value("google_app_id"))
        assertTrue("no API key", !value("google_api_key").isNullOrBlank())
    }

    @Test
    fun `ADEV-865 a background push uses the reminders channel and Astrid's icon, and no token is made before sign-in`() {
        val config = java.util.Properties().apply {
            ClassLoader.getSystemResourceAsStream("com/android/tools/test_config.properties")!!.use(::load)
        }
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(config.getProperty("android_merged_manifest")))
        fun elements(tag: String) = manifest.getElementsByTagName(tag).let { found -> (0 until found.length).map { found.item(it) as Element } }
        val meta = elements("meta-data").associate {
            it.getAttribute("android:name") to it.getAttribute("android:value").ifEmpty { it.getAttribute("android:resource") }
        }
        assertEquals(ReminderNotifier.CHANNEL, meta["com.google.firebase.messaging.default_notification_channel_id"])
        assertEquals("@drawable/ic_notification", meta["com.google.firebase.messaging.default_notification_icon"])
        assertEquals("false", meta["firebase_messaging_auto_init_enabled"])
        val service = elements("service").single { it.getAttribute("android:name").endsWith(".PushMessagingService") }
        assertEquals("false", service.getAttribute("android:exported"))
    }
}
