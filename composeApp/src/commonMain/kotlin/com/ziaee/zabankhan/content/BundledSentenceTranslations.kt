package com.ziaee.zabankhan.content

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.normalizeForMatch
import com.ziaee.zabankhan.resources.Res
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath

private fun sentenceKey(text: String, language: String, source: LanguageSpec) =
    normalizeForMatch(text, source).replace(Regex("\\s+"), " ").trim() to
        language.substringBefore('-').substringBefore('_').lowercase()

/** Sentence text and meaning language identify translations inside a learning-language pack. */
class BundledSentenceTranslations internal constructor(private val source: LanguageSpec, load: () -> List<DatasetDeckRow>) {
    private val index by lazy {
        buildMap<Pair<String, String>, String> {
            load().filter { it.sentence.isNotBlank() }.forEach { row ->
                row.sentenceTranslations.forEach { (language, value) ->
                    val key = sentenceKey(row.sentence, language, source)
                    if (key !in this) put(key, value)
                }
            }
        }
    }
    fun get(sentence: String, language: String): String? = index[sentenceKey(sentence, language, source)]

    companion object {
        suspend fun forLanguage(source: LanguageSpec): BundledSentenceTranslations = withContext(Dispatchers.IO) {
            val rows = try {
                val root = "files/${source.code}/dataset/"
                val manifest = parseDatasetManifest(Res.readBytes(root + "manifest.json").decodeToString())
                manifest.decks.flatMap { parseDatasetDeck(Res.readBytes(root + it.file).decodeToString()) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Bundled translations are optional; unavailable resources must not block providers.
                emptyList()
            } + downloadedRows(source)
            BundledSentenceTranslations(source) { rows }
        }

        /** Bumped after a deck download so cached indexes pick up the new pack's translations. */
        var downloadsVersion = 0

        // Downloaded packs carry translations too; they must work offline like the bundled ones.
        private fun downloadedRows(source: LanguageSpec): List<DatasetDeckRow> {
            return try {
                val root = "${com.ziaee.zabankhan.pdf.AppFiles.filesDir}/dataset_packs/${source.code}".toPath()
                val manifest = parseDatasetManifest(FileSystem.SYSTEM.read(root / "manifest.json") { readUtf8() })
                fun rows(file: String, parse: (String) -> List<DatasetDeckRow>): List<DatasetDeckRow> {
                    val path = root / file
                    return if (FileSystem.SYSTEM.exists(path)) parse(FileSystem.SYSTEM.read(path) { readUtf8() }) else emptyList()
                }
                manifest.decks.flatMap { rows(it.file, ::parseDatasetDeck) } +
                    manifest.stories.flatMap { rows(it.file, ::parseDatasetStorySentences) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Bundled translations are optional; unavailable resources must not block providers.
                emptyList()
            }
        }
    }
}
