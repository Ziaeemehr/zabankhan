package com.ziaee.zabankhan.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.grammar.GrammarNote
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.watch.YoutubeUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A situation such as shopping. [tags] pick curated items, [units] pick lessons of the downloaded packs. */
@Serializable
internal data class TopicEntry(
    val id: String, val language: String, val icon: String, val titles: Map<String, String>,
    val tags: List<String> = emptyList(), val units: List<String> = emptyList(),
)

/** A video about one grammar note, from a channel that teaches the language. */
@Serializable
internal data class NoteVideo(val id: String, val title: String, val channel: String)

internal enum class TopicItemKind { LESSON, NOTE, VIDEO, WEBSITE, READING, PODCAST }

/** [key] marks the item as finished; the same video has one key wherever it is suggested. */
internal data class TopicItem(
    val key: String, val kind: TopicItemKind, val title: String, val why: String? = null, val channel: String? = null,
    val url: String? = null, val videoId: String? = null, val noteId: String? = null, val lesson: DialoguePreviewLesson? = null,
) {
    fun isDone(done: Set<String>, lessonScores: Map<String, Int>): Boolean =
        if (lesson != null) (lessonScores[lesson.id] ?: 0) >= lesson.questions.size.coerceAtLeast(1) else key in done
}

internal data class ResourceTopic(val id: String, val icon: String, val title: String, val grammar: Boolean, val items: List<TopicItem>)

private const val MAX_NOTE_LESSONS = 2
private const val GRAMMAR_PREFIX = "grammar."
private val topicJson = Json { ignoreUnknownKeys = true }

internal fun grammarTopicId(noteId: String) = GRAMMAR_PREFIX + noteId
internal fun videoKey(videoId: String) = "yt:$videoId"

internal fun parseTopics(json: String, language: String): List<TopicEntry> =
    topicJson.decodeFromString<List<TopicEntry>>(json).filter { it.language == language }

internal fun parseNoteVideos(json: String): Map<String, List<NoteVideo>> = topicJson.decodeFromString(json)

private fun localized(values: Map<String, String>, locale: String) = values[locale] ?: values["en"] ?: values.values.first()

private fun NoteVideo.toItem() = TopicItem(videoKey(id), TopicItemKind.VIDEO, title, channel = channel, videoId = id)

private fun DialoguePreviewLesson.toItem() = TopicItem("lesson:$id", TopicItemKind.LESSON, titleFr, lesson = this)

private fun KeepCandidate.toItem(locale: String): TopicItem {
    val video = if (kind == KeepKind.VIDEO) YoutubeUrl.videoId(url) else null
    val itemKind = when (kind) {
        KeepKind.VIDEO -> TopicItemKind.VIDEO
        KeepKind.PODCAST -> TopicItemKind.PODCAST
        KeepKind.READING, KeepKind.TELEGRAM -> TopicItemKind.READING
        KeepKind.WEBSITE -> TopicItemKind.WEBSITE
    }
    return TopicItem(video?.let(::videoKey) ?: url, itemKind, title, if (locale == "fa") whyFa else whyEn, url = url, videoId = video)
}

/** Topics of [level]: situations first, then one per grammar note that has videos. A topic of one item teaches too little to be listed. */
internal fun buildTopics(
    entries: List<TopicEntry>, curated: List<KeepCandidate>, lessons: List<DialoguePreviewLesson>,
    notes: List<GrammarNote>, noteVideos: Map<String, List<NoteVideo>>, language: String, level: String, locale: String,
): List<ResourceTopic> {
    val situations = entries.map { topic ->
        val items = lessons.filter { it.unitId in topic.units }.map { it.toItem() } +
            curated.filter { level in it.levels && it.tags.any(topic.tags::contains) }.map { it.toItem(locale) }
        ResourceTopic(topic.id, topic.icon, localized(topic.titles, locale), false, items.distinctBy { it.key })
    }.filter { it.items.size > 1 }
    val grammar = notes.filter { it.level == level }.mapNotNull { note ->
        val videos = noteVideos[note.id].orEmpty().ifEmpty { return@mapNotNull null }
        val title = if (locale == "fa") note.titleFa else note.titleLearning
        val items = listOf(TopicItem("note:$language:${note.id}", TopicItemKind.NOTE, note.titleLearning, noteId = note.id)) +
            videos.map { it.toItem() } + lessons.filter { note.id in it.suggestedGrammarNotes }.take(MAX_NOTE_LESSONS).map { it.toItem() }
        ResourceTopic(grammarTopicId(note.id), "grammar", title, true, items)
    }
    return situations + grammar
}

/** [bundle] tells which lessons of the path are still locked; null when the level is not downloaded. */
internal class LevelTopics(val topics: List<ResourceTopic>, val bundle: DialoguePreviewBundle?)

internal suspend fun loadTopics(language: String, level: String, locale: String): LevelTopics {
    val pack = LanguageDataPacks.load(language)
    val order = pack?.grammarIndex.orEmpty().flatMap { it.noteIds() }.withIndex().associate { it.value to it.index }
    val bundle = try { loadDialogueBundle(language, level) }
        catch (error: CancellationException) { throw error } catch (_: Exception) { null }
    val topics = buildTopics(
        parseTopics(learningFile("topics.json"), language), parseKeepItems(learningFile("keep-items.json"), language),
        bundle?.orderedLessons(language, level).orEmpty(),
        pack?.grammar.orEmpty().sortedBy { order[it.id] ?: Int.MAX_VALUE }, loadNoteVideos(language), language, level, locale,
    )
    return LevelTopics(topics, bundle)
}

/** The situation that [lesson] belongs to, if any. */
internal suspend fun topicOf(lesson: DialoguePreviewLesson): String? =
    parseTopics(learningFile("topics.json"), lesson.targetLanguage).firstOrNull { lesson.unitId in it.units }?.id

internal suspend fun learningFile(name: String) = Res.readBytes("files/learning/$name").decodeToString()

internal suspend fun loadNoteVideos(language: String): Map<String, List<NoteVideo>> =
    parseNoteVideos(Res.readBytes("files/$language/grammar/videos.json").decodeToString())

/** Videos that explain [noteIds], one of each note before a second of any. */
internal fun videosForNotes(noteIds: List<String>, videos: Map<String, List<NoteVideo>>, limit: Int): List<TopicItem> {
    val lists = noteIds.mapNotNull { videos[it] }
    return (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { index -> lists.mapNotNull { it.getOrNull(index) } }
        .distinctBy { it.id }.take(limit).map { it.toItem() }
}

internal data class ResourceProgress(
    val done: Set<String> = emptySet(), val levels: Map<String, String> = emptyMap(), val lastTopics: Map<String, String> = emptyMap(),
)

internal class ResourceProgressPrefs(private val store: DataStore<Preferences>) {
    val state: Flow<ResourceProgress> = store.data.map(::read).distinctUntilChanged()

    suspend fun setDone(key: String, done: Boolean) {
        store.edit { it[doneKey] = it[doneKey].orEmpty().let { old -> if (done) old + key else old - key } }
    }

    suspend fun setLevel(language: String, level: String) {
        require(level in learningLevels)
        store.edit { it[levelsKey] = Json.encodeToString(read(it).levels + (language to level)) }
    }

    /** The topic that the resources page offers to continue. */
    suspend fun setLastTopic(language: String, topic: String) {
        store.edit { it[topicsKey] = Json.encodeToString(read(it).lastTopics + (language to topic)) }
    }

    /** Backup restore: finished items of this device are kept beside those of the backup. */
    fun mergeInto(prefs: MutablePreferences, current: ResourceProgress) {
        prefs[doneKey] = prefs[doneKey].orEmpty() + current.done
    }

    private companion object {
        val doneKey = stringSetPreferencesKey("resources_done")
        val levelsKey = stringPreferencesKey("resources_levels")
        val topicsKey = stringPreferencesKey("resources_last_topics")

        fun decode(raw: String?): Map<String, String> =
            runCatching { Json.decodeFromString<Map<String, String>>(raw ?: "{}") }.getOrDefault(emptyMap())

        fun read(prefs: Preferences) = ResourceProgress(prefs[doneKey].orEmpty(), decode(prefs[levelsKey]), decode(prefs[topicsKey]))
    }
}
