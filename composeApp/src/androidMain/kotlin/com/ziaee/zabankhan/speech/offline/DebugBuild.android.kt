package com.ziaee.zabankhan.speech.offline

import android.content.pm.ApplicationInfo
actual val isDebugBuild: Boolean
    get() = com.ziaee.zabankhan.speech.offline.OfflineDebugHolder.context?.let { it.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 } ?: false

internal object OfflineDebugHolder { var context: android.content.Context? = null }
