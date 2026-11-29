package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

private const val AUDIO_BASE = "https://ziaeemehr.github.io/zabankhan-learn/audio"
private val audioFiles = FileSystem.SYSTEM
private val audioJson = Json { ignoreUnknownKeys = true }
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

internal fun lessonTurnAudioPath(lesson: DialoguePreviewLesson, turnId: String): String? {
    if (!audioPathSegment.matches(lesson.id) || !audioPathSegment.matches(turnId) || lesson.turns.none { it.id == turnId }) return null
    val path = appLessonAudioRoot() / lesson.id / "$turnId.mp3"
    return path.toString().takeIf { audioFiles.metadataOrNull(path)?.isRegularFile == true }
}

internal fun isLessonAudioDownloaded(lesson: DialoguePreviewLesson): Boolean =
    lesson.turns.all { lessonTurnAudioPath(lesson, it.id) != null }

internal suspend fun downloadLevelAudio(
    http: HttpClient,
    root: Path,
    level: String,
    lessons: List<DialoguePreviewLesson>,
    onProgress: (Float) -> Unit,
) {
    val base = "$AUDIO_BASE/${level.lowercase()}"
    val byLesson = parseLevelAudioManifest(fetchLessonAudio(http, "$base/manifest.json").decodeToString(), level)
    val lessonsById = lessons.associateBy { it.id }
    require(byLesson.all { (id, clips) ->
        val turns = lessonsById[id]?.turns?.map { it.id }?.toSet().orEmpty()
        clips.all { it.turn in turns }
    })
    val clips = byLesson.values.flatten()
    onProgress(0f)
    clips.forEachIndexed { index, clip ->
        val directory = root / clip.lesson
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

internal fun deleteLevelAudio(root: Path, lessonIds: Set<String>) {
    lessonIds.filter(audioPathSegment::matches).forEach { audioFiles.deleteRecursively(root / it) }
}

private suspend fun fetchLessonAudio(http: HttpClient, url: String): ByteArray {
    val response = http.get(url)
    check(response.status == HttpStatusCode.OK)
    return response.bodyAsBytes()
}
