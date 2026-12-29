package com.ziaee.zabankhan.league

import androidx.compose.runtime.Composable
import com.ziaee.zabankhan.backup.IosDriveBridge
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private object IosLeagueSignIn : LeagueSignIn {
    override val configured get() = IosDriveBridge.configured && IosDriveBridge.identify != null
    override suspend fun idToken(): String? = suspendCancellableCoroutine { continuation ->
        val handler = IosDriveBridge.identify
        if (handler == null) continuation.resume(null)
        else handler { token, error ->
            if (continuation.isActive) {
                if (error != null) continuation.resumeWithException(IllegalStateException(error)) else continuation.resume(token)
            }
        }
    }
}

@Composable actual fun rememberLeagueSignIn(): LeagueSignIn = IosLeagueSignIn
