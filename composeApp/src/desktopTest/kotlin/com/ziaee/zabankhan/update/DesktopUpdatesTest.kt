package com.ziaee.zabankhan.update

import com.ziaee.zabankhan.data.DesktopOs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopUpdatesTest {
    @Test
    fun offersOnlyAReleaseWithThePackageOfThisSystem() {
        fun check(asset: String, os: DesktopOs, arm64: Boolean = false) = newerRelease(
            """{"tag_name":"v1.10.0","assets":[{"name":"$asset","state":"uploaded"}]}""", "1.9.0",
        ) { desktopPackageName(it, os, arm64) }

        assertEquals("1.10.0", check("zabankhan-1.10.0-macos-arm64.dmg", DesktopOs.MAC, arm64 = true))
        assertEquals("1.10.0", check("zabankhan-1.10.0-linux-x64.deb", DesktopOs.LINUX))
        assertEquals("1.10.0", check("zabankhan-1.10.0-windows-x64.msi", DesktopOs.WINDOWS))
        assertNull(check("zabankhan-1.10.0-macos-arm64.dmg", DesktopOs.MAC))
        assertNull(check("zabankhan-1.10.0-play.apk", DesktopOs.LINUX))
    }

    @Test
    fun preferencesSurviveARestart() {
        val file = File.createTempFile("app-update", ".properties")
        try {
            DesktopUpdatePrefs(file).apply {
                assertTrue(autoCheck)
                autoCheck = false
                lastCheckMs = 42
                lastNotified = "1.10.0"
            }
            val restarted = DesktopUpdatePrefs(file)
            assertFalse(restarted.autoCheck)
            assertEquals(42, restarted.lastCheckMs)
            assertEquals("1.10.0", restarted.lastNotified)
        } finally { file.delete() }
    }
}
