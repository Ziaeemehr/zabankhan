package com.ziaee.zabankhan.league

import androidx.compose.runtime.Composable

/** Identity only. The Drive access token never goes to the league server: it can open the learner's backups. */
interface LeagueSignIn {
    val configured: Boolean
    /** A Google ID token, or null when the learner cancels. */
    suspend fun idToken(): String?
}

@Composable expect fun rememberLeagueSignIn(): LeagueSignIn
