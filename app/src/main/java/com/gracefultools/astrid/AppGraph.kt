package com.gracefultools.astrid

import android.content.Context
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreSession
import com.gracefultools.astrid.platform.KeystoreCredentialStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

/**
 * Everything the screens share, made once. Hand-wired rather than a DI framework: there are a
 * handful of objects and each is made in exactly one place.
 */
class AppGraph(
    val core: Core,
    val scope: CoroutineScope,
    val preferences: Preferences,
    pushTokens: com.gracefultools.astrid.platform.PushTokens? = null,
) {
    /** This phone's push registration (ADEV-865). */
    val push = com.gracefultools.astrid.platform.PushRegistration(core, pushTokens)

    /** iOS NotificationPromptManager: one for the app, so a due date set anywhere can ask. */
    val notificationPrompt = com.gracefultools.astrid.platform.NotificationPrompt(preferences)

    /** iOS ReviewPromptManager: "Loving Astrid?" (AATD-63). */
    val reviewPrompt = com.gracefultools.astrid.platform.ReviewPrompt(preferences, core)

    companion object {
        fun start(context: Context): AppGraph {
            val dir = context.filesDir
            val core = CoreSession.start(
                cachePath = dir.resolve("astrid.sqlite").absolutePath,
                credentials = KeystoreCredentialStore(dir.resolve("astrid.credentials")),
                background = true,
                baseUrl = Brand.baseUrl,
                // Only a partner's: unset, the core is Astrid and its config JSON is unchanged (AATD-72).
                urlScheme = Brand.coreUrlScheme,
                handoffClientId = Brand.handoffClientId,
            )
            return AppGraph(
                core = core,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
                preferences = Preferences(context),
                pushTokens = com.gracefultools.astrid.platform.FirebasePushTokens.of(context),
            )
        }
    }
}
