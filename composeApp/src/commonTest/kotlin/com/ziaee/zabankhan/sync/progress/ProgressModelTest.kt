package com.ziaee.zabankhan.sync.progress

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.*

class ProgressModelTest {
    private val best = progressKey(ProgressKinds.BEST, "dictation_results:fr", "l1")
    private val draft = progressKey(ProgressKinds.PREF, "learning_practice:fr:l1")
    private fun item(at: Long, value: String?) = ProgressItem(at, value?.let(::JsonPrimitive))
    private fun number(at: Long, value: Int) = ProgressItem(at, JsonPrimitive(value))

    private fun merged(key: String, a: ProgressItem, b: ProgressItem): ProgressItem {
        val result = mergeProgress(key, a, b)
        assertEquals(result, mergeProgress(key, b, a), "The order must not matter")
        return result
    }

    @Test fun keepsTheBestScoreAndTheNewestText() {
        assertEquals(number(9, 5), merged(best, number(3, 5), number(9, 2)))
        assertEquals(item(9, "new"), merged(draft, item(3, "older but longer"), item(9, "new")))
        assertEquals(item(0, "longer"), merged(draft, item(0, "longer"), item(0, "short")))
        assertEquals(item(9, null), merged(draft, item(3, "text"), item(9, null)))
        assertEquals(item(9, "again"), merged(draft, item(9, "again"), item(3, null)))
        val times = progressKey(ProgressKinds.ACTIVITY, "2026-12-30", "fr", "phone")
        fun time(vararg ms: Int) = ProgressItem(1, JsonArray(ms.map(::JsonPrimitive)))
        assertEquals(time(5, 7, 0), merged(times, time(5, 1, 0), time(2, 7, 0)))
    }

    @Test fun datesOnlyWhatChangedHere() {
        fun local(current: Map<String, JsonElement>, shadow: Map<String, ProgressShadow>?, remote: Map<String, ProgressItem> = emptyMap(), restored: Boolean = false) =
            localProgress(current, shadow, remote, now = 100, restored = restored)
        val old = JsonPrimitive("old")
        val shadow = mapOf(draft to ProgressShadow(ProgressItem(50, old), progressHash(old)))
        assertEquals(mapOf(draft to ProgressItem(0, old)), local(mapOf(draft to old), null))
        assertEquals(mapOf(draft to ProgressItem(50, old)), local(mapOf(draft to old), shadow))
        assertEquals(mapOf(draft to item(100, "new")), local(mapOf(draft to JsonPrimitive("new")), shadow))
        assertEquals(mapOf(draft to item(100, null)), local(emptyMap(), shadow))
        val ahead = mapOf(draft to ProgressShadow(ProgressItem(500, old), progressHash(old)))
        assertEquals(mapOf(draft to item(501, "new")), local(mapOf(draft to JsonPrimitive("new")), ahead), "A slow clock")
        assertEquals(mapOf(draft to ProgressItem(901, old)), local(mapOf(draft to old), shadow, mapOf(draft to item(900, "x")), restored = true))
        assertEquals(mapOf(draft to ProgressItem(50, old)), local(emptyMap(), shadow, restored = true), "Missing after a restore is not deleted")
        assertEquals(mapOf(draft to ProgressItem(100, old)), local(mapOf(draft to old), shadow, restored = true))
        assertEquals(mapOf(draft to ProgressItem(50, old)), local(emptyMap(), mapOf(draft to ProgressShadow(ProgressItem(50, old), null))), "Never stored here")
    }

    @Test fun refusesFilesOfOthersAndOfTheFuture() {
        fun file(version: Int, account: String, device: String) = progressJson.encodeToString(ProgressFile.serializer(), ProgressFile(version, account, device, emptyMap()))
        assertEquals("d", decodeProgressFile(file(1, "a", "d"), "a", "d").deviceId)
        for (text in listOf(file(2, "a", "d"), file(1, "b", "d"), file(1, "a", "e"))) assertFailsWith<IllegalArgumentException> { decodeProgressFile(text, "a", "d") }
    }

    private fun mistake(id: String, path: String = "", turn: String = id) =
        """{"text":"$id","lessonId":"l","turnId":"$turn","path":"$path"}"""

    @Test fun carriesPreferencesToAnotherDevice() {
        val results = stringPreferencesKey("dictation_results:fr")
        val mistakes = stringPreferencesKey("dictation_mistakes:fr")
        val done = stringSetPreferencesKey("resources_done")
        val finished = stringPreferencesKey("daily_finished_lessons")
        val writing = stringPreferencesKey("writing:custom:fr")
        val sound = stringPreferencesKey("dictation_key_sound")
        val answers = stringPreferencesKey("learning_practice:fr:l1")
        val phone = mutablePreferencesOf(
            results to """{"l1":4,"l2":5}""", mistakes to "[${mistake("m1")},${mistake("card", turn = "card-7")},${mistake("file", path = "/a.mp4")}]",
            done to setOf("r1"), finished to """{"2026-12-30":["l1"]}""", writing to """{"folders":["F"],"topics":[{"id":"t1","title":"T","question":"Q"}]}""",
            answers to "Bonjour", sound to "SOFT",
        )
        val mac = mutablePreferencesOf(results to """{"l3":1}""", mistakes to "[${mistake("m2")},${mistake("mine", path = "/b.mp4")}]", done to setOf("r2"))
        val sent = preferenceProgress(phone)
        applyPreferenceProgress(mac, sent)
        assertEquals("""{"l3":1,"l1":4,"l2":5}""", mac[results])
        assertEquals(listOf("m1", "m2", "mine"), Regex(""""text":"([a-z0-9]+)"""").findAll(mac[mistakes]!!).map { it.groupValues[1] }.toList())
        assertEquals(setOf("r1", "r2"), mac[done])
        assertEquals("Bonjour", mac[answers])
        assertNull(mac[sound], "Settings stay on their device")
        assertEquals(sent, preferenceProgress(mac).filterKeys { it in sent })
        applyPreferenceProgress(mac, sent.mapValues { null })
        assertEquals("""{"l3":1}""", mac[results])
        assertEquals(setOf("r2"), mac[done])
        assertNull(mac[answers])
        assertTrue(preferenceProgress(mac).keys.none { it in sent })
    }
}
