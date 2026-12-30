package com.ziaee.zabankhan.data

import androidx.room.Dao
import androidx.room.Query

data class LanguageDataCounts(val words: Int, val texts: Int, val videos: Int)

/** Deletes what belongs to one learning language. Cards and decks go through [VocabDao.deleteLanguage], which tells the other devices. */
@Dao
interface LanguageDataDao {
    @Query("SELECT (SELECT COUNT(*) FROM vocab WHERE lang = :lang) AS words, (SELECT COUNT(*) FROM texts WHERE lang = :lang) AS texts, (SELECT COUNT(*) FROM saved_videos WHERE lang = :lang) AS videos")
    suspend fun counts(lang: String): LanguageDataCounts

    @Query("SELECT * FROM texts WHERE lang = :lang") suspend fun texts(lang: String): List<TextDocument>
    @Query("SELECT * FROM saved_videos WHERE lang = :lang") suspend fun savedVideos(lang: String): List<SavedVideoEntity>

    @Query("DELETE FROM highlights WHERE textId IN (SELECT id FROM texts WHERE lang = :lang)") suspend fun highlights(lang: String)
    @Query("DELETE FROM pdf_highlights WHERE textId IN (SELECT id FROM texts WHERE lang = :lang)") suspend fun pdfHighlights(lang: String)
    @Query("DELETE FROM pdf_ink WHERE textId IN (SELECT id FROM texts WHERE lang = :lang)") suspend fun pdfInk(lang: String)
    @Query("DELETE FROM pdf_text_notes WHERE textId IN (SELECT id FROM texts WHERE lang = :lang)") suspend fun pdfNotes(lang: String)
    @Query("DELETE FROM text_tags WHERE textId IN (SELECT id FROM texts WHERE lang = :lang) OR tagId IN (SELECT id FROM library_tags WHERE lang = :lang)") suspend fun textTags(lang: String)
    @Query("DELETE FROM kv_cache WHERE `key` IN (SELECT 'pdf:page-count:' || id FROM texts WHERE lang = :lang)") suspend fun pageCounts(lang: String)
    @Query("DELETE FROM library_tags WHERE lang = :lang") suspend fun tags(lang: String)
    @Query("DELETE FROM texts WHERE lang = :lang") suspend fun deleteTexts(lang: String)
    @Query("DELETE FROM library_folders WHERE lang = :lang") suspend fun folders(lang: String)
    @Query("DELETE FROM video_playlist_memberships WHERE videoKey IN (SELECT stableKey FROM saved_videos WHERE lang = :lang) OR playlistSyncId IN (SELECT syncId FROM video_playlists WHERE lang = :lang)") suspend fun playlistMembers(lang: String)
    @Query("DELETE FROM video_playlists WHERE lang = :lang") suspend fun playlists(lang: String)
    @Query("DELETE FROM saved_videos WHERE lang = :lang") suspend fun deleteSavedVideos(lang: String)
    @Query("DELETE FROM video_channels WHERE lang = :lang") suspend fun videoChannels(lang: String)
    @Query("DELETE FROM review_log WHERE lang = :lang") suspend fun reviews(lang: String)
    @Query("DELETE FROM activity_log WHERE lang = :lang") suspend fun activity(lang: String)
    @Query("DELETE FROM shadow_attempts WHERE lang = :lang") suspend fun shadowAttempts(lang: String)
    @Query("DELETE FROM headlines WHERE lang = :lang") suspend fun headlines(lang: String)
    @Query("DELETE FROM resources WHERE lang = :lang") suspend fun resources(lang: String)
    @Query("DELETE FROM exam_attempts WHERE lang = :lang") suspend fun examAttempts(lang: String)
    @Query("DELETE FROM study_session WHERE lang = :lang") suspend fun studySessions(lang: String)
    @Query("DELETE FROM study_source WHERE lang = :lang AND id NOT IN (SELECT source_id FROM study_session WHERE source_id IS NOT NULL)") suspend fun studySources(lang: String)
    @Query("""DELETE FROM kv_cache WHERE `key` IN ('watch:history:' || :lang, 'watch:shadow:' || :lang, 'dictionary:last-list:' || :lang, 'grammar_prefs:v1:' || :lang)
        OR `key` LIKE 'watch:captions:' || :lang || ':%' OR `key` LIKE 'watch:caption-correction:' || :lang || ':%' OR `key` LIKE 'feedback:' || :lang || ':%' OR `key` LIKE 'dataset:' || :lang || ':%'
        OR `key` LIKE 'dataset:installed:%:' || :lang || ':%' OR `key` LIKE 'dataset:media:%:' || :lang || ':%'""") suspend fun cacheEntries(lang: String)
}
