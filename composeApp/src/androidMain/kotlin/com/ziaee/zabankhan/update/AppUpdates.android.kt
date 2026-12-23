package com.ziaee.zabankhan.update

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private class AndroidUpdatePrefs(context: Context) : UpdatePrefs {
    private val prefs = context.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    override var autoCheck: Boolean
        get() = prefs.getBoolean("auto_check", true)
        set(value) = prefs.edit().putBoolean("auto_check", value).apply()
    override var lastCheckMs: Long
        get() = prefs.getLong("last_check_ms", 0L)
        set(value) = prefs.edit().putLong("last_check_ms", value).apply()
    override var lastNotified: String?
        get() = prefs.getString("last_notified_version", null)
        set(value) = prefs.edit().putString("last_notified_version", value).apply()
}

@Suppress("DEPRECATION")
private fun Context.githubUpdateVersion(): String? {
    val installer = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            packageManager.getInstallSourceInfo(packageName).installingPackageName
        } else {
            packageManager.getInstallerPackageName(packageName)
        }
    }.getOrNull()
    if (installer in setOf("com.android.vending", "com.farsitel.bazaar", "ir.mservices.market")) return null
    return runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
}

@Composable
internal actual fun rememberUpdateSource(): UpdateSource? {
    val context = LocalContext.current
    return remember(context) {
        context.githubUpdateVersion()?.let { UpdateSource(it, AndroidUpdatePrefs(context)) { version -> "zabankhan-$version-play.apk" } }
    }
}
