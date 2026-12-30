package com.gracefultools.astrid.ui.signin

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.gracefultools.astrid.FakeCore
import com.gracefultools.astrid.core.CoreFailure
import com.gracefultools.astrid.core.FailureKind
import com.gracefultools.astrid.platform.GoogleSheet
import com.gracefultools.astrid.platform.GoogleSheetAnswer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** AATD-28: "Continue with Google" through Google's own sheet, and the browser wherever that cannot work. */
@OptIn(ExperimentalCoroutinesApi::class)
class GoogleSheetSignInTest {

    private val published = """{"auth":{"providers":[{"id":"google"},{"id":"github"}],"googleClientId":"web.apps.googleusercontent.com"}}"""

    /** A signed-out app on a server whose capabilities are [capabilities], with the sign-in screen up. */
    private fun signedOut(capabilities: String = published): Pair<FakeCore, SignInViewModel> {
        val core = FakeCore().apply {
            answer("isSignedIn", """{"signedIn":false}""")
            answer("refreshCapabilities", capabilities)
            answer("beginSignIn", """{"authorizeUrl":"https://astrid.cc/auth/desktop"}""")
            answer("signInWithGoogle", """{"id":"u1","email":"ada@example.com"}""")
        }
        return core to SignInViewModel(core, UnconfinedTestDispatcher()).apply { load() }
    }

    @Test
    fun `AATD-28 Google asks for a token for the server's client, and the token signs in without the browser`() = runTest {
        val (core, vm) = signedOut()
        vm.begin("google")
        assertEquals("web.apps.googleusercontent.com", vm.askGoogle.value)
        assertTrue("no browser flow is started", "beginSignIn" !in core.kinds())

        vm.googleAnswered(GoogleSheetAnswer.Token("an.id.token"))
        assertEquals(JsonPrimitive("an.id.token"), core.last("signInWithGoogle")!!["idToken"])
        assertEquals(SignInState.SignedIn, vm.state.value)
        assertNull(vm.askGoogle.value)
    }

    @Test
    fun `AATD-28 a server that names no client signs in through the browser, as before`() = runTest {
        for (auth in listOf("""{"auth":{"google":true}}""", """{"auth":{"google":true,"googleClientId":" "}}""")) {
            val (core, vm) = signedOut(auth)
            vm.begin("google")
            assertNull(vm.askGoogle.value)
            assertEquals(JsonPrimitive("google"), core.last("beginSignIn")!!["provider"])
            assertEquals(SignInState.WaitingForBrowser, vm.state.value)
        }
    }

    @Test
    fun `AATD-28 the other ways in never ask Google, and take over from a sheet still opening`() = runTest {
        val (core, vm) = signedOut()
        vm.begin("google")
        vm.begin("github")
        assertNull(vm.askGoogle.value)
        assertEquals(JsonPrimitive("github"), core.last("beginSignIn")!!["provider"])
        vm.googleAnswered(GoogleSheetAnswer.Token("late"))
        assertTrue("a late answer is dropped", "signInWithGoogle" !in core.kinds())
        assertEquals(SignInState.WaitingForBrowser, vm.state.value)
    }

    @Test
    fun `AATD-28 closing the sheet goes back to the buttons with no error`() = runTest {
        val (core, vm) = signedOut()
        vm.begin("google")
        vm.googleAnswered(GoogleSheetAnswer.Dismissed)
        assertNull(vm.askGoogle.value)
        assertEquals(SignInState.SignedOut(null), vm.state.value)
        assertTrue("beginSignIn" !in core.kinds())
        vm.begin("google")
        assertEquals("and it can be asked again", "web.apps.googleusercontent.com", vm.askGoogle.value)
    }

    @Test
    fun `AATD-28 a sheet that cannot run opens the browser on Google`() = runTest {
        val (core, vm) = signedOut()
        vm.begin("google")
        vm.googleAnswered(GoogleSheetAnswer.Unavailable)
        assertNull(vm.askGoogle.value)
        assertEquals(JsonPrimitive("google"), core.last("beginSignIn")!!["provider"])
        assertEquals("https://astrid.cc/auth/desktop", vm.openBrowser.value)
        assertEquals(SignInState.WaitingForBrowser, vm.state.value)
    }

    @Test
    fun `AATD-28 a token the server refuses says so and offers sign-in again`() = runTest {
        val (core, vm) = signedOut()
        core.answer("signInWithGoogle") { throw CoreFailure(FailureKind.UNAUTHORIZED, "Invalid Google ID token", status = 401) }
        vm.begin("google")
        vm.googleAnswered(GoogleSheetAnswer.Token("refused"))
        assertEquals(SignInState.SignedOut("Invalid Google ID token"), vm.state.value)
    }

    /**
     * Google Play services reports some set-up faults (a package or signing key Google does not know)
     * as a cancellation, so only one that says a person did it counts as one. Read as a cancellation,
     * a set-up fault would be a button that does nothing.
     */
    @Test
    fun `AATD-28 only a cancellation by the person is one, and every other failure is the browser's`() {
        for (words in listOf("activity is cancelled by the user.", "[16] Cancelled by user.", "Activity was canceled by the user")) {
            assertEquals(words, GoogleSheetAnswer.Dismissed, GoogleSheet.failed(GetCredentialCancellationException(words)))
        }
        for (failure in listOf(
            GetCredentialCancellationException("[16] Account reauth failed."),
            GetCredentialCancellationException(null),
            NoCredentialException("No credentials available"),
            GetCredentialProviderConfigurationException("no Play services"),
        )) {
            assertEquals("$failure", GoogleSheetAnswer.Unavailable, GoogleSheet.failed(failure))
        }
    }
}
