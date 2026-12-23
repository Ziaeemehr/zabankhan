package com.ziaee.zabankhan

import com.ziaee.zabankhan.datapack.LanguageDataPacks
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Reads the bundled German files, which Android unit tests cannot open. */
class GermanContentTest {
    @Test fun grammarIsCompleteAndIndexedOnce() = runTest {
        val pack = assertNotNull(LanguageDataPacks.load("de"))
        val ids = pack.grammar.map { it.id }.toSet()
        assertEquals(71, ids.size)
        assertEquals(ids.sorted(), pack.grammarIndex.flatMap { it.noteIds() }.sorted())
        assertEquals(ids, pack.posters.flatMap { it.notes }.toSet())
        assertEquals(ids, pack.grammarExercises.keys)
        assertTrue(pack.grammarLabels.isNotEmpty())
    }
}
