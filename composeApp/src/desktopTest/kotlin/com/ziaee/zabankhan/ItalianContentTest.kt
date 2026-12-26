package com.ziaee.zabankhan

import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ItalianContentTest {
    @Test fun grammarIsCompleteAndIndexedOnce() = runTest {
        val pack = assertNotNull(LanguageDataPacks.load(Languages.ITALIAN.code))
        val ids = pack.grammar.map { it.id }.toSet()
        assertTrue(ids.isNotEmpty())
        assertEquals(pack.grammar.size, ids.size)
        assertEquals(ids.sorted(), pack.grammarIndex.flatMap { it.noteIds() }.sorted())
        assertEquals(ids, pack.posters.flatMap { it.notes }.toSet())
        assertEquals(ids, pack.grammarExercises.keys)
        assertTrue(pack.grammarLabels.isNotEmpty())
        assertTrue(pack.questions.tasks.isEmpty())
    }
}
