package com.ziaee.zabankhan.league

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** The "Web application" OAuth client of the Google project; the server checks that ID tokens were made for it. Empty hides the league. */
private const val WEB_CLIENT_ID = "229288799193-ppe8abb6nhr476nbono8iunm2m5ihe4m.apps.googleusercontent.com"

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private class AndroidLeagueSignIn(private val activity: Activity) : LeagueSignIn {
    override val configured = WEB_CLIENT_ID.isNotEmpty()
    override suspend fun idToken(): String? {
        val request = GetCredentialRequest(listOf(GetSignInWithGoogleOption.Builder(WEB_CLIENT_ID).build()))
        val credential = try {
            CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (_: GetCredentialCancellationException) {
            return null
        }
        check(credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }
}

@Composable actual fun rememberLeagueSignIn(): LeagueSignIn {
    val activity = requireNotNull(LocalContext.current.activity())
    return remember(activity) { AndroidLeagueSignIn(activity) }
}
