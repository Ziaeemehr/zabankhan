package com.ziaee.zabankhan.content

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.learnBase
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.client.statement.*
import kotlinx.serialization.json.*
import okio.Path
import okio.Buffer
import okio.ByteString.Companion.toByteString
import io.ktor.utils.io.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath

data class DatasetPackStatus(val installed: Int, val total: Int) {
    val complete get() = installed >= total && total > 0
}

data class DatasetStatus(
    val decks: Map<String, DatasetPackStatus>,
    val stories: Map<String, DatasetPackStatus>
)

/** Cache entry that records which published files a deck was installed from. */
internal val DatasetDeckPack.installedKey get() = "dataset:installed:$key"
internal val DatasetDeckPack.signature get() = "$sizeBytes:$audioSha256:$imageSha256"

data class DatasetInstallResult(val added: Int, val skipped: Int, val updated: Int = 0)

class DatasetRepository(
    private val db: AppDatabase,
    val language: LanguageSpec,
    private val meaningLanguage: String,
    private val http: HttpClient = HttpClient()
) {
    private var manifest: DatasetManifest? = null
    private val bundledSource = DatasetSources.bundled(language.code)
    private val remoteSource = DatasetSource.Remote(language.code)
    private val downloadedSizes = mutableMapOf<String, Long>()

    suspend fun loadManifest(): DatasetManifest = withContext(Dispatchers.IO) {
        manifest?.let { return@withContext it }
        val bundled = bundledSource?.let { source ->
            try { parseDatasetManifest(asset(source, "manifest.json"), source) }
            catch (_: org.jetbrains.compose.resources.MissingResourceException) { null }
        }
        val remote = fetchRemoteManifest()
        val value = mergeDatasetManifests(bundled, remote)
        manifest = value
        value
    }

    private suspend fun fetchRemoteManifest(): DatasetManifest? {
        val cachePath = datasetRoot(remoteSource) / "manifest.json"
        val cached = runCatching { parseDatasetManifest(FileSystem.SYSTEM.read(cachePath) { readUtf8() }, remoteSource) }.getOrNull()
        return try {
            val response = http.get(manifestUrl(remoteSource))
            if (response.status == HttpStatusCode.NotFound) {
                if (FileSystem.SYSTEM.exists(cachePath)) FileSystem.SYSTEM.delete(cachePath)
                null
            } else if (response.status.value in 200..299) {
                val body = response.bodyAsBytes().decodeToString()
                val parsed = parseDatasetManifest(body, remoteSource)
                FileSystem.SYSTEM.createDirectories(requireNotNull(cachePath.parent))
                FileSystem.SYSTEM.write(cachePath) { writeUtf8(body) }
                parsed
            } else cached
        } catch (_: Exception) { cached }
    }

    internal suspend fun renameLegacyDecks() = withContext(Dispatchers.IO) {
        db.useWriterConnection { connection -> connection.immediateTransaction {
            val dao = db.vocab()
            val lists = dao.observeLists(language.code).first()
            val names = lists.mapTo(mutableSetOf()) { it.name.lowercase() }
            for (list in lists) {
                val newName = datasetDeckNames[list.name] ?: continue
                if (names.add(newName.lowercase())) dao.renameList(list.id, newName)
            }
        } }
    }

    suspend fun installDeck(pack: DatasetDeckPack, progress: (Long, Long?) -> Unit = { _, _ -> }): DatasetInstallResult = withContext(Dispatchers.IO) {
        download(pack, progress)
        val rows = parseDatasetDeck(asset(pack.source, pack.file))
        if (pack.source is DatasetSource.Remote) {
            downloadDeckAudio(pack, progress)
            downloadDeckImages(pack, progress)
            BundledSentenceTranslations.downloadsVersion++
        }
        val metadata = loadManifest()
        val now = nowMs()
        db.useWriterConnection { connection -> connection.immediateTransaction {
            db.vocab().withJournalSuppressed {
            val lists = db.vocab().observeLists(language.code).first()
            val dao = db.vocab()
            val root = lists.findDatasetDeck(pack) ?: run {
                val id = dao.insertList(VocabList(lang = language.code, name = pack.displayName, datasetPackKey = pack.id))
                requireNotNull(dao.getListById(id))
            }
            if (root.datasetPackKey == null) dao.updateDeck(root.copy(datasetPackKey = pack.id))
            organizeDatasetLessons(root, rows, metadata.lessonLabel)
            val children = datasetLessonIds(root, rows.mapNotNull { it.lesson }, metadata.lessonLabel)
            val existing = (listOf(root.id) + children.values).flatMap { dao.getByListId(it) }
                .associateBy { it.listId to it.word.lowercase() }.toMutableMap()
            var added = 0
            var updated = 0
            rows.forEach { row ->
                val meaning = datasetMeaning(row.meaning, row.lesson, metadata.lessonLabel)
                val listId = row.lesson?.let { children[it] } ?: root.id
                val key = listId to row.word.lowercase()
                val current = existing[key]
                if (current != null) {
                    // Refresh text only; review progress fields stay untouched.
                    if (current.sentence != row.sentence || current.meaning != meaning) {
                        db.vocab().update(current.copy(sentence = row.sentence, meaning = meaning))
                        updated++
                    }
                } else {
                    val entry = VocabEntry(
                        lang = language.code,
                        meaningLang = metadata.meaningLanguage.ifBlank { meaningLanguage },
                        word = row.word,
                        sentence = row.sentence,
                        textId = 0,
                        dictionaryUrl = language.dictionaryLinks.firstOrNull { it.supportsMeaningLanguage(meaningLanguage) }?.urlFor(row.word),
                        meaning = meaning,
                        listId = listId,
                        createdAtMs = now + added,
                        nextReviewAtMs = now,
                        leitnerBox = 1,
                        lastReviewedAtMs = null
                    )
                    db.vocab().insert(entry)
                    existing[key] = entry
                    added++
                }
            }
            DatasetInstallResult(added, rows.size - added - updated, updated)
            }
        } }
    }

    /** Moves installed cards in place. The cache is optional for cards carrying a lesson label. */
    internal suspend fun organizeInstalledDecks(manifest: DatasetManifest) = withContext(Dispatchers.IO) {
        val dao = db.vocab()
        val roots = dao.observeLists(language.code).first()
        for (pack in manifest.decks) {
            val root = roots.findDatasetDeck(pack) ?: continue
            val hasFlatCards = dao.getByListId(root.id).any { it.textId == null || it.textId == 0L }
            if (!hasFlatCards && root.datasetPackKey != null) continue
            val rows = try {
                val local = datasetRoot(pack.source) / pack.file
                // Refetch a missing pack (synced/restored decks) or a republished one (new size) so flat cards can move into lesson sub-decks.
                if (pack.source is DatasetSource.Remote && hasFlatCards &&
                    (!FileSystem.SYSTEM.exists(local) || (pack.sizeBytes != null && FileSystem.SYSTEM.metadata(local).size != pack.sizeBytes))
                ) download(pack)
                if (pack.source is DatasetSource.Remote && !FileSystem.SYSTEM.exists(local)) emptyList()
                else parseDatasetDeck(asset(pack.source, pack.file))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            db.useWriterConnection { connection -> connection.immediateTransaction {
                val current = dao.getListById(root.id) ?: return@immediateTransaction
                if (current.datasetPackKey == null) dao.updateDeck(current.copy(datasetPackKey = pack.id))
                if (hasFlatCards) organizeDatasetLessons(current, rows, manifest.lessonLabel)
            } }
        }
    }

    private suspend fun organizeDatasetLessons(root: VocabList, rows: List<DatasetDeckRow>, label: String) {
        val dao = db.vocab()
        val assigned = datasetLessonAssignments(dao.getByListId(root.id), rows, label)
        val children = datasetLessonIds(root, assigned.values, label)
        for ((lesson, group) in assigned.entries.groupBy { it.value }) {
            val destination = children.getValue(lesson)
            group.map { it.key }.chunked(500).forEach { dao.moveToList(it, destination) }
        }
    }

    private suspend fun datasetLessonIds(root: VocabList, lessons: Collection<String>, label: String): Map<String, Long> {
        val dao = db.vocab()
        val children = dao.observeLists(language.code).first()
            .filter { it.parentSyncId == root.syncId && it.datasetLesson != null }
            .associateBy { it.datasetLesson }
        return lessons.distinct().associateWith { lesson ->
            children[lesson]?.id ?: dao.insertList(VocabList(
                lang = root.lang,
                name = "$label $lesson",
                syncId = datasetLessonSyncId(root.syncId, lesson),
                parentSyncId = root.syncId,
                datasetLesson = lesson,
            ))
        }
    }

    // Older installs dropped the lesson suffix when the source card had no translation.
    internal suspend fun restoreMissingLessonLabels(manifest: DatasetManifest) = withContext(Dispatchers.IO) {
        val dao = db.vocab()
        val lists = dao.observeLists(language.code).first().associateBy { it.name.lowercase() }
        val candidates = dao.getAll(language.code)
            .filter { it.textId == 0L && it.meaning.isNullOrBlank() }
            .groupBy { it.listId }
        for (pack in manifest.decks) {
            val list = lists[pack.displayName.lowercase()] ?: lists[pack.name.lowercase()] ?: continue
            val entries = candidates[list.id] ?: continue
            if (pack.source is DatasetSource.Remote && !FileSystem.SYSTEM.exists(datasetRoot(pack.source) / pack.file)) continue
            val rows = try {
                parseDatasetDeck(asset(pack.source, pack.file))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                continue
            }.filter { it.meaning.isBlank() && it.lesson != null }
                .associateBy { it.word.lowercase() to it.sentence }
            val ids = entries.filter { (it.word.lowercase() to it.sentence) in rows }.map { it.id }
            if (ids.isEmpty()) continue
            db.useWriterConnection { connection -> connection.immediateTransaction {
                dao.withJournalSuppressed {
                    for (batch in ids.chunked(500)) {
                        for (entry in dao.getByIds(batch)) {
                            if (entry.listId != list.id || entry.textId != 0L || !entry.meaning.isNullOrBlank()) continue
                            val row = rows[entry.word.lowercase() to entry.sentence] ?: continue
                            dao.updateRaw(entry.copy(meaning = datasetMeaning(row.meaning, row.lesson, manifest.lessonLabel)))
                        }
                    }
                }
            } }
        }
    }

    suspend fun removeOrphanedDatasetCards(): Int = withContext(Dispatchers.IO) {
        val manifest = loadManifest()
        val rowsByPack = manifest.decks.mapNotNull { pack ->
            runCatching { pack to parseDatasetDeck(asset(pack.source, pack.file)) }.getOrNull()
        }.toMap()
        db.useWriterConnection { connection -> connection.immediateTransaction {
            db.vocab().withJournalSuppressed {
            val lists = db.vocab().observeLists(language.code).first()
            val existingDeckIds = lists.mapTo(mutableSetOf()) { it.id }
            val newLessonDeckIds = mutableSetOf<Long>()
            val packs = rowsByPack.flatMap { (pack, rows) ->
                val root = lists.findDatasetDeck(pack)
                val lessonIds = if (root == null) emptyMap() else
                    datasetLessonIds(root, rows.mapNotNull { it.lesson }, manifest.lessonLabel)
                newLessonDeckIds += lessonIds.values.filterNot { it in existingDeckIds }
                rows.groupBy { it.lesson }.map { (lesson, lessonRows) ->
                    lessonRows to (lesson?.let { lessonIds[it] } ?: root?.id)
                }
            }
            val plan = planDatasetCardCleanup(packs, db.vocab().getAll(language.code), manifest.lessonLabel)
            plan.deleteIds.chunked(500).forEach { db.vocab().deleteIds(it) }
            plan.moveToList.entries.groupBy({ it.value }, { it.key }).forEach { (listId, ids) ->
                ids.chunked(500).forEach { db.vocab().moveToList(it, listId) }
            }
            rowsByPack.forEach { (pack, rows) ->
                lists.findDatasetDeck(pack)?.let { organizeDatasetLessons(it, rows, manifest.lessonLabel) }
            }
            // Cleanup may need a lesson deck to recover a card. Keep only the new decks used by that repair.
            for (id in newLessonDeckIds) {
                if (db.vocab().getByListId(id).isEmpty()) db.vocab().getListById(id)?.let { db.vocab().deleteListRaw(it) }
            }
            plan.removed
            }
        } }
    }

    suspend fun installStories(pack: DatasetStoryPack, progress: (Long, Long?) -> Unit = { _, _ -> }): DatasetInstallResult = withContext(Dispatchers.IO) {
        download(pack, progress)
        val rows = parseDatasetStories(asset(pack.sourceRef, pack.file))
        if (pack.sourceRef is DatasetSource.Remote) BundledSentenceTranslations.downloadsVersion++
        db.useWriterConnection { connection -> connection.immediateTransaction {
            val folders = db.libraryOrganizer()
            val metadata = loadManifest()
            // Starter texts stay outside folders, so a new library shows them at once.
            val folder = if (pack.starter) null else {
                val root = folders.findFolderByName(language.code, metadata.gradedStoriesFolder)?.id
                    ?: folders.insertFolder(LibraryFolder(lang = language.code, name = metadata.gradedStoriesFolder))
                folders.findFolderByName(language.code, pack.level, root)?.id
                    ?: folders.insertFolder(LibraryFolder(lang = language.code, name = pack.level, parentId = root))
            }
            var added = 0
            rows.forEach { story ->
                if (storyKeys(story.key).none { db.texts().getByExternalKey(it) != null }) {
                    val stored = story.image?.let { image ->
                        val bytes = assetBytes(pack.sourceRef, image)
                        val path = "${AppFiles.filesDir}/text_images/${language.code}/dataset/${image.substringAfterLast('/')}".toPath()
                        FileSystem.SYSTEM.createDirectories(requireNotNull(path.parent))
                        FileSystem.SYSTEM.write(path) { write(bytes) }
                        path.toString()
                    }
                    val body = if (stored != null) {
                        // Brackets in the alt text would break the reader's image-line pattern.
                        val alt = story.title.replace(Regex("[\\[\\]]"), "")
                        "![$alt](epubimg:$stored)\n\n${story.body}"
                    } else {
                        story.body
                    }
                    db.texts().insert(
                        TextDocument(
                            lang = language.code,
                            title = story.title,
                            body = body,
                            sourceName = pack.source,
                            sourceUrl = story.sourceUrl,
                            externalKey = externalKey(story.key, pack.sourceRef),
                            folderId = folder,
                            level = pack.level.takeIf { it in setOf("A1", "A2", "B1", "B2", "C1", "C2") },
                            imagePath = stored
                        )
                    )
                    added++
                }
            }
            DatasetInstallResult(added, rows.size - added)
        } }
    }

    suspend fun status(manifestOrNull: DatasetManifest? = null): DatasetStatus = withContext(Dispatchers.IO) {
        val manifest = manifestOrNull ?: loadManifest()
        val lists = db.vocab().observeLists(language.code).first()
        val entries = db.vocab().getAll(language.code)
        val storyKeys = db.texts().observeAll(language.code).first().mapNotNull { it.externalKey }.toSet()
        DatasetStatus(
            decks = manifest.decks.associate { pack ->
                val installed = lists.findDatasetDeck(pack)
                    ?.let { list ->
                        val ids = lists.filter { it.parentSyncId == list.syncId && it.datasetLesson != null }
                            .mapTo(mutableSetOf(list.id)) { it.id }
                        entries.count { it.listId?.let(ids::contains) == true }
                    }
                    ?: 0
                pack.key to DatasetPackStatus(installed, pack.count)
            },
            stories = manifest.stories.associate { pack ->
                val installed = runCatching { parseDatasetStories(asset(pack.sourceRef, pack.file)).count { story -> storyKeys(story.key).any { it in storyKeys } } }.getOrDefault(0)
                pack.key to DatasetPackStatus(installed, pack.count)
            }
        )
    }

    suspend fun installAll(manifestOrNull: DatasetManifest? = null): DatasetInstallResult {
        val manifest = manifestOrNull ?: loadManifest()
        return installPacks(manifest.decks, manifest.stories)
    }

    suspend fun downloadSize(pack: DatasetDeckPack): Long? =
        (pack.sizeBytes ?: downloadedSizes[pack.key] ?: remoteFileSize(pack.source, pack.file))?.plus(pack.audioBytes ?: 0L)?.plus(pack.imageBytes ?: 0L)
    suspend fun downloadSize(pack: DatasetStoryPack): Long? = pack.sizeBytes ?: downloadedSizes[pack.key] ?: remoteFileSize(pack.sourceRef, pack.file)

    private suspend fun remoteFileSize(source: DatasetSource, file: String): Long? = try {
        if (source is DatasetSource.Bundled) assetBytes(source, file).size.toLong()
        else {
            val local = datasetRoot(source) / file
            if (FileSystem.SYSTEM.exists(local)) FileSystem.SYSTEM.metadata(local).size
            else http.head(fileUrl(source, file)).takeIf { it.status.value in 200..299 }?.headers?.get("Content-Length")?.toLongOrNull()
        }
    } catch (_: Exception) { null }

    suspend fun download(pack: DatasetDeckPack, progress: (Long, Long?) -> Unit = { _, _ -> }) {
        downloadFile(pack.source, pack.file, pack.key, progress, pack.sizeBytes)
    }

    /** Synced decks arrive as cards only; fetch the recordings and pictures published with them. */
    suspend fun downloadMissingDeckMedia(cache: com.ziaee.zabankhan.translate.KeyValueCache) = withContext(Dispatchers.IO) {
        val decks = db.vocab().observeLists(language.code).first().filterNot { it.archived }
        for (pack in loadManifest().decks) {
            if (pack.source !is DatasetSource.Remote || decks.findDatasetDeck(pack) == null) continue
            val key = "dataset:media:${pack.key}"
            val signature = "${pack.audioSha256}:${pack.imageSha256}"
            if (cache.get(key) == signature || cache.get(pack.installedKey) == pack.signature) continue
            val audio = downloadDeckAudio(pack) { _, _ -> }
            val images = downloadDeckImages(pack) { _, _ -> }
            if (images) BundledSentenceTranslations.downloadsVersion++
            if (audio && images) cache.put(key, signature)
        }
    }

    // Audio is optional: any failure leaves the deck installed and playback falls back to TTS.
    private suspend fun downloadDeckAudio(pack: DatasetDeckPack, progress: (Long, Long?) -> Unit): Boolean {
        val file = pack.audioFile ?: return true
        try {
            validateDatasetFile(file)
            val response = http.get(fileUrl(pack.source, file))
            check(response.status.value in 200..299) { "Deck audio download failed (${response.status.value})" }
            val total = response.headers["Content-Length"]?.toLongOrNull() ?: pack.audioBytes
            val sink = Buffer()
            val chunk = ByteArray(16 * 1024)
            val channel = response.bodyAsChannel()
            while (true) {
                val count = channel.readAvailable(chunk, 0, chunk.size)
                if (count < 0) break
                if (count == 0) continue
                sink.write(chunk, 0, count)
                progress(sink.size, total)
            }
            val bytes = sink.readByteArray()
            pack.audioBytes?.let { require(bytes.size.toLong() == it) { "Deck audio size mismatch" } }
            pack.audioSha256?.let { require(bytes.toByteString().sha256().hex() == it) { "Deck audio hash mismatch" } }
            extractDeckAudio(bytes, deckAudioDir(pack.source.language))
            return true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { return false }
    }

    // Images are optional: any failure leaves the deck installed without pictures.
    private suspend fun downloadDeckImages(pack: DatasetDeckPack, progress: (Long, Long?) -> Unit): Boolean {
        val file = pack.imageFile ?: return true
        try {
            validateDatasetFile(file)
            val response = http.get(fileUrl(pack.source, file))
            check(response.status.value in 200..299) { "Deck image download failed (${response.status.value})" }
            val total = response.headers["Content-Length"]?.toLongOrNull() ?: pack.imageBytes
            val sink = Buffer()
            val chunk = ByteArray(16 * 1024)
            val channel = response.bodyAsChannel()
            while (true) {
                val count = channel.readAvailable(chunk, 0, chunk.size)
                if (count < 0) break
                if (count == 0) continue
                sink.write(chunk, 0, count)
                progress(sink.size, total)
            }
            val bytes = sink.readByteArray()
            pack.imageBytes?.let { require(bytes.size.toLong() == it) { "Deck image size mismatch" } }
            pack.imageSha256?.let { require(bytes.toByteString().sha256().hex() == it) { "Deck image hash mismatch" } }
            extractDeckImages(bytes, deckImagesDir(pack.source.language))
            return true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { return false }
    }

    suspend fun download(pack: DatasetStoryPack, progress: (Long, Long?) -> Unit = { _, _ -> }) {
        val bytes = downloadFile(pack.sourceRef, pack.file, pack.key, progress, pack.sizeBytes)
        val stories = parseDatasetStories(bytes.decodeToString())
        stories.mapNotNull { it.image }.distinct().forEach { image -> downloadFile(pack.sourceRef, image, pack.key, progress) }
    }

    private suspend fun downloadFile(source: DatasetSource, file: String, key: String, progress: (Long, Long?) -> Unit, expectedSize: Long? = null): ByteArray {
        validateDatasetFile(file)
        if (source is DatasetSource.Bundled) return assetBytes(source, file)
        val path = datasetRoot(source) / file
        // A size that differs from the manifest means the pack was republished; fetch it again.
        if (FileSystem.SYSTEM.exists(path) && (expectedSize == null || FileSystem.SYSTEM.metadata(path).size == expectedSize)) {
            return FileSystem.SYSTEM.read(path) { readByteArray() }
        }
        val response = http.get(fileUrl(source, file))
        check(response.status.value in 200..299) { "Dataset download failed (${response.status.value})" }
        val total = response.headers["Content-Length"]?.toLongOrNull()
        val sink = Buffer()
        val chunk = ByteArray(16 * 1024)
        var received = 0L
        val channel = response.bodyAsChannel()
        while (true) {
            val count = channel.readAvailable(chunk, 0, chunk.size)
            if (count < 0) break
            if (count == 0) continue
            sink.write(chunk, 0, count)
            received += count
            progress(received, total)
        }
        val bytes = sink.readByteArray()
        // Content-Length is the compressed size when the server gzips, so only trust it for identity responses.
        val encoded = response.headers["Content-Encoding"]?.let { !it.equals("identity", ignoreCase = true) } == true
        check(encoded || total == null || bytes.size.toLong() == total) { "Dataset download truncated ($file)" }
        check(expectedSize == null || bytes.size.toLong() == expectedSize) { "Dataset size mismatch ($file)" }
        FileSystem.SYSTEM.createDirectories(requireNotNull(path.parent))
        // Write to a temp file and rename, so a crash never leaves a partial pack that looks installed.
        val temp = path.parent!! / "${path.name}.part"
        FileSystem.SYSTEM.write(temp) { write(bytes) }
        FileSystem.SYSTEM.atomicMove(temp, path)
        downloadedSizes[key] = (downloadedSizes[key] ?: 0L) + bytes.size
        return bytes
    }

    suspend fun installStarter(manifestOrNull: DatasetManifest? = null): DatasetInstallResult {
        val manifest = manifestOrNull ?: loadManifest()
        // The bundled demos stand in only when the richer starters of the server cannot be reached.
        return installPacks(
            manifest.decks.filter { it.starter }
                .ifEmpty { manifest.decks.filter { it.source is DatasetSource.Bundled && it.id in manifest.starterDeckIds } },
            manifest.stories.filter { it.starter }
                .ifEmpty { manifest.stories.filter { it.sourceRef is DatasetSource.Bundled && it.id in manifest.starterStoryIds } }
        )
    }

    private suspend fun installPacks(
        decks: List<DatasetDeckPack>,
        stories: List<DatasetStoryPack>
    ): DatasetInstallResult {
        var added = 0
        var skipped = 0
        decks.forEach { pack ->
            installDeck(pack).also { result ->
                added += result.added
                skipped += result.skipped
            }
        }
        stories.forEach { pack ->
            installStories(pack).also { result ->
                added += result.added
                skipped += result.skipped
            }
        }
        return DatasetInstallResult(added, skipped)
    }

    // Same story may come bundled (starter demo) or remote; either key means already installed.
    private fun storyKeys(key: String) = listOf(externalKey(key, DatasetSource.Bundled(language.code)), externalKey(key, DatasetSource.Remote(language.code)))
    private fun externalKey(key: String, source: DatasetSource): String = when (source) {
        is DatasetSource.Bundled -> "dataset:${language.code}:$key"
        is DatasetSource.Remote -> "dataset:${language.code}:remote:$key"
    }
    private suspend fun assetBytes(source: DatasetSource, path: String): ByteArray {
        validateDatasetFile(path)
        return when (source) {
        is DatasetSource.Bundled -> Res.readBytes("files/${source.language}/dataset/$path")
        is DatasetSource.Remote -> {
            val file = datasetRoot(source) / path
            FileSystem.SYSTEM.read(file) { readByteArray() }
        }
        }
    }
    private suspend fun asset(source: DatasetSource, path: String): String = assetBytes(source, path).decodeToString()

    private fun datasetRoot(source: DatasetSource): Path = "${AppFiles.filesDir}/dataset_packs/${source.language}".toPath()
    private fun manifestUrl(source: DatasetSource) = fileUrl(source, "manifest.json")
    private fun fileUrl(source: DatasetSource, file: String) = "${learnBase(source.language)}packs/${source.language}/dataset/$file"
    private fun validateDatasetFile(file: String) { require(!file.startsWith('/') && file.split('/').none { it == ".." }) }
}

private suspend fun <T> VocabDao.withJournalSuppressed(block: suspend () -> T): T {
    val previous = getSyncMetadata("suppress_journal")
    setSyncMetadata(SyncMetadataEntry("suppress_journal", "1"))
    return try {
        block()
    } finally {
        if (previous == null) clearSyncMetadata("suppress_journal")
        else setSyncMetadata(SyncMetadataEntry("suppress_journal", previous))
    }
}

/** Bundled assets are registered only for languages that ship copyrighted/local datasets. */
internal object DatasetSources {
    private val bundledLanguages = com.ziaee.zabankhan.lang.Languages.all.filter { it.bundledContent }.map { it.code }.toSet()
    fun bundled(language: String): DatasetSource.Bundled? = language.takeIf { it in bundledLanguages }?.let { DatasetSource.Bundled(it) }
}

private fun List<VocabList>.findDatasetDeck(pack: DatasetDeckPack): VocabList? =
    firstOrNull { it.datasetPackKey == pack.id } ?: firstOrNull { deck ->
        deck.datasetPackKey == null && deck.datasetLesson == null && deck.parentSyncId == null &&
            (deck.name.equals(pack.displayName, ignoreCase = true) || deck.name.equals(pack.name, ignoreCase = true))
    }
