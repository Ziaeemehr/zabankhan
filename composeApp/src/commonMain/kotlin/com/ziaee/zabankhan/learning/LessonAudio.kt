package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.speech.SpokenParagraph
import com.ziaee.zabankhan.ui.reader.BlockType
import com.ziaee.zabankhan.ui.reader.LESSON_TURN_SEPARATOR
import com.ziaee.zabankhan.ui.reader.LessonSection
import com.ziaee.zabankhan.ui.reader.Paragraph
import com.ziaee.zabankhan.ui.reader.speakerEnd
import io.ktor.client.HttpClient
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

private val audioFiles = FileSystem.SYSTEM
private val audioJson = Json { ignoreUnknownKeys = true }
/** The lessons that come with the app bring their recordings too: one reading voice would give every character the same voice. */
internal val bundledAudioLessons = setOf("fr.a1.meeting", "fr.a1.family")
private val audioPathSegment = Regex("[A-Za-z0-9_][A-Za-z0-9._-]*")

@Serializable
private data class LevelAudioManifest(val level: String, val clips: List<LessonAudioClip>)

@Serializable
internal data class LessonAudioClip(
    val lesson: String,
    val turn: String,
    val file: String,
    val bytes: Long,
    val sha256: String,
)

internal fun parseLevelAudioManifest(manifest: String, level: String): Map<String, List<LessonAudioClip>> {
    val parsed = audioJson.decodeFromString<LevelAudioManifest>(manifest)
    require(parsed.level.equals(level, ignoreCase = true))
    val clips = parsed.clips
    require(clips.all { clip ->
        val segments = clip.file.split('/')
        audioPathSegment.matches(clip.lesson) && audioPathSegment.matches(clip.turn) &&
            segments.size <= 2 && segments.all(audioPathSegment::matches) && clip.file.endsWith(".mp3")
    })
    require(clips.distinctBy { it.lesson to it.turn }.size == clips.size)
    return clips.groupBy { it.lesson }
}

internal fun verifyLessonAudioClip(bytes: ByteArray, clip: LessonAudioClip) {
    require(bytes.isNotEmpty() && bytes.size.toLong() == clip.bytes)
    require(bytes.toByteString().sha256().hex() == clip.sha256)
}

internal fun appLessonAudioRoot() = AppFiles.filesDir.toPath() / "learning" / "audio"

internal suspend fun lessonTurnAudioPath(lesson: DialoguePreviewLesson, turnId: String): String? {
    if (!audioPathSegment.matches(lesson.id) || !audioPathSegment.matches(turnId) || lesson.turns.none { it.id == turnId }) return null
    val language = lesson.targetLanguage
    if (!learningPackLanguageCode.matches(language)) return null
    val root = appLessonAudioRoot()
    val path = levelAudioDirectory(root, language, lesson.level) / lesson.id / "$turnId.mp3"
    if (audioFiles.metadataOrNull(path)?.isRegularFile == true) return path.toString()
    if (language != Languages.FRENCH.code) return null
    val legacy = root / lesson.id / "$turnId.mp3"
    if (audioFiles.metadataOrNull(legacy)?.isRegularFile == true) return legacy.toString()
    if (lesson.id !in bundledAudioLessons) return null
    val clip = "${lesson.id}.$turnId.mp3"
    return bundledClipPath("files/learning/audio/$clip", "lesson-audio/$clip")
}

internal suspend fun isLessonAudioDownloaded(lesson: DialoguePreviewLesson): Boolean =
    lesson.turns.all { lessonTurnAudioPath(lesson, it.id) != null }

internal fun lessonPlaybackQueue(
    parts: List<Paragraph>,
    grammarExamples: List<String>,
    recordedTurns: Map<Int, String> = emptyMap(),
): List<SpokenParagraph> {
    val exampleBlocks = grammarExamples.mapTo(mutableSetOf()) { "- $it" }
    var section: LessonSection? = null
    return parts.mapIndexed { index, part ->
        val block = part.block
        if (block.type == BlockType.HEADER && block.headerLevel <= 2) section = block.lessonHeading
        val start = when (section) {
            LessonSection.OBJECTIVE -> 0.takeIf { block.type == BlockType.PARAGRAPH }
            LessonSection.DIALOGUE -> block.speakerEnd?.plus(LESSON_TURN_SEPARATOR.length)
            LessonSection.VOCABULARY -> 0.takeIf { block.type == BlockType.LIST_ITEM }
            LessonSection.GRAMMAR -> 0.takeIf { block.type == BlockType.LIST_ITEM && part.displayedMarkdown in exampleBlocks }
            else -> null
        }
        // Keep document indices and offsets even for blocks absent from playback.
        if (start == null) return@mapIndexed SpokenParagraph("", part.offset)
        val spoken = block.plainText.substring(start)
        if (!isLessonSpeechText(spoken)) SpokenParagraph("", part.offset)
        else SpokenParagraph(spoken, part.offset, part.sourceOffsets.drop(start), recordedTurns[index],
            playbackStart = part.offset)
    }
}

internal fun isLessonSpeechText(text: String): Boolean = text.isNotBlank() && text.none { char ->
    char in '\u0600'..'\u06FF' || char in '\u0750'..'\u077F' ||
        char in '\uFB50'..'\uFDFF' || char in '\uFE70'..'\uFEFF'
}

internal suspend fun downloadLevelAudio(
    http: HttpClient,
    root: Path,
    language: String,
    level: String,
    lessons: List<DialoguePreviewLesson>,
    audioBase: String,
    onProgress: (Float) -> Unit,
) {
    require(learningPackLanguageCode.matches(language) && level.uppercase() in learningLevels)
    val legacyBase = "$audioBase/${level.lowercase()}"
    var base = "$audioBase/$language/${level.lowercase()}"
    var response = http.get("$base/manifest.json") { expectSuccess = false }
    if (language == Languages.FRENCH.code && response.status == HttpStatusCode.NotFound) {
        base = legacyBase
        response = http.get("$base/manifest.json") { expectSuccess = false }
    }
    if (language != Languages.FRENCH.code && response.status == HttpStatusCode.NotFound) {
        // No recordings published for this level: its lessons are read by the chosen voice.
        // French levels all have recordings, so there a 404 is a passing fault and must stay retryable.
        onProgress(1f)
        return
    }
    check(response.status == HttpStatusCode.OK)
    val byLesson = parseLevelAudioManifest(response.bodyAsBytes().decodeToString(), level)
    val lessonsById = lessons.associateBy { it.id }
    require(byLesson.all { (id, clips) ->
        val turns = lessonsById[id]?.turns?.map { it.id }?.toSet().orEmpty()
        clips.all { it.turn in turns }
    })
    val clips = byLesson.values.flatten()
    onProgress(0f)
    clips.forEachIndexed { index, clip ->
        val directory = levelAudioDirectory(root, language, level) / clip.lesson
        val target = directory / "${clip.turn}.mp3"
        val cached = audioFiles.metadataOrNull(target)?.size == clip.bytes && runCatching {
            verifyLessonAudioClip(audioFiles.read(target) { readByteArray() }, clip)
        }.isSuccess
        if (!cached) {
            val bytes = fetchLessonAudio(http, "$base/${clip.file}")
            verifyLessonAudioClip(bytes, clip)
            audioFiles.createDirectories(directory)
            val temp = directory / "${clip.turn}.mp3.tmp"
            try {
                audioFiles.write(temp) { write(bytes) }
                audioFiles.atomicMove(temp, target)
            } finally {
                audioFiles.delete(temp)
            }
        }
        onProgress((index + 1f) / clips.size)
    }
}

// Legacy lesson IDs cannot start with a dot.
private fun levelAudioDirectory(root: Path, language: String, level: String) =
    root / ".levels" / language / level.lowercase()

internal fun deleteLevelAudio(root: Path, language: String, level: String, lessonIds: Set<String>) {
    audioFiles.deleteRecursively(levelAudioDirectory(root, language, level))
    if (language == Languages.FRENCH.code) {
        lessonIds.filter(audioPathSegment::matches).forEach { audioFiles.deleteRecursively(root / it) }
    }
}

private suspend fun fetchLessonAudio(http: HttpClient, url: String): ByteArray {
    val response = http.get(url)
    check(response.status == HttpStatusCode.OK)
    return response.bodyAsBytes()
}
