package com.gracefultools.astrid.ui.signin

import com.gracefultools.astrid.Brand
import com.gracefultools.astrid.core.ChangeKind
import com.gracefultools.astrid.core.Core
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.command
import com.gracefultools.astrid.platform.GoogleSheetAnswer
import com.gracefultools.astrid.ui.common.CoreViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * What the sign-in screen draws from the deployment's `/api/v1/capabilities` (the core's
 * `refreshCapabilities`, unauthenticated so it works before sign-in): the buttons in the server's
 * order, and the brand lockup. Null brand fields mean this build's own wordmark and slogan.
 * [googleClientId] is who Google's own sheet asks for a token for; null means the browser (AATD-28).
 */
data class SignInLook(
    val providers: List<String> = SignInMethods.offered(null),
    val wordmark: String? = null,
    val slogan: String? = null,
    val googleClientId: String? = null,
)

/**
 * iOS `SignInMethods.offered(by:)`: the providers the deployment lists, in its order; from a server
 * older than the list, its booleans in the order this app drew before (Google and Passkey on unless
 * said otherwise, GitHub and SSO off unless said). Apple is left out — its native flow is Apple's
 * own and the browser hand-off cannot start it.
 */
object SignInMethods {
    val LEGACY_ORDER = listOf("google", "passkey", "github", "sso")
    private val KNOWN = LEGACY_ORDER.toSet()

    fun offered(capabilities: JsonObject?): List<String> {
        val auth = capabilities?.get("auth") as? JsonObject ?: return LEGACY_ORDER.filter { it == "google" || it == "passkey" }
        val listed = auth["providers"] as? kotlinx.serialization.json.JsonArray
        if (listed != null) {
            return listed.mapNotNull { entry ->
                val id = (entry as? JsonObject)?.get("id") ?: entry
                (id as? JsonPrimitive)?.contentOrNull
            }.filter { it in KNOWN }.distinct()
        }
        fun flag(name: String, default: Boolean) = (auth[name] as? JsonPrimitive)?.booleanOrNull ?: default
        return LEGACY_ORDER.filter { flag(it, default = it == "google" || it == "passkey") }
    }

    /** iOS `Brand.resolvedWordmark` / `resolvedSlogan`: the server's, or null for this build's own. */
    fun look(capabilities: JsonObject?): SignInLook {
        val brand = capabilities?.get("brand") as? JsonObject
        fun text(name: String, from: JsonObject? = brand) = (from?.get(name) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        return SignInLook(
            providers = offered(capabilities),
            wordmark = text("wordmark") ?: text("appName")?.lowercase(),
            slogan = text("slogan"),
            googleClientId = text("googleClientId", from = capabilities?.get("auth") as? JsonObject),
        )
    }
}

sealed interface SignInState {
    data object Checking : SignInState
    data class SignedOut(val error: String?) : SignInState
    data object WaitingForBrowser : SignInState
    data object Completing : SignInState
    data object SignedIn : SignInState
}

/**
 * Sign-in through the browser hand-off — the Android form of iOS's ASWebAuthenticationSession and
 * Windows' browser hand-off (ASTRID.md §2). The core builds the URL, holds the PKCE flow, checks the
 * callback and stores the credential; this only opens the page and hands back what came home.
 *
 * Google has its own sheet as well (AATD-28), when the server names a client for it; the browser is
 * what it falls back to.
 */
class SignInViewModel(
    private val core: Core,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : CoreViewModel(dispatcher) {

    private val _state = MutableStateFlow<SignInState>(SignInState.Checking)
    val state: StateFlow<SignInState> = _state.asStateFlow()

    /** A URL for the screen to open in a Custom Tab, once. */
    private val _openBrowser = MutableStateFlow<String?>(null)
    val openBrowser: StateFlow<String?> = _openBrowser.asStateFlow()

    private val _look = MutableStateFlow(SignInLook())
    val look: StateFlow<SignInLook> = _look.asStateFlow()

    /**
     * Which buttons and which brand, asked when the sign-in screen is about to show (iOS
     * LoginView's .task) — never in front of a signed-in launch. A failure keeps this build's own.
     */
    private fun loadLook() = work {
        runCatching { core.run(command("refreshCapabilities")) as? JsonObject }.getOrNull()
            ?.let { _look.value = SignInMethods.look(it) }
    }

    fun load() = work {
        val answer = runCatching { core.run(command("isSignedIn")) as? JsonObject }.getOrNull()
        val signedIn = (answer?.get("signedIn") as? JsonPrimitive)?.booleanOrNull == true
        _state.value = if (signedIn) SignInState.SignedIn else SignInState.SignedOut(null)
        if (!signedIn) loadLook()
    }

    /** `provider` is `google`, `github` or `sso`; null shows every way to sign in on the page. */
    fun begin(provider: String?) {
        val client = _look.value.googleClientId
        if (provider == "google" && client != null) {
            _askGoogle.value = client
        } else {
            beginInBrowser(provider)
        }
    }

    private fun beginInBrowser(provider: String?) = work {
        _askGoogle.value = null
        try {
            val answer = core.run(command("beginSignIn", "provider" to provider)) as JsonObject
            _openBrowser.value = (answer["authorizeUrl"] as JsonPrimitive).contentOrNull
            _state.value = SignInState.WaitingForBrowser
        } catch (failure: CoreFailure) {
            _state.value = SignInState.SignedOut(failure.message)
        }
    }

    /** The client id the screen should open Google's sheet for, until [googleAnswered]. */
    private val _askGoogle = MutableStateFlow<String?>(null)
    val askGoogle: StateFlow<String?> = _askGoogle.asStateFlow()

    /** What the sheet said. Dropped when the person has since chosen another way in. */
    fun googleAnswered(answer: GoogleSheetAnswer) {
        if (_askGoogle.value == null) return
        _askGoogle.value = null
        when (answer) {
            is GoogleSheetAnswer.Token -> complete(command("signInWithGoogle", "idToken" to answer.idToken))
            GoogleSheetAnswer.Dismissed -> _state.value = SignInState.SignedOut(null)
            GoogleSheetAnswer.Unavailable -> beginInBrowser("google")
        }
    }

    fun browserOpened() { _openBrowser.value = null }

    fun callback(url: String) {
        _askGoogle.value = null
        complete(command("completeSignIn", "callbackUrl" to url))
    }

    private fun complete(signIn: JsonObject) = work {
        _state.value = SignInState.Completing
        _openBrowser.value = null
        _state.value = try {
            core.run(signIn)
            SignInState.SignedIn
        } catch (failure: CoreFailure) {
            SignInState.SignedOut(failure.message)
        }
    }

    fun cancel() = work {
        runCatching { core.run(command("cancelSignIn")) }
        _openBrowser.value = null
        _state.value = SignInState.SignedOut(null)
    }

    private var checkingSession = false

    init {
        work { core.changes.collect { if (it.kind == ChangeKind.SESSION_REFUSED) sessionRefused() } }
    }

    /**
     * The core was refused where nobody asked (ADEV-1370, iOS `sessionRefusedInBackground`). Ask the
     * server: a real refusal sends the person to sign in; an answer, or no network, changes nothing.
     *
     * Never `signOut` here: it erases the cache and what is waiting to be sent. The core keeps both
     * for the same person signing back in, and clears them itself if somebody else does.
     */
    private fun sessionRefused() {
        if (checkingSession || _state.value != SignInState.SignedIn) return
        checkingSession = true
        work {
            val failure = runCatching { core.run(command("refreshSettings")) }.exceptionOrNull()
            checkingSession = false
            if ((failure as? CoreFailure)?.needsSignIn == true && _state.value == SignInState.SignedIn) signedOut()
        }
    }

    /** After the core forgets everything (`signOut`), the app is back at the start. */
    fun signedOut() {
        _state.value = SignInState.SignedOut(null)
        loadLook()
    }

    companion object {
        /** The callback the server delivers to (astrid-web `desktop-handoff.ts`), on the brand's scheme. */
        fun isCallback(url: String, scheme: String = Brand.urlScheme): Boolean = url.startsWith("$scheme://auth/callback")
    }
}
