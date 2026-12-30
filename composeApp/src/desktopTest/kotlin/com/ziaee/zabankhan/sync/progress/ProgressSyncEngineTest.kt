package com.ziaee.zabankhan.sync.progress

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.grammar.GrammarPrefs
import com.ziaee.zabankhan.translate.KeyValueCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpMethod
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.*

private val results = stringPreferencesKey("dictation_results:fr")
private val draft = stringPreferencesKey("learning_practice:fr:l1")

class ProgressSyncEngineTest {
    /** The files of the fake Drive; the name is the id too. */
    private val drive = mutableMapOf<String, String>()
    private var uploads = 0
    private var clock = 1_000L
    private val http = HttpClient(MockEngine { request ->
        val path = request.url.encodedPath
        respond(when {
            request.method != HttpMethod.Get -> {
                val parts = request.body.toByteArray().decodeToString().split("\r\n\r\n")
                val name = Regex(""""name":"([^"]+)"""").find(parts[1])!!.groupValues[1]
                drive[name] = parts[2].substringBeforeLast("\r\n--").substringBefore("\r\n--")
                uploads++
                "{}"
            }
            path.endsWith("/about") -> """{"user":{"permissionId":"acct"}}"""
            path.endsWith("/files") -> drive.keys.joinToString(",", """{"files":[""", "]}") { """{"id":"$it","name":"$it"}""" }
            else -> drive.getValue(path.substringAfterLast('/'))
        })
    })
    private val root: File = Files.createTempDirectory("zabankhan-progress-").toFile()

    private inner class Device(val name: String) {
        private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val database = desktopDatabase(root.resolve("$name.db").absolutePath)
        val store = createPrefsStore(root.resolve("$name.preferences_pb").absolutePath, scope)
        val grammar = GrammarPrefs(object : KeyValueCache {
            override suspend fun get(key: String) = database.cache().get(key)
            override suspend fun put(key: String, value: String) = database.cache().put(CacheEntry(key, value))
        }, "fr")
        var backups = 0
        private val engine = ProgressSyncEngine(database, store, http, name, { ++clock }) { _, change -> grammar.update(change) }
        suspend fun sync() = engine.syncOnce("token") { backups++ }
        suspend fun study(ms: Long, date: String = "2026-12-30") {
            val row = database.activity().get(date, "fr") ?: ActivityLogEntry(date, "fr")
            database.activity().upsert(row.copy(readingMs = row.readingMs + ms))
        }
        suspend fun studied(date: String = "2026-12-30") = database.activity().get(date, "fr")?.readingMs
        suspend fun state() = preferenceProgress(store.data.first()) + tableProgress(database.progressSync(), emptyMap(), "all")
        fun close() { database.close(); scope.cancel() }
    }

    private fun devices(block: suspend (Device, Device) -> Unit) = runBlocking {
        val phone = Device("phone"); val mac = Device("mac")
        try { block(phone, mac) } finally { phone.close(); mac.close(); http.close(); root.deleteRecursively() }
    }

    /** After this both devices have seen everything; one more round changes nothing. */
    private suspend fun settle(phone: Device, mac: Device) {
        phone.sync(); mac.sync(); phone.sync()
        val state = phone.state()
        assertEquals(state, mac.state())
        mac.sync()
        val before = uploads
        phone.sync(); mac.sync()
        assertEquals(before, uploads, "A sync without changes uploads nothing")
        assertEquals(state, phone.state())
        assertEquals(state, mac.state())
    }

    @Test fun carriesResultsWritingAndDeletions() = devices { phone, mac ->
        phone.store.edit { it[results] = """{"l1":5,"l2":2}"""; it[draft] = "from the phone, long" }
        mac.store.edit { it[results] = """{"l2":4}""" }
        settle(phone, mac)
        assertEquals(progressJson.parseToJsonElement("""{"l1":5,"l2":4}"""), progressJson.parseToJsonElement(mac.store.data.first()[results]!!))
        mac.store.edit { it[draft] = "short" }
        settle(phone, mac)
        assertEquals("short", phone.store.data.first()[draft])
        phone.store.edit { it.remove(draft) }
        settle(phone, mac)
        assertNull(mac.store.data.first()[draft])
        assertEquals(1, mac.backups, "Only the first sync makes a backup")
    }

    @Test fun addsUpStudyTimeOfBothDevicesOnce() = devices { phone, mac ->
        phone.study(100); mac.study(30); mac.study(7, "2026-12-29")
        settle(phone, mac)
        assertEquals(130, phone.studied()); assertEquals(130, mac.studied()); assertEquals(7, phone.studied("2026-12-29"))
        phone.study(5); mac.study(1)
        settle(phone, mac)
        assertEquals(136, phone.studied()); assertEquals(136, mac.studied())
    }

    @Test fun countsStudyTimeFromTheSameBackupOnce() = devices { phone, mac ->
        phone.study(100); mac.study(100)
        settle(phone, mac)
        assertEquals(100, mac.studied())
        mac.study(1)
        settle(phone, mac)
        assertEquals(101, phone.studied())
    }

    @Test fun carriesTables() = devices { phone, mac ->
        val log = phone.database.studyLog()
        val book = log.insertSource(StudySource(name = "Livre", kind = SourceKind.BOOK, createdAt = 1, lang = "fr"))
        phone.database.progressSync().putStudySession(StudySession(date = 20_000, durationMin = 25, skill = StudySkill.CO, sourceId = book, createdAt = 5, updatedAt = 5, lang = "fr"))
        phone.database.progressSync().putExamAttempt(ExamAttempt(examId = "tcf", questionId = "q", question = "Q", answer = "A", score = 3.5, note = "", createdAtMs = 7, updatedAtMs = 7, lang = "fr"))
        phone.database.progressSync().insertShadowAttempt(ShadowAttempt(lang = "fr", textId = null, sentence = "Bonjour", chunkIndex = 0, sentenceIndex = 1, engine = "x", matched = 1, total = 1, paceRatio = 1.25f, timestampMs = 9))
        phone.grammar.toggleFavourite("articles"); mac.grammar.opened("verbs")
        settle(phone, mac)
        val dao = mac.database.progressSync()
        val session = dao.studySessions().single()
        assertEquals("Livre", dao.studySources().single { it.id == session.sourceId }.name)
        assertEquals("A", dao.examAttempts().single().answer)
        assertEquals(1.25f, dao.shadowAttempts().single().paceRatio)
        assertEquals(setOf("articles"), mac.grammar.state.value.favourites)
        assertEquals(listOf("verbs"), phone.grammar.state.value.recents.map { it.id })

        val macBook = dao.studySources().single()
        dao.updateStudySource(macBook.copy(name = "livre"))
        settle(phone, mac)
        assertEquals("livre", phone.database.progressSync().studySources().single().name)

        dao.deleteStudySession(session); mac.database.studyLog().deleteSourceIfUnused(macBook.id)
        dao.deleteExamAttempt(dao.examAttempts().single())
        settle(phone, mac)
        assertEquals(emptyList(), phone.database.progressSync().studySources())
        assertEquals(emptyList(), phone.database.progressSync().examAttempts())
    }

    @Test fun aCompletedDayStaysComplete() = devices { phone, mac ->
        val days = stringPreferencesKey("daily_plan_days")
        val day = "2026-12-30|fr"
        phone.sync(); mac.sync()
        phone.store.edit { it[days] = """{"$day":{"lesson":true}}"""; it[stringPreferencesKey("daily_finished_lessons")] = """{"$day":["l1"]}""" }
        phone.sync()
        // The other device had not synced yet and made a plan of its own, later.
        mac.store.edit { it[days] = """{"$day":{"readingMinutes":5}}""" }
        settle(phone, mac)
        assertEquals("""{"$day":{"lesson":true}}""", mac.store.data.first()[days])
        // A new plan chosen after that still counts.
        mac.store.edit { it[days] = """{"$day":{"videoMinutes":7}}""" }
        settle(phone, mac)
        assertEquals("""{"$day":{"videoMinutes":7}}""", phone.store.data.first()[days])
    }

    @Test fun lostPreferencesComeBackInsteadOfBeingDeletedElsewhere() = devices { phone, mac ->
        phone.store.edit { it[results] = """{"l1":5}""" }
        settle(phone, mac)
        mac.store.edit { it.clear() }
        mac.sync(); phone.sync()
        assertEquals("""{"l1":5}""", mac.store.data.first()[results])
        assertEquals("""{"l1":5}""", phone.store.data.first()[results])
    }

    @Test fun anOlderBackupDoesNotDeleteNewerProgress() = devices { phone, mac ->
        phone.store.edit { it[results] = """{"l1":5}""" }
        settle(phone, mac)
        phone.store.edit { it[results] = """{"l1":5,"l2":3}""" }
        settle(phone, mac)
        mac.store.edit { it[results] = """{"l1":5}""" }
        mac.database.sync().setMetadata(SyncMetadataEntry("progress_restore_pending", "1"))
        mac.sync()
        assertEquals("""{"l1":5,"l2":3}""", mac.store.data.first()[results])
        assertNull(mac.database.sync().getMetadata("progress_restore_pending"))
        settle(phone, mac)
    }

    @Test fun keepsItemsOfANewerApp() = devices { phone, mac ->
        phone.sync()
        val name = "${PROGRESS_FILE_PREFIX}phone.json"
        drive[name] = progressJson.encodeToString(decodeProgressFile(drive.getValue(name), "acct", "phone").copy(items = mapOf("future\tx" to ProgressItem(5, kotlinx.serialization.json.JsonPrimitive("?")))))
        mac.sync()
        assertTrue("future" in drive.getValue("${PROGRESS_FILE_PREFIX}mac.json"))
        settle(phone, mac)
    }
}
