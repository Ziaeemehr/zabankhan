package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.lang.Languages
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class VideoPronunciationTest {
    @Test fun normalizationAndShardKeyMatchTheBuilderScript() {
        // Expected values come from tools/video_pron/build_pack.py (norm_text, shard_of).
        assertEquals("l oeuf tres bon ca va", normalizePronunciationText("L'Œuf, très-bon !  Ça va"))
        assertEquals("94", pronunciationShardKey("poule"))
        assertEquals("59", pronunciationShardKey("sais"))
        assertEquals("chair", pronunciationLookupWord("chair de poule")) // ties keep the first word
        assertEquals("blanche", pronunciationLookupWord("poule blanche"))
        assertNull(pronunciationLookupWord("l a"))
    }

    @Test fun germanUmlautsAreNotFoldedLikeTheBuilderScript() {
        val kept = Languages.GERMAN.distinctAccents
        assertEquals("schön straße cafe", normalizePronunciationText("Schön, Straße! Café", kept))
        assertEquals("fa", pronunciationShardKey("schön"))
        assertEquals("18", pronunciationShardKey("straße"))
        assertNull(pronunciationMatch("Das ist schon gut.", "schön", kept))
        assertEquals(listOf(8..12), pronunciationMatch("Das ist schön.", "Schön", kept)?.words)
        assertEquals(12..21, PronunciationPhrases(mapOf("sehr schön" to 0)).suggest("sehr schon, sehr schön", Languages.GERMAN))
    }

    @Test fun spanishFoldsVowelAccentsAndDiaeresisButKeepsEnye() {
        val kept = Languages.SPANISH.distinctAccents
        assertEquals("año ano pinguino cancion", normalizePronunciationText("«AÑO», ano, ¡pingüino! ¿Canción?", kept))
        assertEquals("año pinguino", normalizePronunciationText("an\u0303o pingu\u0308ino", kept))
        assertNull(pronunciationMatch("Es un ano.", "año", kept))
        assertEquals(listOf(6..9), pronunciationMatch("Es un an\u0303o.", "año", kept)?.words)
    }

    @Test fun italianFoldsVowelAccentsAndIndexesElidedWords() {
        val kept = Languages.ITALIAN.distinctAccents
        assertEquals("l amico un amica dell acqua dov e quest anno c e",
            normalizePronunciationText("L'amico, un’amica, dell’acqua: dov'è? Quest’anno c’è!", kept))
        assertEquals(listOf(5..9), pronunciationMatch("Dell’acqua.", "acqua", kept)?.words)
        assertEquals(listOf(0..6), pronunciationMatch("Perche\u0301?", "perchè", kept)?.words)
    }

    @Test fun russianFoldsStressAndYoButKeepsShortI() {
        val kept = Languages.RUSSIAN.distinctAccents
        assertEquals("все еще мой йод", normalizePronunciationText("Всё ещё мо\u0301й и\u0306од!", kept))
        assertNull(pronunciationMatch("Мои книги.", "мой", kept))
    }

    @Test fun searchesOneShardVerifiesItAndReusesTheCache() = runTest {
        val key = pronunciationShardKey("chair")
        val shard = """{"chair":[[0,1000,2500,"Ça me donne la chair de poule."],[1,5,9,"La chair est fraîche."]]}"""
        val sha = shard.encodeUtf8().sha256().hex()
        val index = """{"lang":"fr","shard_count":256,"videos":[["vid1","Chan A",1],["vid2","Chan B",0]],"shards":{"$key":"$sha"}}"""
        val requests = mutableListOf<String>()
        val http = HttpClient(MockEngine { request ->
            requests += request.url.encodedPath
            when {
                request.url.encodedPath.endsWith("/fr/index.json") -> respond(index, HttpStatusCode.OK)
                request.url.encodedPath.endsWith("/fr/shards/$key.json") -> respond(shard, HttpStatusCode.OK)
                else -> respond("", HttpStatusCode.NotFound)
            }
        })
        val fs = FileSystem.SYSTEM
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "video-pronunciation-${Random.nextLong()}"
        try {
            val repo = VideoPronunciationRepository(http, root, fs, { "https://example.test/vp" })
            val hits = repo.search(Languages.FRENCH, "Chair de poule")
            assertEquals(listOf(PronunciationHit("vid1", "Chan A", 1000, 2500, "Ça me donne la chair de poule.")), hits)
            assertEquals(2, requests.size)
            assertEquals(emptyList(), repo.search(Languages.FRENCH, "chair noire"))
            assertEquals(2, requests.size) // index and shard are cached
            assertEquals(emptyList(), repo.search(Languages.FRENCH, "zzzzzz")) // not in the index: no request
            assertEquals(2, requests.size)
        } finally { fs.deleteRecursively(root) }
    }

    @Test fun rejectsAShardWhoseChecksumDoesNotMatch() = runTest {
        val key = pronunciationShardKey("poule")
        val index = """{"lang":"fr","shard_count":256,"videos":[["vid1","Chan A",1]],"shards":{"$key":"deadbeef"}}"""
        val http = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("index.json")) respond(index, HttpStatusCode.OK)
            else respond("""{"poule":[]}""", HttpStatusCode.OK)
        })
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "video-pronunciation-${Random.nextLong()}"
        try {
            assertFails { VideoPronunciationRepository(http, root, FileSystem.SYSTEM, { "https://example.test/vp" }).search(Languages.FRENCH, "poule") }
        } finally { FileSystem.SYSTEM.deleteRecursively(root) }
    }

    @Test
    fun matchIgnoresAccentsCaseAndApostrophes() {
        assertEquals(listOf(5..5, 7..8, 10..13, 15..19), pronunciationMatch("Oui, s\u2019il vous plait.", "S'IL vous plaît")?.words)
        assertEquals(listOf(7..14), pronunciationMatch("Il y a personne ici", "Personne")?.words)
        assertEquals(null, pronunciationMatch("une personne", "personnes"))
    }

    @Test
    fun matchAllowsOneExtraWordButHighlightsOnlyQueryWords() {
        val m = pronunciationMatch("Oui j'ai hâte de le voir", "j'ai hâte de voir")!!
        assertEquals(1, m.extraWords)
        assertEquals(listOf("j", "ai", "hâte", "de", "voir"), m.words.map { "Oui j'ai hâte de le voir".substring(it.first, it.last + 1) })
        assertEquals(null, pronunciationMatch("j'ai hâte de le bien voir", "j'ai hâte de voir"))
        assertEquals(0, pronunciationMatch("le voir et j'ai hâte de voir", "j'ai hâte de voir")!!.extraWords)
    }
}
