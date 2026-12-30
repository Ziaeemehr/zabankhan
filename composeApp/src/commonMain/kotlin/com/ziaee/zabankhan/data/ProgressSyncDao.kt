package com.ziaee.zabankhan.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert

data class TextIds(val id: Long, val syncId: String)

/** The learning progress that lives in tables, for all languages at once. */
@Dao
interface ProgressSyncDao {
    @Query("SELECT * FROM activity_log") suspend fun activity(): List<ActivityLogEntry>
    @Upsert suspend fun putActivity(row: ActivityLogEntry)
    @Delete suspend fun deleteActivity(row: ActivityLogEntry)

    @Query("SELECT * FROM shadow_attempts") suspend fun shadowAttempts(): List<ShadowAttempt>
    @Insert suspend fun insertShadowAttempt(row: ShadowAttempt)
    @Delete suspend fun deleteShadowAttempt(row: ShadowAttempt)

    @Query("SELECT * FROM exam_attempts") suspend fun examAttempts(): List<ExamAttempt>
    @Upsert suspend fun putExamAttempt(row: ExamAttempt)
    @Delete suspend fun deleteExamAttempt(row: ExamAttempt)

    @Query("SELECT * FROM study_source") suspend fun studySources(): List<StudySource>
    @Insert suspend fun insertStudySource(row: StudySource)
    @Update suspend fun updateStudySource(row: StudySource)

    @Query("SELECT * FROM study_session") suspend fun studySessions(): List<StudySession>
    @Upsert suspend fun putStudySession(row: StudySession)
    @Delete suspend fun deleteStudySession(row: StudySession)

    @Query("SELECT * FROM kv_cache WHERE `key` LIKE 'grammar_prefs:v1:%'") suspend fun grammarPrefs(): List<CacheEntry>
    @Query("SELECT id, syncId FROM texts WHERE syncId != ''") suspend fun textIds(): List<TextIds>
}
