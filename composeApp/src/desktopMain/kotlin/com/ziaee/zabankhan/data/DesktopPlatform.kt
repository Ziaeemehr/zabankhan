package com.ziaee.zabankhan.data

import java.io.File
import java.util.Locale

internal enum class DesktopOs {
    MAC, WINDOWS, LINUX;

    companion object {
        val current = System.getProperty("os.name").lowercase(Locale.ROOT).let {
            when {
                it.startsWith("mac") -> MAC
                it.startsWith("win") -> WINDOWS
                it.startsWith("linux") -> LINUX
                else -> error("Unsupported desktop OS: $it")
            }
        }
        val isArm64 = System.getProperty("os.arch") in setOf("aarch64", "arm64")
    }
}

internal object DesktopDirs {
    private val home = File(System.getProperty("user.home"))
    private val override = System.getProperty("zabankhan.home")?.let(::File)
    private fun envDirectory(key: String) = System.getenv(key)?.let(::File)?.takeIf(File::isAbsolute)

    val data: File by lazy {
        (override?.resolve("data") ?: when (DesktopOs.current) {
            DesktopOs.MAC -> home.resolve("Library").resolve("Application Support")
            DesktopOs.WINDOWS -> envDirectory("APPDATA") ?: home.resolve("AppData").resolve("Roaming")
            DesktopOs.LINUX -> envDirectory("XDG_DATA_HOME") ?: home.resolve(".local").resolve("share")
        }.resolve("Zabankhan")).absoluteFile.apply { mkdirs(); check(isDirectory) }
    }
    val cache: File by lazy {
        (override?.resolve("cache") ?: when (DesktopOs.current) {
            DesktopOs.MAC -> home.resolve("Library").resolve("Caches").resolve("Zabankhan")
            DesktopOs.WINDOWS -> (envDirectory("LOCALAPPDATA") ?: home.resolve("AppData").resolve("Local"))
                .resolve("Zabankhan").resolve("cache")
            DesktopOs.LINUX -> (envDirectory("XDG_CACHE_HOME") ?: home.resolve(".cache")).resolve("Zabankhan")
        }).absoluteFile.apply { mkdirs(); check(isDirectory) }
    }
}

internal fun desktopExecutable(name: String): File? =
    System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).asSequence().filter(String::isNotBlank)
        .map { File(it, if (DesktopOs.current == DesktopOs.WINDOWS) "$name.exe" else name) }
        .firstOrNull { it.isFile && it.canExecute() }
