package com.ziaee.zabankhan.assistant

import com.ziaee.zabankhan.data.AppDatabase
import com.ziaee.zabankhan.data.CacheEntry
import com.ziaee.zabankhan.data.nowMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

/** Days until saved feedback is deleted; 0 keeps it. */
val feedbackCacheDayChoices = listOf(0, 30, 90)

private const val DAY_MS = 24L * 60 * 60 * 1000

/** The newest feedback on a task and the [text] it was given for, which the learner may have changed since. */
@Serializable
data class LastFeedback(val text: String, val feedback: String, val provider: AssistantProvider)

/** Feedback of the cloud model, kept because asking again costs money. It stays out of backups. */
class FeedbackCache(private val database: AppDatabase) {
    private val dao get() = database.cache()

    suspend fun get(key: String): String? = dao.get(key)
    suspend fun put(key: String, feedback: String) = dao.put(CacheEntry(key, feedback))

    /** Goes up when [putLast] saves, so that every place showing the task shows its new feedback. */
    val lastSaved = MutableStateFlow(0)
    suspend fun last(languageCode: String?, taskId: String): LastFeedback? =
        dao.get(lastKey(languageCode, taskId))?.let { runCatching { Json.decodeFromString<LastFeedback>(it) }.getOrNull() }
    suspend fun putLast(languageCode: String?, taskId: String, feedback: LastFeedback) {
        dao.put(CacheEntry(lastKey(languageCode, taskId), Json.encodeToString(feedback)))
        lastSaved.update { it + 1 }
    }
    private fun lastKey(languageCode: String?, taskId: String) = "feedback:${languageCode ?: "any"}:last:$taskId"

    suspend fun sizeBytes(): Long = dao.feedbackBytes()
    suspend fun clear() = dao.deleteFeedbackBefore(Long.MAX_VALUE)
    suspend fun deleteOld(days: Int, now: Long = nowMs()) { if (days > 0) dao.deleteFeedbackBefore(now - days * DAY_MS) }
}

/** The same text, task, feedback language ([system] holds both) and model give the same key. */
internal fun feedbackCacheKey(languageCode: String?, model: String, system: String, user: String): String =
    "feedback:${languageCode ?: "any"}:" + listOf(model, system, user).joinToString("") { "${it.length}:$it" }.encodeUtf8().sha256().hex()
