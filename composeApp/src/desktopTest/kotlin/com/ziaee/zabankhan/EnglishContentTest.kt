package com.ziaee.zabankhan

import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.learning.ENGLISH_CONTENT_BASE
import com.ziaee.zabankhan.learning.LearningPackRepository
import com.ziaee.zabankhan.learning.LearningPackRepositoryTest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Reads the bundled English files, which Android unit tests cannot open. */
class EnglishContentTest {
    @Test fun grammarIsCompleteAndIndexedOnce() = runTest {
        val pack = assertNotNull(LanguageDataPacks.load("en"))
        assertEquals(pack.grammar.map { it.id }.sorted(), pack.grammarIndex.flatMap { it.noteIds() }.sorted())
        assertTrue(pack.grammar.size >= 57)
        assertTrue(pack.posters.isNotEmpty())
        assertTrue(pack.grammarExercises.keys.all { key -> pack.grammar.any { it.id == key } })
    }

    @Test fun packsComeFromTheirOwnAddress() = runTest {
        val http = HttpClient(MockEngine { respond("""{"schemaVersion":1,"packs":[]}""") })
        try {
            val catalog = LearningPackRepository(http, LearningPackRepositoryTest.MemoryStorage(), FileSystem.SYSTEM_TEMPORARY_DIRECTORY).fetchCatalog("en")
            for (level in listOf("A1", "A2", "B1")) assertEquals(ENGLISH_CONTENT_BASE, catalog.newestFor("en", level)?.base)
        } finally { http.close() }
    }
}
