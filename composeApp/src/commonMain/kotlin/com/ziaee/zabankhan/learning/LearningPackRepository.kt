package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.learnBase
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.resources.Res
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
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** English content is reviewed but not on the published site yet, so its files are read from this fixed commit. */
internal const val ENGLISH_CONTENT_BASE =
    "https://raw.githubusercontent.com/Ziaeemehr/zabankhan-learn/58639c3373cd31f433c8c931f5ab227f23c1d269/"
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
    @Transient val base: String = learnBase(language),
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
    private val json: Json = packJson,
    private val englishCatalog: suspend () -> ByteArray? = { Res.readBytes("files/en/learning/catalog.json") },
    private val fetchImage: suspend (String) -> Boolean = { downloadLessonImage(it) != null },
    private val deleteImage: (String) -> Unit = ::deleteLessonImage,
) {
    private val writes = Mutex()
    private val imageWrites = Mutex() // apart from [writes], so filling in pictures never holds up another download

    suspend fun fetchCatalog(language: String): LearningPackCatalog {
        val response = http.get(learnBase(language) + "catalog.json")
        require(response.status == HttpStatusCode.OK) { "Learning catalog request failed" }
        val remote = json.decodeFromString<LearningPackCatalog>(response.bodyAsBytes().decodeToString())
        val english = englishCatalog()?.let { json.decodeFromString<LearningPackCatalog>(it.decodeToString()).packs }.orEmpty()
        return remote.copy(packs = remote.packs + english.map { it.copy(base = ENGLISH_CONTENT_BASE) })
    }

    suspend fun downloadLevel(
        language: String,
        level: String,
        catalog: LearningPackCatalog? = null,
        onAudioProgress: (Float) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        writes.withLock {
            val entry = requireNotNull((catalog ?: fetchCatalog(language)).newestFor(language, level))
            val installed = installedLearningPackFiles(language, level, storage).firstOrNull()
            if (installed != null && installed.version > entry.version) return@withLock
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
                storage.delete(imageMarker(target))
                val payload = http.get(entry.base + entry.file).let {
                    require(it.status == HttpStatusCode.OK) { "Learning pack request failed" }
                    it.bodyAsBytes()
                }
                val verified = verifiedLearningPack(payload, entry, json)
                // A new version may have new pictures under the old names.
                if (installed != null) verified.remoteImages().forEach(deleteImage)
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
                downloadLevelAudio(http, audioRoot, language, level, bundle.lessons, entry.base + "audio", onAudioProgress)
                storage.write(audioMarker(target), byteArrayOf())
            }
        }
        completeImages(language, level)
    }

    /** Fetches the pictures a downloaded level still lacks. A failed one costs only itself and is tried again on the next call. */
    suspend fun completeImages(language: String, level: String) = withContext(Dispatchers.IO) {
        imageWrites.withLock {
            val file = installedLearningPackFiles(language, level, storage).firstOrNull()?.name ?: return@withLock
            if (!storage.exists(audioMarker(file)) || storage.exists(imageMarker(file))) return@withLock
            val images = readPackFile(storage, file, language, level)?.remoteImages() ?: return@withLock
            val failed = images.count { !fetchImage(it) }
            // The level may have been deleted meanwhile.
            if (failed == 0 && storage.exists(file)) storage.write(imageMarker(file), byteArrayOf())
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
            targets.forEach {
                storage.delete(audioMarker(it.name))
                storage.delete(imageMarker(it.name))
            }
            val bundles = targets.mapNotNull { readPackFile(storage, it.name, language, level) }
            deleteLevelAudio(audioRoot, language, level, bundles.flatMap { it.lessons }.map { it.id }.toSet())
            bundles.flatMap { it.remoteImages() }.distinct().forEach(deleteImage)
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
private fun imageMarker(packFile: String) = "$packFile.images"

private fun DialoguePreviewBundle.remoteImages(): List<String> =
    (units.map { it.cover } + lessons.flatMap { lesson -> listOf(lesson.cover) + lesson.turns.map { it.image } })
        .filterNotNull().filter(::isRemoteLessonImageKey).distinct()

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

// shortcut: the pinned English content has no B1 pictures yet; drop this when ENGLISH_CONTENT_BASE moves to a commit that has them.
private const val MISSING_COVERS = "images/en/b1/"
private fun String?.drawn() = this?.takeUnless { it.startsWith(MISSING_COVERS) }

private fun LearningPackBody.asBundle() = DialoguePreviewBundle(
    units.map { it.asDialogueUnit() }.map { it.copy(cover = it.cover.drawn()) },
    lessons.map { it.copy(cover = it.cover.drawn()) },
)

/** Downloaded packs may carry authoring fields this version does not read. */
internal val packJson = Json { ignoreUnknownKeys = true }

internal fun verifiedLearningPack(bytes: ByteArray, entry: LearningPackEntry, json: Json = packJson): DialoguePreviewBundle {
    require(bytes.size.toLong() == entry.bytes)
    require(bytes.toByteString().sha256().hex() == entry.sha256)
    val body = json.decodeFromString<LearningPackBody>(bytes.decodeToString())
    val bundle = body.asBundle()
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
    val body = packJson.decodeFromString<LearningPackBody>(storage.read(name).decodeToString())
    body.asBundle()
        .takeIf { it.matchesPack(language, level) }
}.getOrNull()

private fun DialoguePreviewBundle.matchesPack(language: String, level: String): Boolean =
    units.all { it.level.equals(level, ignoreCase = true) } && lessons.all { it.targetLanguage == language }
