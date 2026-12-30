package com.ziaee.zabankhan.sync.progress

import com.ziaee.zabankhan.data.ActivityLogEntry
import com.ziaee.zabankhan.data.ExamAttempt
import com.ziaee.zabankhan.data.ProgressSyncDao
import com.ziaee.zabankhan.data.ShadowAttempt
import com.ziaee.zabankhan.data.SourceKind
import com.ziaee.zabankhan.data.StudySession
import com.ziaee.zabankhan.data.StudySkill
import com.ziaee.zabankhan.data.StudySource
import com.ziaee.zabankhan.grammar.GrammarPrefsState
import com.ziaee.zabankhan.grammar.GrammarRecent
import com.ziaee.zabankhan.grammar.decodeGrammarPrefs
import com.ziaee.zabankhan.grammar.normalizeGrammarRecents
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

private const val GRAMMAR_KEY = "grammar_prefs:v1:"

private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.contentOrNull
private fun JsonObject.number(name: String) = getValue(name).jsonPrimitive

private fun ActivityLogEntry.times() = listOf(readingMs, listeningMs, watchingMs)
private fun times(value: JsonElement?) = value?.jsonArray?.map { it.jsonPrimitive.long } ?: listOf(0L, 0L, 0L)
private fun timesJson(times: List<Long>) = JsonArray(times.map(::JsonPrimitive))
internal fun activityValue(row: ActivityLogEntry): JsonElement = timesJson(row.times())
private fun activityKey(row: ActivityLogEntry, device: String) = progressKey(ProgressKinds.ACTIVITY, row.date, row.lang, device)

private fun key(row: ShadowAttempt) = progressKey(ProgressKinds.SHADOW, row.lang, row.timestampMs.toString(), row.chunkIndex.toString(), row.sentenceIndex.toString())
private fun key(row: ExamAttempt) = progressKey(ProgressKinds.EXAM, row.lang, row.examId, row.questionId, row.createdAtMs.toString())
private fun key(row: StudySource) = progressKey(ProgressKinds.SOURCE, row.lang, row.name)
private fun key(row: StudySession) = progressKey(ProgressKinds.SESSION, row.lang, row.createdAt.toString(), row.date.toString())

/**
 * [known] holds the items of the last sync. A row of study time is the sum of all devices, so what is known of the
 * others is taken off to find the time of [deviceId] itself.
 */
internal suspend fun tableProgress(dao: ProgressSyncDao, known: Map<String, JsonElement>, deviceId: String): Map<String, JsonElement> = buildMap {
    val others = known.keys.filter { it.startsWith(ProgressKinds.ACTIVITY + "\t") && it.keyParts()[3] != deviceId }
        .groupBy { key -> key.keyParts().let { it[1] to it[2] } }
    dao.activity().forEach { row ->
        var own = row.times()
        others[row.date to row.lang].orEmpty().forEach { key ->
            val value = known.getValue(key)
            put(key, value)
            own = own.zip(times(value)) { all, other -> all - other }
        }
        if (own.any { it != 0L }) put(activityKey(row, deviceId), timesJson(own))
    }
    val textIds = dao.textIds().associate { it.id to it.syncId }
    dao.shadowAttempts().forEach { row ->
        // Attempts never change; the text may be gone by now, which is no reason to write a new version.
        put(key(row), known[key(row)] ?: buildJsonObject {
            put("sentence", row.sentence); put("engine", row.engine); put("matched", row.matched); put("total", row.total)
            put("paceRatio", row.paceRatio); put("text", row.textId?.let(textIds::get))
        })
    }
    dao.examAttempts().forEach { row ->
        put(key(row), buildJsonObject {
            put("question", row.question); put("answer", row.answer); put("score", row.score); put("note", row.note); put("updatedAt", row.updatedAtMs)
        })
    }
    val sources = dao.studySources()
    sources.forEach { row ->
        put(key(row), buildJsonObject {
            put("kind", row.kind.code); put("skill", row.defaultSkill?.code); put("note", row.note); put("archived", row.archived); put("createdAt", row.createdAt)
        })
    }
    val sourceNames = sources.associate { it.id to it.name }
    dao.studySessions().forEach { row ->
        put(key(row), buildJsonObject {
            put("minutes", row.durationMin); put("skill", row.skill.code); put("source", row.sourceId?.let(sourceNames::get)); put("note", row.note); put("updatedAt", row.updatedAt)
        })
    }
    putAll(grammarProgress(dao))
}

internal suspend fun grammarProgress(dao: ProgressSyncDao): Map<String, JsonElement> = buildMap {
    dao.grammarPrefs().forEach { entry ->
        val lang = entry.key.removePrefix(GRAMMAR_KEY)
        val state = decodeGrammarPrefs(entry.value)
        state.favourites.forEach { put(progressKey(ProgressKinds.GRAMMAR_FAVOURITE, lang, it), JsonPrimitive(true)) }
        state.recents.forEach { put(progressKey(ProgressKinds.GRAMMAR_RECENT, lang, it.id), JsonPrimitive(it.openedAt)) }
    }
}

/** Call inside a transaction. [before] is what [tableProgress] returned in it. */
internal suspend fun applyTableProgress(
    dao: ProgressSyncDao,
    before: Map<String, JsonElement>,
    changes: Map<String, JsonElement?>,
    deleteUnusedSource: suspend (Long) -> Unit,
) {
    fun of(kind: String) = changes.entries.filter { it.key.startsWith(kind + "\t") }.map { Triple(it.key, it.key.keyParts(), it.value?.takeIf { value -> value is JsonObject }?.jsonObject) }

    changes.keys.filter { it.startsWith(ProgressKinds.ACTIVITY + "\t") }.groupBy { key -> key.keyParts().let { it[1] to it[2] } }.forEach { (day, keys) ->
        val row = dao.activity().find { it.date == day.first && it.lang == day.second }
        val sum = keys.fold(row?.times() ?: listOf(0L, 0L, 0L)) { total, key ->
            total.zip(times(changes[key]).zip(times(before[key])) { new, old -> new - old }) { a, b -> a + b }
        }.map { it.coerceAtLeast(0) }
        val updated = ActivityLogEntry(day.first, day.second, sum[0], sum[1], sum[2])
        if (sum.any { it > 0 }) dao.putActivity(updated) else if (row != null) dao.deleteActivity(row)
    }

    of(ProgressKinds.SHADOW).takeIf { it.isNotEmpty() }?.let { attempts ->
        val rows = dao.shadowAttempts().associateBy(::key)
        val textIds = dao.textIds().associate { it.syncId to it.id }
        attempts.forEach { (key, parts, value) ->
            val old = rows[key]
            if (value == null) old?.let { dao.deleteShadowAttempt(it) }
            else if (old == null) dao.insertShadowAttempt(ShadowAttempt(
                lang = parts[1], textId = value.text("text")?.let(textIds::get), sentence = value.text("sentence").orEmpty(),
                chunkIndex = parts[3].toInt(), sentenceIndex = parts[4].toInt(), engine = value.text("engine").orEmpty(),
                matched = value.number("matched").int, total = value.number("total").int, paceRatio = value["paceRatio"]?.jsonPrimitive?.floatOrNull,
                timestampMs = parts[2].toLong(),
            ))
        }
    }

    of(ProgressKinds.EXAM).takeIf { it.isNotEmpty() }?.let { attempts ->
        val rows = dao.examAttempts().associateBy(::key)
        attempts.forEach { (key, parts, value) ->
            if (value == null) rows[key]?.let { dao.deleteExamAttempt(it) }
            else dao.putExamAttempt(ExamAttempt(
                id = rows[key]?.id ?: 0, examId = parts[2], questionId = parts[3], question = value.text("question").orEmpty(), answer = value.text("answer").orEmpty(),
                score = value["score"]?.jsonPrimitive?.doubleOrNull, note = value.text("note").orEmpty(), createdAtMs = parts[4].toLong(),
                updatedAtMs = value.number("updatedAt").long, lang = parts[1],
            ))
        }
    }

    val sourceChanges = of(ProgressKinds.SOURCE)
    // The table allows one spelling of a name; a new spelling takes over the row of the old one.
    suspend fun source(lang: String, name: String) = dao.studySources().find { it.lang == lang && it.name.equals(name, ignoreCase = true) }
    sourceChanges.forEach { (_, parts, value) ->
        if (value == null) return@forEach
        val old = source(parts[1], parts[2])
        val row = StudySource(
            id = old?.id ?: 0, name = parts[2], kind = SourceKind.fromCode(value.text("kind").orEmpty()), defaultSkill = value.text("skill")?.let(StudySkill::fromCode),
            note = value.text("note"), archived = value.number("archived").boolean, createdAt = value.number("createdAt").long, lang = parts[1],
        )
        if (old == null) dao.insertStudySource(row) else if (old.name == row.name || key(old).let { it in changes && changes[it] == null }) dao.updateStudySource(row)
    }
    of(ProgressKinds.SESSION).takeIf { it.isNotEmpty() }?.let { sessions ->
        val rows = dao.studySessions().associateBy(::key)
        sessions.forEach { (key, parts, value) ->
            if (value == null) rows[key]?.let { dao.deleteStudySession(it) }
            else dao.putStudySession(StudySession(
                id = rows[key]?.id ?: 0, date = parts[3].toLong(), durationMin = value.number("minutes").int, skill = StudySkill.fromCode(value.text("skill").orEmpty()),
                sourceId = value.text("source")?.let { source(parts[1], it)?.id }, note = value.text("note"), createdAt = parts[2].toLong(),
                updatedAt = value.number("updatedAt").long, lang = parts[1],
            ))
        }
    }
    // Last, when no session needs them any more.
    sourceChanges.filter { it.third == null }.forEach { (_, parts, _) -> source(parts[1], parts[2])?.takeIf { it.name == parts[2] }?.let { deleteUnusedSource(it.id) } }
}

/** The grammar changes by language. */
internal fun grammarChanges(changes: Map<String, JsonElement?>): Map<String, (GrammarPrefsState) -> GrammarPrefsState> =
    changes.entries.filter { it.key.substringBefore('\t') in setOf(ProgressKinds.GRAMMAR_FAVOURITE, ProgressKinds.GRAMMAR_RECENT) }
        .groupBy { it.key.keyParts()[1] }.mapValues { (_, group) ->
            { state ->
                group.fold(state) { old, (key, value) ->
                    val (kind, _, id) = key.keyParts()
                    when {
                        kind == ProgressKinds.GRAMMAR_FAVOURITE -> old.copy(favourites = if (value == null) old.favourites - id else old.favourites + id)
                        else -> old.copy(recents = old.recents.filterNot { it.id == id } + listOfNotNull(value?.let { GrammarRecent(id, it.jsonPrimitive.long) }))
                    }
                }.let { it.copy(recents = normalizeGrammarRecents(it.recents)) }
            }
        }
