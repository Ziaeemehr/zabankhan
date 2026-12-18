package com.ziaee.zabankhan.dictionary

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Fixtures are trimmed copies of content-tools/out/en output.
class EnglishDictionaryTest {
    private val v2Shard = """{"entries":[[2619,"half","adjective",4,"/ˈhæf/","","",[["Consisting of a half (½, 50%).","نیم",[],[],[["a half dollar","",""]],[]],["Having one parent (rather than two) in common.","",[],["partial"],[["a half brother or half sister","",""]],["whole"]]],{},["half again"],[],["number","beer"],"/ˈhɑːf/"]],
        "redirects":{"went":[[73029,8],[650,1]]},"targets":{"73029":["gan","verb"],"650":["go","verb"]},"form_labels":["alt","past;pp","ppr","pl","3s","comp","sup","form","past","pp"]}"""
    private val learnerShard = """{"entries":[{"word":"go","pos":"verb","ipa":"/ɡoʊ/","uk":"/ɡəʊ/","freq":5,"senses":[{"d":"To move through space.","ex":"Why don’t you go with us?","syn":["move","fare"],"ant":["freeze","halt"],"reg":"informal"}],"more":["To leave"],"phrases":[],"family":["going"],"forms":{"past":["went"]}}],"redirects":{"went":[["gan","verb"],["go","verb"]]}}"""

    @Test fun v2EntryReadsFamilyUkIpaAndAntonyms() {
        val shard = decodeDictionaryShard(Json.parseToJsonElement(v2Shard))
        val e = shard.entries.single()
        assertEquals("/ˈhæf/", e.ipa)
        assertEquals("/ˈhɑːf/", e.ipaUk)
        assertEquals(listOf("number", "beer"), e.familyWords)
        assertTrue(e.monolingualDefinitions.isEmpty())
        assertEquals(listOf("whole"), e.senses[1].antonyms)
        assertEquals(listOf("partial"), e.senses[1].synonyms)
        assertEquals("نیم", e.senses[0].fa)
    }

    @Test fun frenchShapeStillIgnoresEnglishSlots() {
        val row = Json.parseToJsonElement("""[1,"chat","noun",3,"/ʃa/","m","",[["cat","",[],[],[]]],{},[],[],["le chat"],[["chaton","noun"]]]""")
        val e = decodeDictionaryEntry(row)
        assertEquals("", e.ipaUk)
        assertEquals(listOf(DictionaryHeadword("chaton", "noun")), e.wordFamily)
        assertEquals(1, e.monolingualDefinitions.size)
    }

    @Test fun learnerEntryParses() {
        val e = decodeLearnerShard(Json.parseToJsonElement(learnerShard)).single()
        assertEquals("go", e.word)
        assertEquals(listOf("freeze", "halt"), e.senses[0].antonyms)
        assertEquals(listOf("move", "fare"), e.senses[0].synonyms)
        assertEquals("informal", e.senses[0].register)
        assertEquals(listOf("going"), e.family)
    }

    @Test fun wentRedirectsToGo() {
        val shard = decodeDictionaryShard(Json.parseToJsonElement(v2Shard))
        val r = shard.redirectsFor("went")
        assertEquals(listOf("gan", "go"), r.map { it.lemma })
        assertEquals(listOf("past", "pp"), r.last().labels)
    }
}
