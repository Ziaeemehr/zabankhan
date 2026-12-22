package com.ziaee.zabankhan.assistant

import android.app.ActivityManager
import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.ziaee.zabankhan.speech.speechContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

private class AndroidOfflineAssistant(private val context: Context) : OfflineAssistant {
    override val models = offlineModels
    private val directory = File(context.filesDir, "assistant")
    private fun modelFile(model: OfflineModel) = File(directory, model.url.substringAfterLast('/'))
    private fun partFile(model: OfflineModel) = File(directory, "${model.url.substringAfterLast('/')}.part")
    private fun ready(model: OfflineModel) = modelFile(model).isFile && modelFile(model).length() > model.sizeBytes * 77 / 100
    override val deviceRamBytes: Long = runCatching {
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        memory.totalMem
    }.getOrDefault(0L)
    override val isSupported = deviceRamBytes >= (models.minOfOrNull { it.minRamBytes } ?: Long.MAX_VALUE)
    private val mutableStates = MutableStateFlow(models.associate { it.id to initialState(it) })
    override val modelStates = mutableStates.asStateFlow()
    private val activeMutable = MutableStateFlow(models.firstOrNull { initialState(it) == AssistantState.Ready })
    override val activeModel = activeMutable.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()
    private val locks = models.associate { it.id to Mutex() }
    private val engineMutex = Mutex()
    private var engine: Engine? = null
    private var engineModelId: String? = null
    private var idleJob: Job? = null
    private fun initialState(model: OfflineModel): AssistantState = if (ready(model)) AssistantState.Ready else AssistantState.NotInstalled
    override val state = combine(modelStates, activeModel) { states, active ->
        states[active?.id] ?: models.firstOrNull()?.let { states[it.id] } ?: AssistantState.NotInstalled
    }.stateIn(scope, SharingStarted.Eagerly, models.firstOrNull()?.let { modelStates.value[it.id] } ?: AssistantState.NotInstalled)

    private fun update(model: OfflineModel, state: AssistantState) {
        // Called from the download thread, cancel and delete at once: keep the map update atomic.
        val states = mutableStates.updateAndGet { it + (model.id to state) }
        activeMutable.value = models.firstOrNull { (states[it.id] ?: AssistantState.NotInstalled) == AssistantState.Ready }
    }
    override fun download(modelId: String) {
        val model = models.firstOrNull { it.id == modelId } ?: return
        if (deviceRamBytes < model.minRamBytes) return
        synchronized(jobs) {
        if (jobs[modelId]?.isActive == true) return
        jobs[modelId] = scope.launch {
            update(model, AssistantState.Downloading((partFile(model).length().toFloat() / model.sizeBytes).coerceIn(0f, 1f)))
            try {
                locks.getValue(modelId).withLock { withContext(Dispatchers.IO) { downloadModel(model) } }
                check(ready(model)) { "Downloaded model is incomplete" }
                update(model, AssistantState.Ready)
            } catch (e: CancellationException) {
                update(model, AssistantState.NotInstalled)
                throw e
            } catch (e: Exception) { update(model, AssistantState.Error(e.message ?: "Model download failed")) }
        }
        }
    }
    private suspend fun downloadModel(model: OfflineModel) {
        directory.mkdirs()
        val file = modelFile(model)
        val part = partFile(model)
        var offset = part.length()
        val connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 60_000
            // Byte offsets and the exact-size check need the raw file, not a gzip stream.
            setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            connection.connect()
            // 416: the part file is already full size or larger than the file; start over.
            if (offset > 0 && connection.responseCode == 416) {
                connection.disconnect()
                check(part.delete() || !part.exists()) { "Unable to reset partial download" }
                return downloadModel(model)
            }
            if (offset > 0 && connection.responseCode != HttpURLConnection.HTTP_PARTIAL) offset = 0
            check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
            val known = connection.contentLengthLong > 0
            val expected = if (known) offset + connection.contentLengthLong else model.sizeBytes
            connection.inputStream.use { input ->
                RandomAccessFile(part, "rw").use { output ->
                    if (offset == 0L) output.setLength(0) else output.seek(offset)
                    val buffer = ByteArray(128 * 1024); var total = offset; var shown = -1
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val count = input.read(buffer); if (count < 0) break
                        output.write(buffer, 0, count); total += count
                        kotlinx.coroutines.currentCoroutineContext().ensureActive() // no progress after cancel/delete
                        val progress = (total.toFloat() / expected).coerceIn(0f, 1f)
                        if ((progress * 1000).toInt() != shown) { shown = (progress * 1000).toInt(); update(model, AssistantState.Downloading(progress)) }
                    }
                }
            }
            // A dropped connection can end the stream early without an error.
            check(if (known) part.length() == expected else part.length() > model.sizeBytes * 77 / 100) { "Downloaded model is incomplete" }
            check(part.renameTo(file)) { "Unable to install model file" }
        } finally { connection.disconnect() }
    }
    override fun cancelDownload(modelId: String) { synchronized(jobs) { jobs.remove(modelId) }?.cancel() }
    override fun delete(modelId: String) {
        val model = models.firstOrNull { it.id == modelId } ?: return
        cancelDownload(modelId)
        // Show it as removed now; the file goes once a running answer releases the engine.
        update(model, AssistantState.NotInstalled)
        scope.launch { engineMutex.withLock {
            if (engineModelId == modelId) closeEngine()
            locks.getValue(modelId).withLock { modelFile(model).delete(); partFile(model).delete(); update(model, AssistantState.NotInstalled) }
        } }
    }
    override fun ask(prompt: String): Flow<String> = flow {
        check(isSupported) { "Offline assistant requires more RAM" }
        val model = activeModel.value ?: throw IllegalStateException("Offline assistant model is not installed")
        check(ready(model)) { "Offline assistant model is not installed" }
        engineMutex.withLock {
            val activeEngine = loadEngine(model)
            val conversation = activeEngine.createConversation()
            try { conversation.sendMessageAsync(prompt).collect { message ->
                val chunk = message.contents.contents.joinToString("") { (it as? com.google.ai.edge.litertlm.Content.Text)?.text.orEmpty() }
                if (chunk.isNotEmpty()) emit(chunk)
            } } finally { conversation.close(); scheduleEngineClose() }
        }
    }.flowOn(Dispatchers.Default)
    private fun loadEngine(model: OfflineModel): Engine {
        idleJob?.cancel()
        if (engineModelId != model.id) closeEngine()
        engine?.let { return it }
        val loaded = try { createEngine(model, Backend.GPU()) } catch (_: Exception) { createEngine(model, Backend.CPU()) }
        engine = loaded; engineModelId = model.id; return loaded
    }
    private fun scheduleEngineClose() { idleJob?.cancel(); idleJob = scope.launch { delay(3 * 60 * 1000L); engineMutex.withLock { closeEngine() } } }
    private fun closeEngine() { idleJob?.cancel(); idleJob = null; engine?.close(); engine = null; engineModelId = null }
    private fun createEngine(model: OfflineModel, backend: Backend): Engine {
        val candidate = Engine(EngineConfig(modelPath = modelFile(model).absolutePath, backend = backend, cacheDir = context.cacheDir.absolutePath, maxNumTokens = 4096))
        return try { candidate.initialize(); candidate } catch (e: Exception) { candidate.close(); throw e }
    }
}
private val assistant by lazy { AndroidOfflineAssistant(speechContext.applicationContext) }
actual fun createOfflineAssistant(): OfflineAssistant = assistant
