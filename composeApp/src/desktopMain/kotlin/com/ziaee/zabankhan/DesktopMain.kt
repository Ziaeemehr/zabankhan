package com.ziaee.zabankhan

import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.backup.BackupRuntime
import com.ziaee.zabankhan.backup.DesktopBackupLifecycle
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.files.FileKind
import com.ziaee.zabankhan.files.copyPickedFile
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.app_name
import com.ziaee.zabankhan.speech.SpeechEngine
import com.ziaee.zabankhan.ui.DesktopEnvironment
import com.ziaee.zabankhan.ui.LocalNativeVideo
import com.ziaee.zabankhan.web.ChromiumRuntime
import com.ziaee.zabankhan.web.LocalBrowserHost
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.awt.Desktop
import java.awt.Dimension
import java.awt.desktop.AppReopenedListener
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlin.system.exitProcess
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.cef.CefApp
import org.jetbrains.skia.Image

internal val LocalDesktopWindowState = compositionLocalOf<WindowState?> { null }

fun main(args: Array<String>) {
    // Libraries leave non-daemon threads behind (the Linux keyring's D-Bus sender), which would keep a
    // windowless process alive after closing, so the process ends explicitly.
    val status = try { start(args); 0 } catch (error: Throwable) { error.printStackTrace(); 1 }
    exitProcess(status)
}

private fun start(args: Array<String>) {
    FileChannel.open(DesktopDirs.data.resolve("instance.lock").toPath(),
        StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
        val inbox = DesktopDirs.data.resolve("open-requests")
        val lock = channel.tryLock()
        if (lock == null) {
            for (arg in args.ifEmpty { arrayOf("") }) { // an empty request only shows the window
                inbox.mkdirs()
                val staged = File.createTempFile("open-", ".tmp", inbox)
                try {
                    staged.writeText(if (arg.isEmpty()) "" else File(arg).absolutePath)
                    Files.move(staged.toPath(), staged.resolveSibling(staged.nameWithoutExtension + ".path").toPath(), ATOMIC_MOVE)
                } finally { staged.delete() }
            }
        } else lock.use { runDesktop(args, inbox) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun runDesktop(args: Array<String>, inbox: File) {
    ChromiumRuntime.preload()
    ComposeFoundationFlags.isSmartSelectionEnabled = false
    val paths = Channel<File>(Channel.UNLIMITED)
    args.map(::File).forEach { paths.trySend(it) }
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    if (desktop?.isSupported(Desktop.Action.APP_OPEN_FILE) == true) {
        desktop.setOpenFileHandler { event -> event.files.forEach { paths.trySend(it) } }
    }

    // A restore cancels the settings scope, so every container needs its own.
    var prefsScope: CoroutineScope? = null
    fun newContainer(): AppContainer {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { prefsScope = it }
        return AppContainer(
            desktopDatabase(), SettingsRepository(createPrefsStore(desktopPrefsPath(), scope), scope), HttpClient(OkHttp),
        )
    }
    val sizeFile = DesktopDirs.data.resolve("window-size")
    val savedSize = runCatching { sizeFile.readLines().map(String::toInt) }.getOrNull()
    val icon = requireNotNull(DesktopDirs::class.java.getResourceAsStream("/desktop-icon.png")).use {
        Image.makeFromEncoded(it.readBytes()).use { image -> BitmapPainter(image.toComposeImageBitmap()) }
    }
    try {
        application(exitProcessOnExit = false) {
            var container by remember { mutableStateOf(newContainer()) }
            val requests = remember { mutableStateListOf<AppOpenRequest>() }
            val state = rememberWindowState(
                width = (savedSize?.getOrNull(0)?.coerceAtLeast(900) ?: 1280).dp,
                height = (savedSize?.getOrNull(1)?.coerceAtLeast(600) ?: 860).dp,
            )
            val scope = rememberCoroutineScope()
            var closing by remember { mutableStateOf(false) }
            var screensOpen by remember { mutableStateOf(true) }
            var backgroundJob by remember { mutableStateOf<Job?>(null) }
            var closeJob by remember { mutableStateOf<Job?>(null) }
            // The window goes at once; backup and sync finish behind it.
            val close: () -> Unit = {
                if (!closing) {
                    closing = true
                    SpeechEngine.current?.stop()
                    closeJob = scope.launch {
                        withTimeoutOrNull(15_000) {
                            backgroundJob?.join()
                            DesktopBackupLifecycle.backUpAndSync(container)
                        }
                        exitApplication()
                    }
                }
            }
            val closeWindow by rememberUpdatedState(close)
            // Opened again before the work behind the closed window was done.
            val reopen: () -> Unit = { closeJob?.cancel(); closing = false }
            DisposableEffect(Unit) {
                if (desktop?.isSupported(Desktop.Action.APP_QUIT_HANDLER) == true) {
                    desktop.setQuitHandler { _, reply ->
                        reply.cancelQuit()
                        scope.launch { closeWindow() }
                    }
                }
                val reopened = AppReopenedListener { scope.launch { reopen() } }
                desktop?.addAppEventListener(reopened)
                BackupRuntime.onRestored = { container.close(); container = newContainer() }
                DesktopBackupLifecycle.container = { container }
                onDispose {
                    desktop?.removeAppEventListener(reopened)
                    if (desktop?.isSupported(Desktop.Action.APP_QUIT_HANDLER) == true) desktop.setQuitHandler(null)
                    BackupRuntime.onRestored = null
                    DesktopBackupLifecycle.container = null
                    container.close()
                    container.database.close()
                }
            }
            LaunchedEffect(Unit) {
                var id = 0L
                val kinds = listOf(FileKind.PDF, FileKind.EPUB, FileKind.TEXT)
                for (file in paths) {
                    reopen()
                    if (file.path.isEmpty()) continue
                    val picked = withContext(Dispatchers.IO) { runCatching { copyPickedFile(file, kinds) }.getOrNull() }
                    requests.add(AppOpenRequest(file = picked, importFailed = picked == null, id = ++id))
                }
            }
            LaunchedEffect(inbox) {
                withContext(Dispatchers.IO) {
                    while (true) {
                        inbox.listFiles().orEmpty().filter { it.extension == "path" }.sortedBy(File::lastModified).forEach {
                            val path = runCatching { it.readText() }.getOrNull()
                            if (path != null && it.delete()) paths.send(File(path))
                        }
                        delay(500)
                    }
                }
            }
            val settings by container.settings.settings.collectAsState(initial = null)
            var title by remember { mutableStateOf("Zabankhan") }
            ProvideAppLocale(settings?.uiLang ?: "system") {
                val localizedTitle = stringResource(Res.string.app_name)
                SideEffect { title = localizedTitle }
            }
            Window(
                onCloseRequest = close,
                // A hidden window is no longer drawn, so its screens could not leave and a video would play on.
                visible = !closing || screensOpen,
                state = state,
                title = title,
                icon = icon,
            ) {
                DisposableEffect(window) {
                    window.minimumSize = Dimension(900, 600)
                    val listener = object : WindowFocusListener {
                        override fun windowGainedFocus(event: WindowEvent) {
                            if (closing) return
                            container.driveSync?.onWindowFocusChange()
                            scope.launch { DesktopBackupLifecycle.upload() }
                        }
                        override fun windowLostFocus(event: WindowEvent) {
                            if (!closing && backgroundJob?.isActive != true) {
                                backgroundJob = scope.launch {
                                    DesktopBackupLifecycle.backUp(container)
                                    container.driveSync?.onWindowFocusChange()
                                }
                            }
                        }
                    }
                    window.addWindowFocusListener(listener)
                    if (window.isFocused) container.driveSync?.onWindowFocusChange()
                    onDispose { window.removeWindowFocusListener(listener) }
                }
                LaunchedEffect(state) {
                    snapshotFlow { state.size.takeIf { state.placement == WindowPlacement.Floating } }.collect { size ->
                        if (size != null && size.width.value.isFinite() && size.height.value.isFinite()) {
                            withContext(Dispatchers.IO) {
                                runCatching { sizeFile.writeText("${size.width.value.toInt()}\n${size.height.value.toInt()}") }
                            }
                        }
                    }
                }
                // CI starts the installed app with this flag to prove that the video browser loads on each system.
                // As for a video, it starts once the window is there: loading it while Java still sets up its own
                // graphics libraries can crash the process.
                if (System.getProperty("zabankhan.smoke") != null) LaunchedEffect(Unit) {
                    withFrameNanos {}
                    runCatching {
                        ChromiumRuntime.get().also {
                            // Only the first client starts Chromium itself.
                            it.createClient()
                            check(CefApp.getState() == CefApp.CefAppState.INITIALIZED) { "Chromium initialization failed" }
                        }
                    }.onSuccess { println("SMOKE browser ${it.version}") }.onFailure(Throwable::printStackTrace)
                }
                val browserHost = window.takeIf { DesktopOs.current == DesktopOs.LINUX }
                CompositionLocalProvider(
                    LocalDesktopWindowState provides state,
                    LocalBrowserHost provides browserHost,
                    LocalNativeVideo provides (browserHost != null),
                ) { if (!closing) DesktopEnvironment { // leaving the screens stops their videos and sound
                    DisposableEffect(Unit) {
                        screensOpen = true
                        onDispose { screensOpen = false }
                    }
                    val request = requests.firstOrNull()
                    App(container, request, onRequestHandled = { if (request != null) requests.remove(request) })
                } }
            }
        }
    } finally {
        paths.close()
        prefsScope?.cancel()
        ChromiumRuntime.shutdown()
    }
}
