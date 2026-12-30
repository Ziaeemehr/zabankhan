package com.ziaee.zabankhan.data

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.backup.AutoBackup
import com.ziaee.zabankhan.backup.BackupRuntime
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.learning.LearningPackRepository
import com.ziaee.zabankhan.learning.learningLevels
import com.ziaee.zabankhan.learning.loadDialogueBundle
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.speech.offline.deleteOfflineVoice
import com.ziaee.zabankhan.watch.WatchHistory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** Removes [language] from the learner's languages; what was saved in it stays and comes back with the language. */
suspend fun hideLanguage(settings: SettingsRepository, language: LanguageSpec) {
    settings.removeLearningLang(language.code)
    val current = settings.current()
    if (current.learningLang == current.meaningLang)
        settings.setMeaningLang(if (current.learningLang == Languages.PERSIAN.code) Languages.ENGLISH.code else Languages.PERSIAN.code)
}

/** Deletes the database rows of [lang] in one transaction, or none of them. */
internal suspend fun deleteLanguageRows(database: AppDatabase, lang: String) {
    database.useWriterConnection { connection -> connection.immediateTransaction {
        database.vocab().deleteLanguage(lang)
        with(database.languageData()) {
            // Rows that point to a text, tag, video or playlist go before it.
            highlights(lang); pdfHighlights(lang); pdfInk(lang); pdfNotes(lang); textTags(lang); pageCounts(lang)
            tags(lang); deleteTexts(lang); folders(lang)
            playlistMembers(lang); playlists(lang); deleteSavedVideos(lang); videoChannels(lang)
            reviews(lang); activity(lang); shadowAttempts(lang); headlines(lang); resources(lang); examAttempts(lang)
            studySessions(lang); studySources(lang); cacheEntries(lang)
        }
    } }
}

/**
 * Hides [language] and deletes everything saved in it, after a protected backup.
 * If the backup or the database fails, nothing is deleted and the language stays.
 */
suspend fun deleteLanguageData(container: AppContainer, language: LanguageSpec) {
    val lang = language.code
    val dao = container.database.languageData()
    val texts = dao.texts(lang)
    val history = WatchHistory(container.cache)
    val videoFiles = dao.savedVideos(lang).flatMap { listOf(it.path, it.subtitlePath) } +
        (history.read(lang = language) + listOfNotNull(history.readShadow(language))).flatMap { listOfNotNull(it.path, it.subs) }
    val lessonIds = learningLevels.flatMap { level ->
        try { loadDialogueBundle(lang, level).lessons.map { it.id } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { emptyList() }
    }.toSet()

    val pdfsSaved = AutoBackup.protectBeforeDelete(container, withPdfs = texts.any { it.pdfPath != null })
    val before = container.settings.current()
    hideLanguage(container.settings, language)
    try {
        deleteLanguageRows(container.database, lang)
    } catch (failure: Throwable) {
        withContext(kotlinx.coroutines.NonCancellable) {
            container.settings.addLearningLang(lang)
            before.learningLang?.let { container.settings.setLearningLang(it) }
            container.settings.setMeaningLang(before.meaningLang)
        }
        throw failure
    }
    // The rows are gone: finish the rest even when the screen closes, and let one failure not stop the others.
    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
        suspend fun step(block: suspend () -> Unit) { runCatching { block() }.onFailure { BackupRuntime.lastFailure = it.message } }
        step { container.settings.clearLanguage(lang, lessonIds) }
        step { container.assistantChats.clearAll(texts.mapTo(mutableSetOf()) { "text:${it.id}" }) }
        step { container.forgetLanguage(lang) }
        step {
            val rest = container.database.librarySync()
            val used = rest.texts().flatMap { listOfNotNull(it.pdfPath, it.bodyPath, it.imagePath) } +
                rest.savedVideos().flatMap { listOf(it.path, it.subtitlePath) } +
                Languages.learnable.filter { it.code != lang }.flatMap { other ->
                    (history.read(other) + listOfNotNull(history.readShadow(other))).flatMap { listOfNotNull(it.path, it.subs) }
                }
            // PDFs that did not fit in the backup stay on the device, where a restore finds them.
            val files = texts.flatMap { listOfNotNull(it.pdfPath.takeIf { pdfsSaved }, it.bodyPath, it.imagePath) } + videoFiles
            ownedFilesToDelete(AppFiles.filesDir, files, used).forEach { FileSystem.SYSTEM.delete(it, mustExist = false) }
        }
        step { container.ownDictionary.delete(language) }
        step { container.ownDictionary.deleteMonolingual(language) }
        step { container.videoPronunciation.delete(language) }
        step { container.dictationVoices.delete(lang) }
        step { val packs = LearningPackRepository.app(container.http); learningLevels.forEach { packs.deleteLevel(lang, it) } }
        step { deleteOfflineVoice(lang) }
        step { FileSystem.SYSTEM.deleteRecursively("${AppFiles.filesDir}/dataset_packs/$lang".toPath(), mustExist = false) }
        step { FileSystem.SYSTEM.deleteRecursively("${AppFiles.filesDir}/text_images/$lang".toPath(), mustExist = false) }
    }
}

/** Of [files], those inside the app's own folder that nothing in [used] still needs. A file the learner opened from elsewhere is theirs. */
internal fun ownedFilesToDelete(filesDir: String, files: List<String>, used: List<String>): Set<Path> {
    val root = filesDir.toPath().normalized()
    fun owned(value: String): Path? {
        if (value.isBlank()) return null
        val path = value.toPath().let { if (it.isAbsolute) it else root / it }.normalized()
        // A folder below the root at least: never a file of the app itself, such as its settings.
        return path.takeIf { it.parent != root && generateSequence(it.parent) { parent -> parent.parent }.any { parent -> parent == root } }
    }
    return files.mapNotNullTo(mutableSetOf(), ::owned) - used.mapNotNullTo(mutableSetOf(), ::owned)
}
