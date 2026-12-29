package com.ziaee.zabankhan.league

import androidx.compose.runtime.Composable
import com.ziaee.zabankhan.backup.driveAuth

private object DesktopLeagueSignIn : LeagueSignIn {
    override val configured get() = driveAuth.configured
    override suspend fun idToken(): String? = driveAuth.idToken()
}

@Composable actual fun rememberLeagueSignIn(): LeagueSignIn = DesktopLeagueSignIn
