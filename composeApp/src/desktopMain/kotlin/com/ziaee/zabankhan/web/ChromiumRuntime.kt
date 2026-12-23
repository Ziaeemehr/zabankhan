package com.ziaee.zabankhan.web

import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.data.DesktopOs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.friwi.jcefmaven.CefAppBuilder
import org.cef.CefApp
import org.cef.CefClient
import java.awt.EventQueue

internal object ChromiumRuntime {
    private val initialization = Mutex()
    private val lifecycle = Any()
    private var app: CefApp? = null
    private var stopped = false
    private var preloadFailure: Throwable? = null

    private fun builder() = CefAppBuilder().apply {
        setInstallDir(DesktopDirs.data.resolve("chromium"))
        setMirrors(emptyList()) // Require the packaged platform natives.
    }

    /**
     * macOS only; call before anything opens SQLite. Loading Chromium replaces the process's default
     * malloc zone, and SQLite then reads size 0 for blocks it allocated earlier: queries fail with
     * "out of memory" (code 7) and buffers can be undersized. Loading it first avoids the switch.
     */
    fun preload() {
        if (DesktopOs.current != DesktopOs.MAC) return
        try {
            builder().install()
            val name = "Chromium Embedded Framework"
            System.load(DesktopDirs.data.resolve("chromium/$name.framework/$name").absolutePath)
        } catch (error: Exception) {
            preloadFailure = error
        } catch (error: LinkageError) {
            preloadFailure = error
        }
    }

    suspend fun get(): CefApp = initialization.withLock {
        synchronized(lifecycle) {
            check(!stopped) { "Chromium has shut down" }
            // Loading it now, after SQLite, would corrupt the open database connection.
            preloadFailure?.let { throw IllegalStateException("Chromium could not be loaded at startup", it) }
            app
        } ?: withContext(Dispatchers.IO) {
            // A failed build leaves this builder's internal building flag set.
            val started = builder().apply {
                // On Linux this setting keeps pages in a real window (ChromiumWindow) at their first size.
                // Off-screen pages also work without it there.
                cefSettings.windowless_rendering_enabled = DesktopOs.current != DesktopOs.LINUX
                cefSettings.cache_path = DesktopDirs.cache.resolve("chromium").absolutePath
                cefSettings.root_cache_path = cefSettings.cache_path
                // Without no-first-run, Linux shows Chromium's own terms window and the browser never starts.
                addJcefArgs("--autoplay-policy=no-user-gesture-required", "--no-first-run")
            }.build()
            synchronized(lifecycle) {
                if (!stopped) {
                    app = started
                    return@withContext started
                }
            }
            started.dispose()
            error("Chromium has shut down")
        }
    }

    /**
     * Call on the event thread. During shutdown CefApp disposes the clients itself, and disposing one a
     * second time then shuts Chromium down twice, which crashes the process.
     */
    fun release(client: CefClient) {
        if (CefApp.getState() < CefApp.CefAppState.SHUTTING_DOWN) client.dispose()
    }

    // CefAppBuilder also registers a JVM shutdown hook after a successful build.
    internal fun shutdown() {
        val started = synchronized(lifecycle) {
            stopped = true
            app.also { app = null }
        }
        started ?: return
        // On the event thread, so that it cannot overlap with release().
        EventQueue.invokeAndWait { started.dispose() }
        // Chromium shuts down asynchronously; the process must not exit before it saved its profile.
        val deadline = System.nanoTime() + 5_000_000_000
        while (CefApp.getState() != CefApp.CefAppState.TERMINATED && System.nanoTime() < deadline) Thread.sleep(20)
    }
}
