package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.DebugPilot
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

private const val CATALOG_URL = "https://ziaeemehr.github.io/zabankhan-learn/catalog.json"
private const val CATALOG_BASE = "https://ziaeemehr.github.io/zabankhan-learn/"
internal val learningPackLanguageCode = Regex("[a-z]{2,8}(-[a-z0-9]{1,8})*")

@Serializable
internal data class LearningPackCatalog(val schemaVersion: Int, val packs: List<LearningPackEntry>) {
    init { require(schemaVersion == 1) }

    fun newestFor(language: String, level: String) = packs
        .filter { it.language == language && it.level.equals(level, ignoreCase = true) }
        .maxByOrNull { it.version }
}

@Serializable
internal data class LearningPackEntry(
    val level: String,
    val version: Int,
    val file: String,
    val sha256: String,
    val bytes: Long,
    val units: Int,
    val lessons: Int,
    val audioBytes: Long = 0,
    val language: String,
) {
    init {
        require(level.uppercase() in learningLevels && version > 0 && bytes > 0 && units > 0 && lessons > 0)
        require(learningPackLanguageCode.matches(language))
        require(audioBytes >= 0 && audioBytes <= Long.MAX_VALUE - bytes)
        require(file.isNotBlank() && !file.startsWith('/') && file.split('/').none { it == ".." })
        require(sha256.length == 64 && sha256.all { it in '0'..'9' || it in 'a'..'f' })
    }
}

@Serializable
internal data class LearningPackBody(val units: List<LearningPackUnit>, val lessons: List<DialoguePreviewLesson>)

@Serializable
internal data class LearningPackUnit(
    val id: String,
    val level: String,
    val titleFr: String,
    val titleFa: String,
    val order: Int,
    val cover: String? = null,
    // Source unit file in the content repo; packs embed lessons, so the app ignores it.
    val file: String? = null,
    val titleI18n: Map<String, String> = emptyMap(),
    val reviewQuestions: List<DialogueQuestion> = emptyList(),
    val assessmentQuestions: List<DialogueQuestion> = emptyList(),
    val midcourseQuestions: List<DialogueQuestion> = emptyList(),
) {
    fun asDialogueUnit() = DialoguePreviewUnit(
        id = id, level = level, titleFr = titleFr, titleFa = titleFa, order = order,
        file = "remote-pack", cover = cover, titleI18n = titleI18n,
        reviewQuestions = reviewQuestions, assessmentQuestions = assessmentQuestions, midcourseQuestions = midcourseQuestions,
    )
}

internal interface LearningPackStorage {
    fun exists(path: String): Boolean
    fun read(path: String): ByteArray
    fun write(path: String, bytes: ByteArray)
    fun move(source: String, target: String)
    fun delete(path: String)
    fun list(): List<String>
}

private class OkioLearningPackStorage(private val root: Path) : LearningPackStorage {
    private val fs = FileSystem.SYSTEM
    private fun resolve(relative: String) = root / relative
    override fun exists(path: String) = fs.exists(resolve(path))
    override fun read(path: String) = fs.read(resolve(path)) { readByteArray() }
    override fun write(path: String, bytes: ByteArray) {
        val target = resolve(path)
        fs.createDirectories(requireNotNull(target.parent))
        fs.write(target) { write(bytes) }
    }
    override fun move(source: String, target: String) = fs.atomicMove(resolve(source), resolve(target))
    override fun delete(path: String) { if (fs.exists(resolve(path))) fs.delete(resolve(path)) }
    override fun list(): List<String> = if (fs.exists(root)) fs.list(root).map { it.name } else emptyList()
}

internal data class LearningLevelInstallation(val version: Int, val audioComplete: Boolean)

internal class LearningPackRepository(
    private val http: HttpClient,
    private val storage: LearningPackStorage,
    private val audioRoot: Path,
    private val json: Json = strictJson,
) {
    private val writes = Mutex()

    suspend fun fetchCatalog(): LearningPackCatalog {
        val response = http.get(CATALOG_URL)
        require(response.status == HttpStatusCode.OK) { "Learning catalog request failed" }
        val remote = json.decodeFromString<LearningPackCatalog>(response.bodyAsBytes().decodeToString())
        val pilot = DebugPilot.read("pilot/catalog-en.json") ?: return remote
        return remote.copy(packs = remote.packs + json.decodeFromString<LearningPackCatalog>(pilot.decodeToString()).packs)
    }

    suspend fun downloadLevel(
        language: String,
        level: String,
        catalog: LearningPackCatalog? = null,
        onAudioProgress: (Float) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        writes.withLock {
            val entry = requireNotNull((catalog ?: fetchCatalog()).newestFor(language, level))
            val installed = installedLearningPackFiles(language, level, storage).firstOrNull()
            if (installed != null && installed.version > entry.version) return@withLock
            // Debug pilot pack: bundled bytes, still sha256/size verified below; no audio exists yet.
            val pilotPack = DebugPilot.read("pilot/${entry.file.substringAfterLast('/')}")
            val cached = installed?.takeIf { it.version == entry.version }?.let {
                runCatching { verifiedLearningPack(storage.read(it.name), entry, json) }.getOrNull()
            }
            val target = if (cached != null) {
                installed.name
            } else {
                "$language-${level.lowercase()}-v${entry.version}.json"
            }
            val bundle = cached ?: run {
                storage.delete(audioMarker(target))
                val payload = pilotPack ?: http.get(CATALOG_BASE + entry.file).let {
                    require(it.status == HttpStatusCode.OK) { "Learning pack request failed" }
                    it.bodyAsBytes()
                }
                val verified = verifiedLearningPack(payload, entry, json)
                val temp = "$target.tmp"
                try {
                    storage.write(temp, payload)
                    storage.move(temp, target)
                } finally {
                    storage.delete(temp)
                }
                verified
            }
            if (!storage.exists(audioMarker(target))) {
                if (pilotPack == null) downloadLevelAudio(http, audioRoot, language, level, bundle.lessons, onAudioProgress)
                storage.write(audioMarker(target), byteArrayOf())
            }
        }
    }

    suspend fun installation(language: String, level: String): LearningLevelInstallation? = withContext(Dispatchers.IO) {
        installedLearningPackFiles(language, level, storage).firstOrNull()?.let { file ->
            LearningLevelInstallation(file.version, storage.exists(audioMarker(file.name)))
        }
    }

    suspend fun deleteLevel(language: String, level: String) = withContext(Dispatchers.IO) {
        writes.withLock {
            val targets = installedLearningPackFiles(language, level, storage)
            targets.forEach { storage.delete(audioMarker(it.name)) }
            val lessonIds = targets.flatMap { file ->
                readPackFile(storage, file.name, language, level)?.lessons.orEmpty().map { it.id }
            }.toSet()
            deleteLevelAudio(audioRoot, language, level, lessonIds)
            targets.forEach { storage.delete(it.name) }
        }
    }

    fun readInstalled(language: String, level: String): DialoguePreviewBundle? =
        decodeInstalledLearningPack(language, level, storage)

    companion object {
        fun app(http: HttpClient) = LearningPackRepository(
            http,
            OkioLearningPackStorage("${AppFiles.filesDir}/dataset_packs/learning/packs".toPath()),
            appLessonAudioRoot(),
        )
    }
}

private fun audioMarker(packFile: String) = "$packFile.audio"

private data class InstalledLearningPackFile(val name: String, val version: Int, val legacy: Boolean)

private fun installedLearningPackFiles(language: String, level: String, storage: LearningPackStorage): List<InstalledLearningPackFile> {
    require(learningPackLanguageCode.matches(language) && level.uppercase() in learningLevels)
    val legacyPrefix = "${level.lowercase()}-v"
    val prefix = "$language-$legacyPrefix"
    return storage.list().mapNotNull { name ->
        if (!name.endsWith(".json")) return@mapNotNull null
        val legacy = language == Languages.FRENCH.code && name.startsWith(legacyPrefix)
        val filePrefix = if (legacy) legacyPrefix else prefix
        if (!name.startsWith(filePrefix)) return@mapNotNull null
        val version = name.removePrefix(filePrefix).removeSuffix(".json").toIntOrNull()
        if (version == null || version <= 0 || name != "$filePrefix$version.json") return@mapNotNull null
        InstalledLearningPackFile(name, version, legacy)
    }.sortedWith(compareByDescending<InstalledLearningPackFile> { it.version }.thenBy { it.legacy })
}

internal fun verifiedLearningPack(bytes: ByteArray, entry: LearningPackEntry, json: Json = strictJson): DialoguePreviewBundle {
    require(bytes.size.toLong() == entry.bytes)
    require(bytes.toByteString().sha256().hex() == entry.sha256)
    val body = json.decodeFromString<LearningPackBody>(bytes.decodeToString())
    val bundle = DialoguePreviewBundle(body.units.map { it.asDialogueUnit() }, body.lessons)
    require(bundle.units.size == entry.units && bundle.lessons.size == entry.lessons)
    require(bundle.matchesPack(entry.language, entry.level))
    return bundle
}

internal val learningPackHttp = HttpClient()
internal val appLearningPackRepository by lazy { LearningPackRepository.app(learningPackHttp) }

internal suspend fun readInstalledLearningPack(language: String, level: String): DialoguePreviewBundle? = withContext(Dispatchers.IO) {
    try {
        appLearningPackRepository.readInstalled(language, level)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

internal fun decodeInstalledLearningPack(language: String, level: String, storage: LearningPackStorage): DialoguePreviewBundle? =
    installedLearningPackFiles(language, level, storage).firstNotNullOfOrNull {
        readPackFile(storage, it.name, language, level)
    }

private fun readPackFile(storage: LearningPackStorage, name: String, language: String, level: String): DialoguePreviewBundle? = runCatching {
    val body = strictJson.decodeFromString<LearningPackBody>(storage.read(name).decodeToString())
    DialoguePreviewBundle(body.units.map { it.asDialogueUnit() }, body.lessons)
        .takeIf { it.matchesPack(language, level) }
}.getOrNull()

private fun DialoguePreviewBundle.matchesPack(language: String, level: String): Boolean =
    units.all { it.level.equals(level, ignoreCase = true) } && lessons.all { it.targetLanguage == language }
