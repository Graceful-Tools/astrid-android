package com.gracefultools.astrid.platform

import androidx.credentials.exceptions.GetCredentialException

/** What came of asking Google's own sign-in sheet (AATD-28). */
sealed interface GoogleSheetAnswer {
    data class Token(val idToken: String) : GoogleSheetAnswer
    /** The person closed it. They are back where they were. */
    data object Dismissed : GoogleSheetAnswer
    /** The sheet cannot sign anyone in here, so the browser does. */
    data object Unavailable : GoogleSheetAnswer
}

object GoogleSheet {
    fun failed(failure: GetCredentialException): GoogleSheetAnswer = GoogleSheetAnswer.Dismissed
}
