package com.ziaee.zabankhan

import android.app.Application
import android.app.LocaleManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.*
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.backup.*
import com.ziaee.zabankhan.data.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ziaee.zabankhan.files.*

class ZabankhanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Compose 1.9 smart selection lets the system TextClassifier grow a long-pressed word
        // to a whole sentence/line; the reader must select exactly the pressed word.
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        androidx.compose.foundation.ComposeFoundationFlags.isSmartSelectionEnabled = false
        com.ziaee.zabankhan.speech.initializeSpeech(this)
        com.ziaee.zabankhan.lang.DebugPilot.assets = { name -> runCatching { assets.open(name).use { it.readBytes() } }.getOrNull() }
        com.ziaee.zabankhan.lang.DebugPilot.germanEnabled = BuildConfig.DEBUG
        com.ziaee.zabankhan.pdf.initializePdf(this)
        initializeSecretStore(this)
        initializeBackup(this)
        BackupRuntime.onRestored = {
            container.close()
            container = newContainer()
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (intent != null) startActivity(intent)
        }
    }
    private fun newContainer(): AppContainer {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        return AppContainer(
            androidDatabase(this),
            SettingsRepository(createPrefsStore(androidPrefsPath(this), scope), scope),
            HttpClient(OkHttp),
            feedbackEndpoint = BuildConfig.FEEDBACK_ENDPOINT.takeIf { it.isNotEmpty() },
        )
    }
    private val containerLock = Any()
    private var currentContainer by mutableStateOf<AppContainer?>(null)
    var container: AppContainer
        get() = synchronized(containerLock) { currentContainer ?: newContainer().also { currentContainer = it } }
        private set(value) { synchronized(containerLock) { currentContainer = value } }

}
class MainActivity : ComponentActivity() {
    private var request by mutableStateOf<AppOpenRequest?>(null)
    private var incomingFileJob: Job? = null
    private var localeSyncJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readIntent(intent)
        setContent {
            App((application as ZabankhanApp).container, request, onAppLocaleSelected = ::applyAppLocale) {
                request = null
            }
        }
    }
    override fun onResume() {
        super.onResume()
        syncAppLocale()
        DriveSyncLifecycle.onAppActive((application as ZabankhanApp).container)
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        syncAppLocale()
    }

    private fun applyAppLocale(code: String) {
        if (Build.VERSION.SDK_INT < 33) return
        val manager = getSystemService(LocaleManager::class.java) ?: return
        val locales = LocaleList.forLanguageTags(code.takeUnless { it == "system" }.orEmpty())
        if (manager.applicationLocales != locales) manager.applicationLocales = locales
        getPreferences(MODE_PRIVATE).edit().putBoolean("platform_locale_initialized", true).apply()
    }

    private fun syncAppLocale() {
        if (Build.VERSION.SDK_INT < 33) return
        val manager = getSystemService(LocaleManager::class.java) ?: return
        val repository = (application as ZabankhanApp).container.settings
        localeSyncJob?.cancel()
        localeSyncJob = lifecycleScope.launch {
            val saved = repository.settings.first().uiLang
            val locales = manager.applicationLocales
            val prefs = getPreferences(MODE_PRIVATE)
            // Import a saved selection once when moving from Android 12 or earlier.
            if (locales.isEmpty && saved != "system" && !prefs.getBoolean("platform_locale_initialized", false)) {
                applyAppLocale(saved)
            } else {
                val code = parseUiLang(locales[0]?.language)
                if (code != saved) repository.setUiLang(code)
                if (!prefs.getBoolean("platform_locale_initialized", false)) {
                    prefs.edit().putBoolean("platform_locale_initialized", true).apply()
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            val container = (application as ZabankhanApp).container
            AutoBackup.onAppBackgrounded(container)
            DriveSyncLifecycle.onAppBackgrounded(container)
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }
    private fun readIntent(intent: Intent?) {
        incomingFileJob?.cancel()
        val uri = incomingTextUri(intent)
        val sharedPdf = intent?.type == "application/pdf"
        val sharedEpub = intent?.type == "application/epub+zip"
        val fileShare = uri != null && (sharedPdf || sharedEpub || intent?.action == Intent.ACTION_VIEW || intent?.type?.startsWith("text/") == true)
        val sharedVideo = intent?.dataString?.let(com.ziaee.zabankhan.watch.YoutubeUrl::videoId)
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> if (intent.type == "text/plain") intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        }
        val base = when {
            intent?.getBooleanExtra("open_review", false) == true -> AppOpenRequest(review = true, id = android.os.SystemClock.elapsedRealtime())
            sharedVideo != null -> AppOpenRequest(youtubeVideoId = sharedVideo, id = android.os.SystemClock.elapsedRealtime())
            !text.isNullOrBlank() -> AppOpenRequest(text = text, id = android.os.SystemClock.elapsedRealtime())
            else -> null
        }
        request = if (fileShare) null else base
        if (fileShare) incomingFileJob = lifecycleScope.launch {
            val picked = try { withContext(Dispatchers.IO) { copyPickedFile(this@MainActivity, uri!!, if (sharedPdf) listOf(FileKind.PDF) else if (sharedEpub) listOf(FileKind.EPUB) else listOf(FileKind.TEXT)) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
            request = AppOpenRequest(file = picked, importFailed = picked == null, id = android.os.SystemClock.elapsedRealtime())
        }
        intent?.removeExtra("open_review")
        intent?.removeExtra(Intent.EXTRA_TEXT)
        intent?.removeExtra(Intent.EXTRA_PROCESS_TEXT)
        intent?.removeExtra(Intent.EXTRA_STREAM)
        intent?.data = null
        intent?.clipData = null
    }

}

internal fun incomingTextUri(intent: Intent?): android.net.Uri? {
    if (intent == null) return null
    if (intent.action == Intent.ACTION_SEND) {
        val stream = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            else legacyStream(intent)
        return stream ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
    }
    return intent.data?.takeIf { intent.action == Intent.ACTION_VIEW && it.scheme == "content" || it.scheme == "file" }
}

@Suppress("DEPRECATION")
private fun legacyStream(intent: Intent): android.net.Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM) as? android.net.Uri
