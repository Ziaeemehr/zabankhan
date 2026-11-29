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

private const val CATALOG_URL = "https://ziaeemehr.github.io/zabankhan-learn/catalog.json"
private const val CATALOG_BASE = "https://ziaeemehr.github.io/zabankhan-learn/"

@Serializable
internal data class LearningPackCatalog(val schemaVersion: Int, val packs: List<LearningPackEntry>) {
    init { require(schemaVersion == 1) }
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
) {
    init {
        require(level.uppercase() in learningLevels && version > 0 && bytes > 0 && units > 0 && lessons > 0)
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

internal class LearningPackRepository(
    private val http: HttpClient,
    private val storage: LearningPackStorage,
    private val json: Json = strictJson,
) {
    suspend fun fetchCatalog(): LearningPackCatalog {
        val response = http.get(CATALOG_URL)
        require(response.status == HttpStatusCode.OK) { "Learning catalog request failed" }
        return json.decodeFromString(response.bodyAsBytes().decodeToString())
    }

    suspend fun refresh(): Boolean {
        var changed = false
        val catalog = fetchCatalog()
        catalog.packs.forEach { entry ->
            val target = installedFile(entry.level.uppercase(), entry.version)
            if (storage.exists(target)) return@forEach
            val bytes = http.get(CATALOG_BASE + entry.file).also {
                require(it.status == HttpStatusCode.OK) { "Learning pack request failed" }
            }.bodyAsBytes()
            verifiedLearningPack(bytes, entry, json)
            val temp = "$target.tmp"
            storage.write(temp, bytes)
            try {
                storage.move(temp, target)
            } catch (error: Throwable) {
                storage.delete(temp)
                throw error
            }
            changed = true
        }
        return changed
    }

    private fun installedFile(level: String, version: Int) = "${level.lowercase()}-v$version.json"

    companion object {
        fun app(http: HttpClient) = LearningPackRepository(
            http,
            OkioLearningPackStorage("${AppFiles.filesDir}/dataset_packs/learning/packs".toPath()),
        )
    }
}

internal fun verifiedLearningPack(bytes: ByteArray, entry: LearningPackEntry, json: Json = strictJson): DialoguePreviewBundle {
    require(bytes.size.toLong() == entry.bytes)
    require(bytes.toByteString().sha256().hex() == entry.sha256)
    val body = json.decodeFromString<LearningPackBody>(bytes.decodeToString())
    val bundle = DialoguePreviewBundle(body.units.map { it.asDialogueUnit() }, body.lessons)
    require(bundle.units.size == entry.units && bundle.lessons.size == entry.lessons)
    return bundle
}

internal val learningPackHttp = HttpClient()
private val appLearningPackRepository by lazy { LearningPackRepository.app(learningPackHttp) }

internal suspend fun refreshLearningPacks(): Boolean = try { appLearningPackRepository.refresh() } catch (error: kotlinx.coroutines.CancellationException) { throw error } catch (_: Exception) { false }

internal suspend fun readInstalledLearningPack(level: String): DialoguePreviewBundle? {
    return try {
        val storage = OkioLearningPackStorage("${AppFiles.filesDir}/dataset_packs/learning/packs".toPath())
        decodeInstalledLearningPack(level, storage)
    } catch (_: Exception) { null }
}

internal fun decodeInstalledLearningPack(level: String, storage: LearningPackStorage): DialoguePreviewBundle? {
    return storage.list().asSequence()
        .filter { it.startsWith("${level.lowercase()}-v") && it.endsWith(".json") }
        .mapNotNull { name -> name.substringAfter("-v").removeSuffix(".json").toIntOrNull()?.let { it to name } }
        .maxByOrNull { it.first }?.second?.let { name ->
            runCatching {
                val body = strictJson.decodeFromString<LearningPackBody>(storage.read(name).decodeToString())
                DialoguePreviewBundle(body.units.map { it.asDialogueUnit() }, body.lessons)
            }.getOrNull()
        }
}
