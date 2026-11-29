package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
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

@Serializable
internal data class LearningPackCatalog(val schemaVersion: Int, val packs: List<LearningPackEntry>) {
    init { require(schemaVersion == 1) }

    fun newestFor(level: String) = packs.filter { it.level.equals(level, ignoreCase = true) }.maxByOrNull { it.version }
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
) {
    init {
        require(level.uppercase() in learningLevels && version > 0 && bytes > 0 && units > 0 && lessons > 0)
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
) {
    fun asDialogueUnit() = DialoguePreviewUnit(id, level, titleFr, titleFa, order, "remote-pack", cover)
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
        return json.decodeFromString(response.bodyAsBytes().decodeToString())
    }

    suspend fun downloadLevel(
        level: String,
        catalog: LearningPackCatalog? = null,
        onAudioProgress: (Float) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        writes.withLock {
            val entry = requireNotNull((catalog ?: fetchCatalog()).newestFor(level))
            if ((installedFiles(level).maxOrNull() ?: 0) > entry.version) return@withLock
            val target = installedFile(level, entry.version)
            val bytes = if (storage.exists(target)) storage.read(target) else null
            val cached = bytes?.let { runCatching { verifiedLearningPack(it, entry, json) }.getOrNull() }
            val bundle = cached ?: run {
                storage.delete(audioMarker(target))
                val response = http.get(CATALOG_BASE + entry.file)
                require(response.status == HttpStatusCode.OK) { "Learning pack request failed" }
                val payload = response.bodyAsBytes()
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
                downloadLevelAudio(http, audioRoot, level, bundle.lessons, onAudioProgress)
                storage.write(audioMarker(target), byteArrayOf())
            }
        }
    }

    suspend fun installation(level: String): LearningLevelInstallation? = withContext(Dispatchers.IO) {
        installedFiles(level).maxOrNull()?.let { version ->
            LearningLevelInstallation(version, storage.exists(audioMarker(installedFile(level, version))))
        }
    }

    suspend fun deleteLevel(level: String) = withContext(Dispatchers.IO) {
        require(level.uppercase() in learningLevels)
        writes.withLock {
            val targets = installedFiles(level).sorted().map { installedFile(level, it) }
            targets.forEach { storage.delete(audioMarker(it)) }
            val lessonIds = targets.flatMap { target ->
                readPackFile(storage, target)?.lessons.orEmpty().filter { it.level.equals(level, ignoreCase = true) }.map { it.id }
            }.toSet()
            deleteLevelAudio(audioRoot, lessonIds)
            targets.forEach { storage.delete(it) }
        }
    }

    fun readInstalled(level: String): DialoguePreviewBundle? = decodeInstalledLearningPack(level, storage)

    private fun installedFiles(level: String) = installedLearningPackVersions(level, storage)

    companion object {
        fun app(http: HttpClient) = LearningPackRepository(
            http,
            OkioLearningPackStorage("${AppFiles.filesDir}/dataset_packs/learning/packs".toPath()),
            appLessonAudioRoot(),
        )
    }
}

private fun installedFile(level: String, version: Int) = "${level.lowercase()}-v$version.json"

private fun audioMarker(packFile: String) = "$packFile.audio"

private fun installedLearningPackVersions(level: String, storage: LearningPackStorage): List<Int> =
    storage.list().mapNotNull { name ->
        val version = name.substringAfter("-v").removeSuffix(".json").toIntOrNull()
        version?.takeIf { it > 0 && name == installedFile(level, it) }
    }

internal fun verifiedLearningPack(bytes: ByteArray, entry: LearningPackEntry, json: Json = strictJson): DialoguePreviewBundle {
    require(bytes.size.toLong() == entry.bytes)
    require(bytes.toByteString().sha256().hex() == entry.sha256)
    val body = json.decodeFromString<LearningPackBody>(bytes.decodeToString())
    val bundle = DialoguePreviewBundle(body.units.map { it.asDialogueUnit() }, body.lessons)
    require(bundle.units.size == entry.units && bundle.lessons.size == entry.lessons)
    require(bundle.units.all { it.level.equals(entry.level, ignoreCase = true) })
    return bundle
}

internal val learningPackHttp = HttpClient()
internal val appLearningPackRepository by lazy { LearningPackRepository.app(learningPackHttp) }

internal suspend fun readInstalledLearningPack(level: String): DialoguePreviewBundle? = withContext(Dispatchers.IO) {
    try {
        appLearningPackRepository.readInstalled(level)
    } catch (_: Exception) {
        null
    }
}

internal fun decodeInstalledLearningPack(level: String, storage: LearningPackStorage): DialoguePreviewBundle? =
    installedLearningPackVersions(level, storage).maxOrNull()?.let { readPackFile(storage, installedFile(level, it)) }

private fun readPackFile(storage: LearningPackStorage, name: String): DialoguePreviewBundle? = runCatching {
    val body = strictJson.decodeFromString<LearningPackBody>(storage.read(name).decodeToString())
    DialoguePreviewBundle(body.units.map { it.asDialogueUnit() }, body.lessons)
}.getOrNull()
