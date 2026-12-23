package com.ziaee.zabankhan.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ziaee.zabankhan.backup.appVersion
import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.data.DesktopOs
import java.io.File
import java.util.Properties

internal class DesktopUpdatePrefs(private val file: File) : UpdatePrefs {
    private val values = Properties().apply { runCatching { if (file.exists()) file.reader().use(::load) } }

    override var autoCheck: Boolean
        get() = values.getProperty("auto_check") != "false"
        set(value) = put("auto_check", value.toString())
    override var lastCheckMs: Long
        get() = values.getProperty("last_check_ms")?.toLongOrNull() ?: 0L
        set(value) = put("last_check_ms", value.toString())
    override var lastNotified: String?
        get() = values.getProperty("last_notified_version")
        set(value) = put("last_notified_version", value)

    private fun put(key: String, value: String?) {
        if (value == null) values.remove(key) else values.setProperty(key, value)
        // A full or read-only disk must not stop the app over this.
        runCatching { file.writer().use { values.store(it, null) } }
    }
}

// One instance: the reminder and the settings write the same file.
private val updatePrefs by lazy { DesktopUpdatePrefs(DesktopDirs.data.resolve("app-update.properties")) }

/** The names that .github/workflows/desktop.yml gives the packages. */
internal fun desktopPackageName(version: String, os: DesktopOs, arm64: Boolean): String = "zabankhan-$version-" + when (os) {
    DesktopOs.MAC -> if (arm64) "macos-arm64.dmg" else "macos-intel.dmg"
    DesktopOs.WINDOWS -> "windows-x64.msi"
    DesktopOs.LINUX -> "linux-x64.deb"
}

@Composable
internal actual fun rememberUpdateSource(): UpdateSource? = remember {
    UpdateSource(appVersion(), updatePrefs) { desktopPackageName(it, DesktopOs.current, DesktopOs.isArm64) }
}
