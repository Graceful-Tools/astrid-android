package com.gracefultools.astrid.platform

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

/** What came of asking Google's own sign-in sheet (AATD-28). */
sealed interface GoogleSheetAnswer {
    data class Token(val idToken: String) : GoogleSheetAnswer
    /** The person closed it. They are back where they were. */
    data object Dismissed : GoogleSheetAnswer
    /** The sheet cannot sign anyone in here, so the browser does. */
    data object Unavailable : GoogleSheetAnswer
}

/** Google's own sign-in sheet, through Credential Manager: iOS's native Google sign-in. */
object GoogleSheet {
    private val BY_THE_PERSON = Regex("cancell?ed by (the )?user", RegexOption.IGNORE_CASE)

    /** Ask for an ID token for the server's [clientId]. [activity] is what the sheet opens over. */
    suspend fun ask(activity: Activity, clientId: String): GoogleSheetAnswer = try {
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential is CustomCredential) {
            GoogleSheetAnswer.Token(GoogleIdTokenCredential.createFrom(credential.data).idToken)
        } else {
            GoogleSheetAnswer.Unavailable
        }
    } catch (failure: GetCredentialException) {
        failed(failure)
    } catch (_: GoogleIdTokenParsingException) {
        GoogleSheetAnswer.Unavailable
    }

    /**
     * Play services reports some set-up faults (a package or signing key Google does not know) as a
     * cancellation too, so only one that says a person did it counts as one. Taken for a
     * cancellation, such a fault would be a button that does nothing.
     */
    fun failed(failure: GetCredentialException): GoogleSheetAnswer =
        if (failure is GetCredentialCancellationException && BY_THE_PERSON.containsMatchIn(failure.errorMessage ?: "")) {
            GoogleSheetAnswer.Dismissed
        } else {
            GoogleSheetAnswer.Unavailable
        }
}
