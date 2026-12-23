package com.ziaee.zabankhan.reminder

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.data.AppSettings

@Composable actual fun ReviewReminderLifecycle(container: AppContainer, settings: AppSettings) = Unit
@Composable actual fun rememberReminderPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val callback = rememberUpdatedState(onResult)
    return { callback.value(false) }
}
