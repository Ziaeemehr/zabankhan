package com.ziaee.zabankhan.assistant

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath

@Serializable
data class StoredChatMessage(
    val user: Boolean, val text: String, val providerLabel: String = "", val cloud: Boolean = false, val error: String? = null,
)

@Serializable
data class StoredChatThread(val key: String, val updated: Long, val messages: List<StoredChatMessage>)

/** Pure thread-table rules, kept apart from IO so they can be unit tested. */
fun upsertChatThread(
    threads: List<StoredChatThread>, key: String, messages: List<StoredChatMessage>, now: Long,
    maxMessages: Int = 40, maxThreads: Int = 30,
): List<StoredChatThread> {
    val rest = threads.filterNot { it.key == key }
    if (messages.isEmpty()) return rest
    return (rest + StoredChatThread(key, now, messages.takeLast(maxMessages))).sortedByDescending { it.updated }.take(maxThreads)
}

/** One JSON file in app files dir; a missing or corrupt file reads as empty. */
class AssistantChatStore(private val path: String, private val now: () -> Long) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var cache: List<StoredChatThread>? = null

    private fun readFile(): List<StoredChatThread> = runCatching {
        val file = path.toPath()
        if (!FileSystem.SYSTEM.exists(file)) emptyList()
        else json.decodeFromString<List<StoredChatThread>>(FileSystem.SYSTEM.read(file) { readUtf8() })
    }.getOrDefault(emptyList())

    private suspend fun update(change: (List<StoredChatThread>) -> List<StoredChatThread>) = lock.withLock {
        withContext(Dispatchers.IO) {
            val next = change(cache ?: readFile())
            cache = next
            runCatching {
                val file = path.toPath()
                val tmp = "$path.tmp".toPath()
                FileSystem.SYSTEM.write(tmp) { writeUtf8(json.encodeToString(next)) }
                FileSystem.SYSTEM.atomicMove(tmp, file)
            }
        }
    }

    suspend fun load(threadKey: String): List<StoredChatMessage> = lock.withLock {
        withContext(Dispatchers.IO) {
            val all = cache ?: readFile().also { cache = it }
            all.firstOrNull { it.key == threadKey }?.messages.orEmpty()
        }
    }

    suspend fun save(threadKey: String, messages: List<StoredChatMessage>) { update { upsertChatThread(it, threadKey, messages, now()) } }
    suspend fun clear(threadKey: String) { update { upsertChatThread(it, threadKey, emptyList(), now()) } }

    suspend fun clearAll(threadKeys: Set<String>) {
        if (threadKeys.isNotEmpty()) update { threads -> threads.filterNot { it.key in threadKeys } }
    }

    /** For dismiss: the sheet scope is already cancelled then, so write from the store's own scope. */
    fun saveInBackground(threadKey: String, messages: List<StoredChatMessage>) {
        // Launches can run out of order; a numbered snapshot never overwrites a newer one.
        val number = (requested[threadKey] ?: 0L) + 1
        requested[threadKey] = number
        scope.launch { update { threads ->
            if (number < (written[threadKey] ?: 0L)) threads
            else { written[threadKey] = number; upsertChatThread(threads, threadKey, messages, now()) }
        } }
    }
    private val requested = mutableMapOf<String, Long>() // only touched on the main thread
    private val written = mutableMapOf<String, Long>() // only touched under lock
}
