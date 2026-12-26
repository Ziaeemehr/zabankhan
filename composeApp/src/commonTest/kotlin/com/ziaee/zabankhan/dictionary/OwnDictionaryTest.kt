package com.ziaee.zabankhan.dictionary

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.loadLemmaLexicon
import com.ziaee.zabankhan.translate.ExampleSource
import com.ziaee.zabankhan.translate.TranslationRepository
import com.ziaee.zabankhan.translate.TranslationOverrides
import com.ziaee.zabankhan.translate.InMemoryKeyValueCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path
import okio.Source
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFails

class OwnDictionaryTest {
    @Test fun persianSearchRanksAndDeduplicatesWhileKeepingTheMatchingMeaning() {
        val rows = decodeReverseDictionaryShard("""[
            ["کتابخوان",1,"lecteur","noun",2,"","کتاب‌خوان"],
            ["کتابخوان",2,"liseur","noun",3,"","کتاب‌خوان"],
            ["کتابخوانحرفهای",1,"lecteur","noun",2,"","کتاب‌خوان حرفه‌ای"],
            ["کتابخواندن",3,"lire","verb",5,"","کتاب خواندن"]
        ]""")
        assertTrue(hasPersianSearchInput("كِتاب خوان"))
        assertFalse(hasPersianSearchInput("lire"))
        assertTrue(hasPersianSearchInput("ﻛﺘﺎﺏ"))
        assertEquals("کتاب", normalizePersianSearch("ﻛﺘﺎﺏ"))
        assertEquals("آرام", normalizePersianSearch("ا\u0653رام"))
        assertEquals("زیبایی", normalizePersianSearch("زِيبَايى"))
        val exact = rows.searchPersian(normalizePersianSearch("كِتاب خوان"), 10)
        assertEquals(listOf("liseur", "lecteur", "lire"), exact.map { it.headword.word })
        assertEquals("کتاب‌خوان", exact.first().meaning)
        assertEquals(listOf("lire"), rows.searchPersian("کتابخو", 1).map { it.headword.word })
        assertEquals(listOf("lire"), rows.searchPersian(normalizePersianSearch("کتاب‌خواند"), 10).map { it.headword.word })
    }

    @Test fun legacyOfflinePackUpgradesAdditivelyAndDownloadsPersianSearch() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-persian-search-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        var online = true
        var published = false
        var forwardRequests = 0
        var reverseRequests = 0
        val http = HttpClient(MockEngine { request ->
            check(online) { "Offline" }
            when (request.url.encodedPath.substringAfterLast('/')) {
                "index.json" -> {
                    val reverse = if (published) ""","reverse":{"fa":["reverse-fa-0632","reverse-fa-06a9"]}""" else ""
                    respond("""{"lang":"fr","format":2,"version":1,"shards":["jo"]$reverse}""")
                }
                "reverse-fa-0632.json" -> {
                    reverseRequests++
                    respond("""[["زیبا",7,"joli","adjective",4,"","زیبا"]]""")
                }
                "reverse-fa-06a9.json" -> respond("[]")
                "jo.json" -> {
                    forwardRequests++
                    respond("""{"entries":[[7,"joli","adjective",4,"","","",[["nice","دلپذیر"],["pretty","زیبا"]]]]}""")
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            dictionary.downloadAll(lang) { _, _ -> }
            assertTrue(dictionary.status(lang).complete)
            online = false
            assertTrue(dictionary.searchPersian("زیبا", lang).isEmpty())
            assertEquals("joli", dictionary.search("joli", lang).first().word)
            online = true
            published = true
            val lazy = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            assertEquals("joli", lazy.searchPersian("زیبا", lang).single().headword.word)
            assertEquals(1, reverseRequests)
            assertFalse(fs.exists(root / lang.code / "v2" / "reverse-fa-06a9.json"))
            val progress = mutableListOf<Pair<Int, Int>>()
            dictionary.downloadAll(lang) { done, total -> progress += done to total }
            assertEquals(listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), progress)
            assertTrue(dictionary.status(lang).complete)
            assertEquals(1, forwardRequests)
            assertEquals(1, reverseRequests)
            online = false
            val restarted = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            val hit = restarted.searchPersian("زيبا", lang).single()
            assertEquals("زیبا", hit.meaning)
            val entry = restarted.lookup(hit.headword.word, lang, exactEntry = hit.headword).entries.single()
            assertEquals(listOf("دلپذیر", "زیبا"), entry.persian)
            restarted.delete(lang)
            assertEquals(0, restarted.status(lang).total)
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun repeatedSearchReusesDecodedFilesAndKeepsPackOrderForRankTies() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-cache-${Random.nextLong()}"
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        val reads = mutableListOf<String>()
        val fs = object : ForwardingFileSystem(FileSystem.SYSTEM) {
            override fun source(file: Path): Source {
                reads += file.name
                return super.source(file)
            }
        }
        val http = HttpClient(MockEngine { request ->
            when (request.url.encodedPath.substringAfterLast('/')) {
                "index.json" -> respond("""{"lang":"${lang.code}","format":2,"version":1,"shards":["ca"]}""")
                "ca.json" -> respond("""{"entries":[[1,"cas","noun",5],[2,"calme","noun",5]]}""")
                else -> error("Unexpected dictionary request")
            }
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            dictionary.downloadAll(lang) { _, _ -> }
            assertEquals(listOf("cas", "calme"), dictionary.search("ca", lang).map { it.word })
            assertEquals(listOf("calme"), dictionary.search("cal", lang).map { it.word })
            assertEquals(listOf("cas", "calme"), dictionary.search("ca", lang).map { it.word })
            assertEquals(listOf("ca.json"), reads)
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun packPersianIsMachineGeneratedButUserOverrideIsNot() = runTest {
        val http = HttpClient(MockEngine { error("Meanings should not require the network") })
        val cache = InMemoryKeyValueCache()
        val repository = TranslationRepository(http, cache, null)
        val dictionary = OwnDictionary(http, cache, FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "meaning-provenance")
        val entry = decodeDictionaryShard(Json.parseToJsonElement("""{"entries":[[7,"prendre","verb",5,"","","",[["to take","گرفتن",[],[],[]]],{},[],[]]],"form_labels":[],"redirects":{},"targets":{}}"""), emptyList()).entries.single()
        try {
            val persian = dictionary.meaning(entry, Languages.FRENCH, Languages.PERSIAN.code, repository)
            assertEquals(listOf("گرفتن"), persian.meanings)
            assertTrue(persian.machineTranslated)
            assertEquals(ExampleSource.MODEL, persian.translations.single().source)
            assertEquals(persian.translations.single(), dictionary.senseMeanings(entry, Languages.PERSIAN.code, repository).single().translation)
            assertFalse(dictionary.meaning(entry, Languages.FRENCH, Languages.ENGLISH.code, repository).machineTranslated)

            TranslationOverrides(cache).putOverride(
                "to take", Languages.ENGLISH.code, Languages.PERSIAN.code, "برداشتن")
            val withoutPersian = entry.copy(senses = entry.senses.map { it.copy(fa = "") })
            val edited = dictionary.meaning(withoutPersian, Languages.FRENCH, Languages.PERSIAN.code, repository)
            assertEquals(listOf("برداشتن"), edited.meanings)
            assertFalse(edited.machineTranslated)
            assertEquals(ExampleSource.EDITED, edited.translations.single().source)
        } finally { http.close() }
    }

    @Test fun monolingualPackParsesAndResolvesInflectedForms() = runTest {
        val indexJson = """{"lang":"fr","format":1,"version":1,"entries":3,"shards":["al","be","ch"],"sources":"French Wiktionnaire via Kaikki Wiktextract (CC BY-SA 4.0)","license":"https://creativecommons.org/licenses/by-sa/4.0/"}"""
        val alJson = """{"entries":[{"word":"aller","pos":"verb","gender":"","senses":[{"definition":"Se déplacer d'un lieu à un autre.","tags":[],"example":"Nous allons au marché."},{"definition":"Convenir, être dans un état donné.","tags":["informal"],"example":"Comment allez-vous ?"},{"definition":"Se mouvoir vers un lieu.","tags":["dated"],"example":""}]}]}"""
        val beJson = """{"entries":[{"word":"beau","pos":"adjective","gender":"","senses":[{"definition":"Qui plaît par sa forme ou son apparence.","tags":[],"example":"Un beau jardin."}]}]}"""
        val index = Json.parseToJsonElement(indexJson).jsonObject
        val shard = Json.parseToJsonElement(alJson)
        val entries = decodeMonolingualShard(shard)
        assertEquals(3, index["entries"]?.toString()?.toInt())
        val lexicon = loadLemmaLexicon("allions\taller\nbelles\tbeau", "", Languages.FRENCH)
        assertEquals("aller", lookupMonolingualDefinitions("allions", lexicon, entries, Languages.FRENCH).single().word)
        assertEquals("beau", lookupMonolingualDefinitions("belles", lexicon, entries + decodeMonolingualShard(
            Json.parseToJsonElement(beJson)), Languages.FRENCH).single().word)
        val aller = entries.single()
        assertEquals("Se déplacer d'un lieu à un autre.", aller.senses.first().definition)
        assertEquals("Nous allons au marché.", aller.senses.first().example)
    }

    @Test fun learnerPackDecodesFullAndMinimalEntries() {
        val entries = decodeLearnerShard(Json.parseToJsonElement("""{"entries":[{"word":"abandonner","pos":"verb","senses":[{"d":"Renoncer.","ex":"Il abandonne.","reg":"familier","syn":["quitter"],"ant":["continuer"]}],"more":["Cesser de soutenir."],"phrases":[{"p":"abandonner à","d":"Laisser."}],"pattern":"abandonner qqn","note":"Attention.","family":["abandon"]},{"word":"abri","pos":"noun","senses":[{"d":"Lieu protégé."}]}]}"""))
        assertEquals(2, entries.size)
        assertEquals(LearnerSense("Renoncer.", "Il abandonne.", "familier", listOf("quitter"), listOf("continuer")), entries[0].senses.single())
        assertEquals(LearnerPhrase("abandonner à", "Laisser."), entries[0].phrases.single())
        assertEquals(listOf("Cesser de soutenir."), entries[0].more)
        assertEquals("abandonner qqn", entries[0].pattern)
        assertEquals("Attention.", entries[0].note)
        assertEquals(listOf("abandon"), entries[0].family)
        assertEquals(LearnerEntry("abri", "noun", listOf(LearnerSense("Lieu protégé.")), emptyList(), emptyList(), "", "", emptyList()), entries[1])
    }

    @Test fun splitAwareShardKeysMatchBuilderRule() {
        val split = setOf("se", "de", "a_", "_i")
        assertEquals("des", dictionaryShardKey("des", split))
        assertEquals("des", dictionaryShardKey("désormais", split))
        assertEquals("se_", dictionaryShardKey("se rendre compte", split))
        assertEquals("a__", dictionaryShardKey("à", split))
        assertEquals("_il", dictionaryShardKey("œil", split))
        assertEquals("se", dictionaryShardKey("se rendre compte"))
        assertEquals("de", dictionaryShardKey("désormais"))
        assertEquals("de", dictionaryShardKey("des"))
        assertEquals("a_", dictionaryShardKey("à"))
        assertEquals("_i", dictionaryShardKey("œil"))
    }

    @Test fun decodesCompactEntryAndAudioPrefix() {
        val shard = decodeDictionaryShard(Json.parseToJsonElement("""{"entries":[[7,"prendre","verb",5,"/pʁɑ̃dʁ/","",[0,"take.mp3"],[["to take","گرفتن",["transitive"],["saisir"],[["prends ma main","take my hand",""]]]],{"past_participle":"pris"},["prendre feu"],[]]],"form_labels":[],"redirects":{},"targets":{}}"""), listOf("https://audio/"))
        val entry = shard.entries.single()
        assertEquals(7L, entry.id)
        assertEquals("https://audio/take.mp3", entry.audio)
        assertEquals(listOf("pris"), entry.forms["pp"])
        assertEquals("take my hand", entry.senses.single().examples.single().en)
        assertEquals(listOf("prendre feu"), entry.expressions)
    }

    @Test fun redirectResolutionAndFormLabelsDecodeFromCompactShard() {
        val shard = decodeDictionaryShard(Json.parseToJsonElement("""{"entries":[],"form_labels":["imp.2s;ind.pres.1s,2s"],"redirects":{"prends":[[7,0]]},"targets":{"7":["prendre","verb"]}}"""))
        val redirect = shard.redirects.getValue("prends").single()
        assertEquals("prendre", redirect.lemma)
        assertEquals("verb", redirect.pos)
        assertEquals(listOf("imp.2s", "ind.pres.1s,2s"), redirect.labels)
        assertEquals(listOf(listOf("imp", "2s"), listOf("ind", "pres", "1s", "2s")), formLabelTokens(redirect.labels.joinToString(";")))
        assertEquals("imperative 2nd singular; indicative present 1st singular 2nd singular", formLabelText(redirect.labels.joinToString(";")))
        val lemmaShard = decodeDictionaryShard(Json.parseToJsonElement("""{"entries":[[7,"prendre","verb",5,"","","",[],{},[],[]]],"form_labels":[],"redirects":{},"targets":{}}"""))
        assertEquals("prendre", resolveDictionaryRedirects(shard, lemmaShard).single().word)
    }

    @Test fun idiomsMatchOrderedWords() {
        assertTrue(dictionaryIdiomMatches("prendre soin de", "Il faut prendre grand soin de soi."))
        assertFalse(dictionaryIdiomMatches("prendre soin de", "de soin prendre"))
    }

    @Test fun dictionaryLookupFallsBackFromLeadingArticleToHeadword() {
        assertEquals(listOf("le monde", "monde"), dictionaryLookupCandidates("le monde", Languages.FRENCH))
        assertEquals(listOf("l'homme", "homme"), dictionaryLookupCandidates("l’homme", Languages.FRENCH))
        assertEquals(listOf("the world", "world"), dictionaryLookupCandidates("the world", Languages.ENGLISH))
    }

    @Test fun lookupWithLeadingArticleLoadsHeadwordShard() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-article-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val http = HttpClient(MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/index.json") -> respond("""{"lang":"fr","format":2,"version":1,"entries":1,"persian":1,"shards":["mo"],"split":{},"audio_prefixes":[]}""")
                request.url.encodedPath.endsWith("/mo.json") -> respond("""{"entries":[[1,"monde","noun",5,"/mɔ̃d/","","",[["world","جهان",[],[],[]]],{},[],[]]],"form_labels":[],"redirects":{},"targets":{}}""")
                else -> error("Unexpected dictionary request: ${request.url}")
            }
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            assertEquals("monde", dictionary.lookup("le monde", Languages.FRENCH).entries.single().word)
            assertEquals("monde", dictionary.search("le monde", Languages.FRENCH).single().word)
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun monolingualAdjectiveSurvivesBilingualVerbRedirect() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-grammar-${Random.nextLong()}"
        val lang = Languages.FRENCH.copy(learnerPackId = null)
        val http = HttpClient(MockEngine { request ->
            respond(when (request.url.encodedPath.substringAfter("/fr/")) {
                "v2/index.json" -> """{"lang":"fr","format":2,"version":1,"shards":["ap","de"]}"""
                "v2/ap.json" -> """{"entries":[[1,"approfondir","verb",3,"","","",[["to deepen"]]]],
                    "redirects":{"approfondi":[[1,0]],"approfondie":[[1,0]]},"targets":{"1":["approfondir","verb"]},"form_labels":["pp"]}"""
                "v2/de.json" -> """{"entries":[[2,"décider","verb",5,"","","",[["to decide"]]]],
                    "redirects":{"décidé":[[2,0]]},"targets":{"2":["décider","verb"]},"form_labels":["pp"]}"""
                "monolingual/v1/index.json" -> """{"lang":"fr","format":1,"version":1,"shards":["ap","de"]}"""
                "monolingual/v1/ap.json" -> """{"entries":[{"word":"approfondi","pos":"adjective","senses":[{"definition":"Examiné à fond.","example":"Une étude approfondie."}]}]}"""
                "monolingual/v1/de.json" -> """{"entries":[{"word":"décidé","pos":"adjective","senses":[{"definition":"Qui est résolu."}]}]}"""
                else -> error("Unexpected dictionary request: ${request.url}")
            })
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, loadLemmas = {
                loadLemmaLexicon("approfondie\tapprofondir,approfondi", "", it)
            })
            for (query in listOf("approfondi", "approfondie")) {
                val lookup = dictionary.lookup(query, lang)
                assertEquals(listOf("adjective", "verb"), lookup.entries.map { it.pos }, query)
                assertEquals("Examiné à fond.", lookup.entries.first().monolingualDefinitions.single().definition)
                assertEquals("approfondir", lookup.via.single().lemma)
                val adjective = DictionaryHeadword("approfondi", "adjective")
                val results = dictionary.search(query, lang)
                assertEquals(adjective, results.first().let { DictionaryHeadword(it.word, it.pos) })
                assertEquals("adjective", dictionary.lookup(adjective.word, lang, exactEntry = adjective).entries.single().pos)
            }
            assertEquals(listOf("adjective", "verb"), dictionary.lookup("décidé", lang).entries.map { it.pos })
        } finally {
            http.close()
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun cachedWordFamilyResolvesInflectionsAndHomographsWithMeaningsForEachTab() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-family-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        val directory = root / lang.code / "v2"
        fs.createDirectories(directory)
        fs.write(directory / "index.json") {
            writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":["ca","pa"]}""")
        }
        fs.write(directory / "ca.json") {
            writeUtf8("""{"entries":[[1,"calmer","verb",5,"","","",[["to calm","آرام کردن"]],{},[],[],["Rendre calme."],[["paisible","adjective"],["calmer","verb"]]]],"form_labels":["ind.impf.3s"],"redirects":{"calmait":[[1,0]]},"targets":{"1":["calmer","verb"]}}""")
        }
        fs.write(directory / "pa.json") {
            writeUtf8("""{"entries":[[2,"paisible","noun",3,"","m","",[["person"]]],
                [3,"paisible","adjective",4,"","","",[["peaceful","آرام"]],{},[],[],["Qui vit en paix."]]]}""")
        }
        var indexRequests = 0
        val http = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/index.json")) indexRequests++
            respond("offline", HttpStatusCode.ServiceUnavailable)
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            val base = dictionary.lookup("calmait", lang).entries.single()
            val family = dictionary.wordFamily(base, lang)
            assertEquals(listOf(3L), family.map { it.id })
            assertEquals(1, indexRequests, "Resolving a family reuses the index read by lookup")
            val relative = family.first()
            assertEquals("peaceful", relative.wordFamilyMeaning(Languages.ENGLISH.code, lang))
            assertEquals("آرام", relative.wordFamilyMeaning(Languages.PERSIAN.code, lang))
            assertEquals("Qui vit en paix.", relative.wordFamilyMeaning(lang.code, lang))
            assertEquals(relative.id, dictionary.lookup(relative.word, lang,
                exactEntry = DictionaryHeadword(relative.word, relative.pos)).entries.single().id)
            assertTrue(dictionary.wordFamily(relative, lang).isEmpty())
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun familyLookupDoesNotUseDefinitionsFromAnotherPartOfSpeech() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-family-pos-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH.copy(learnerPackId = null)
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            val body = when {
                path.endsWith("/v2/index.json") ->
                    """{"lang":"${lang.code}","format":2,"version":1,"shards":["pa"]}"""
                path.endsWith("/v2/pa.json") ->
                    """{"entries":[[1,"paisible","noun",5],[2,"paisible","adjective",4]]}"""
                path.endsWith("/v1/index.json") ->
                    """{"lang":"${lang.code}","format":1,"version":1,"shards":["pa"]}"""
                path.endsWith("/v1/pa.json") ->
                    """{"entries":[{"word":"paisible","pos":"noun","gender":"m","senses":[{"definition":"Une personne."}]}]}"""
                else -> error("Unexpected dictionary request: $path")
            }
            respond(body)
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            val exact = DictionaryHeadword("paisible", "adjective")
            val entry = dictionary.lookup(exact.word, lang, exactEntry = exact).entries.single()
            assertEquals(2L, entry.id)
            assertEquals("", entry.gender)
            assertTrue(entry.monolingualDefinitions.isEmpty())
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun familyNounArticleDoesNotGuessElisionForHOrY() {
        val noun = decodeDictionaryEntry(Json.parseToJsonElement("""[1,"haine","noun",4,"","f"]"""))
        val lang = Languages.FRENCH
        assertEquals(null, noun.wordFamilyArticle(lang))
        assertEquals(null, noun.copy(word = "yaourt", gender = "m").wordFamilyArticle(lang))
        assertEquals("les ", noun.copy(word = "heures", gender = "p").wordFamilyArticle(lang))
        assertEquals("l'", noun.copy(word = "écriture").wordFamilyArticle(lang))
        assertEquals("le ", noun.copy(word = "oui", gender = "m").wordFamilyArticle(lang))
        assertEquals("la ", noun.copy(word = "lecture").wordFamilyArticle(lang))
    }

    @Test fun germanLookupAndSearchPreferExactCaseAndKeepTheOtherHeadword() = runTest {
        withGermanDictionary(mapOf(
            "si" to """{"entries":[[1,"sie","pronoun",5],[2,"Sie","pronoun",4]]}""",
            "es" to """{"entries":[[3,"Essen","noun",5],[4,"essen","verb",4]]}""",
            "mo" to """{"entries":[[5,"Morgen","noun",5],[6,"morgen","adverb",4]]}""",
            "he" to """{"entries":[[7,"heute","adverb",5]]}""",
            "ih" to """{"form_labels":["dat"],"targets":{"1":["sie","pronoun"],"2":["Sie","pronoun"]},
                "redirects":{"ihnen":[[1,0]],"Ihnen":[[2,0]]}}""",
        )) { dictionary ->
            val lang = Languages.GERMAN
            for ((query, expected) in mapOf(
                "Sie" to listOf("Sie", "sie"), "sie" to listOf("sie", "Sie"),
                "Essen" to listOf("Essen", "essen"), "essen" to listOf("essen", "Essen"),
                "Morgen" to listOf("Morgen", "morgen"), "morgen" to listOf("morgen", "Morgen"),
                "Heute" to listOf("heute"),
                "Ihnen" to listOf("Sie", "sie"), "ihnen" to listOf("sie", "Sie"),
            )) {
                assertEquals(expected, dictionary.lookup(query, lang).entries.map { it.word }, query)
                assertEquals(expected, dictionary.search(query, lang).map { it.word }, query)
            }
        }
    }

    @Test fun germanTypedFormBeatsAHeadwordThatOnlyMatchesWithoutUmlaut() = runTest {
        withGermanDictionary(mapOf(
            "wa" to """{"entries":[[1,"Ware","noun",5]],"form_labels":["subjunctive_ii"],"targets":{"2":["sein","verb"]},
                "redirects":{"wäre":[[2,0]]}}""",
            "se" to """{"entries":[[2,"sein","verb",5]]}""",
        )) { dictionary ->
            for ((query, expected) in mapOf("wäre" to listOf("sein", "Ware"), "Ware" to listOf("Ware", "sein"))) {
                assertEquals(expected, dictionary.lookup(query, Languages.GERMAN).entries.map { it.word }, query)
                assertEquals(expected, dictionary.search(query, Languages.GERMAN).map { it.word }, query)
            }
        }
    }

    @Test fun germanLookupUsesPackKeysAndExplicitTypingRedirects() = runTest {
        withGermanDictionary(mapOf(
            "stra_e" to """{"entries":[[1,"Straße","noun",5]]}""",
            "strass" to """{"form_labels":["alt"],"targets":{"1":["Straße","noun"]},"redirects":{"Strasse":[[1,0]]}}""",
            "gro_" to """{"entries":[[2,"groß","adjective",5]]}""",
            "gros" to """{"form_labels":["alt"],"targets":{"2":["groß","adjective"]},"redirects":{"gross":[[2,0]]}}""",
            "ap" to """{"entries":[[3,"Apfel","noun",5]],"form_labels":["pl"],"targets":{"3":["Apfel","noun"]},"redirects":{"Äpfel":[[3,0]]}}""",
            "ae" to """{"form_labels":["pl"],"targets":{"3":["Apfel","noun"]},"redirects":{"Aepfel":[[3,0]]}}""",
            "ub" to """{"entries":[[4,"über","preposition",5]]}""",
            "ue" to """{"form_labels":["alt"],"targets":{"4":["über","preposition"]},"redirects":{"ueber":[[4,0]]}}""",
            "op" to """{"entries":[[5,"ÖPNV","noun",4]]}""",
            "oe" to """{"form_labels":["alt"],"targets":{"5":["ÖPNV","noun"]},"redirects":{"OePNV":[[5,0]]}}""",
        ), split = """{"st":2,"str":2,"stra":2,"stra_":1,"stras":1,"gr":2,"gro":2}""") { dictionary ->
            val lang = Languages.GERMAN
            assertEquals("straße groß apfel uber opnv", normalizeDictionaryQuery("Straße groß Äpfel über ÖPNV"))
            for ((query, headword) in mapOf(
                "Straße" to "Straße", "Strasse" to "Straße", "groß" to "groß", "gross" to "groß",
                "Äpfel" to "Apfel", "Äpfel" to "Apfel", "Aepfel" to "Apfel",
                "über" to "über", "ueber" to "über", "ÖPNV" to "ÖPNV", "OePNV" to "ÖPNV",
            )) {
                assertEquals(headword, dictionary.lookup(query, lang).entries.single().word, query)
                assertEquals(headword, dictionary.search(query, lang).first().word, query)
            }
        }
    }

    private suspend fun withGermanDictionary(
        shards: Map<String, String>,
        split: String = "{}",
        verify: suspend (OwnDictionary) -> Unit,
    ) {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-german-${Random.nextLong()}"
        val shardNames = shards.keys.joinToString(",") { "\"$it\"" }
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            assertTrue(path.contains("/de/v2/"), path)
            val key = path.substringAfterLast('/').removeSuffix(".json")
            respond(if (key == "index") {
                """{"lang":"de","format":2,"version":1,"shards":[$shardNames],"split":$split}"""
            } else shards.getValue(key))
        })
        try {
            verify(OwnDictionary(http, InMemoryKeyValueCache(), root))
        } finally {
            http.close()
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun spanishLookupUsesTheFoldedV2ShardKeys() = runTest {
        val lang = Languages.SPANISH
        val split = setOf("an", "pi")
        assertEquals("ano", dictionaryShardKey("año", split))
        assertEquals("ano", dictionaryShardKey("an\u0303o", split))
        assertEquals("nu", dictionaryShardKey("ñu", split))
        assertEquals("ar", dictionaryShardKey("árbol", split))
        assertEquals("pi", dictionaryShardKey("pingüino"))
        assertEquals("pin", dictionaryShardKey("pingüino", split))
        assertEquals("pin", dictionaryShardKey("pingu\u0308ino", split))
        assertEquals(listOf("el ano", "ano"), dictionaryLookupCandidates("¿«el año»?", lang))

        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-spanish-${Random.nextLong()}"
        val shards = mapOf(
            "ano" to """{"entries":[[1,"año","noun",4,"","m"],[2,"ano","noun",4,"","m"]]}""",
            "nu" to """{"entries":[[3,"ñu","noun",4,"","m"]]}""",
            "el" to """{"entries":[]}""",
            "ar" to """{"entries":[[4,"árbol","noun",4,"","m"]]}""",
            "pin" to """{"entries":[[5,"pingüino","noun",4,"","m"]]}""",
        )
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            assertTrue(path.contains("/es/v2/"), path)
            val key = path.substringAfterLast('/').removeSuffix(".json")
            respond(if (key == "index") {
                """{"lang":"es","format":2,"version":1,"shards":["ano","nu","el","ar","pin"],"split":{"an":3,"pi":3}}"""
            } else shards.getValue(key))
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root)
            assertEquals("año", dictionary.lookup("«el año»", lang).entries.single().word)
            assertEquals("ano", dictionary.lookup("ano", lang).entries.single().word)
            assertEquals(listOf("año"), dictionary.search("añ", lang).map { it.word })
            assertEquals(listOf("ano", "año"), dictionary.search("ano", lang).map { it.word })
            assertEquals(listOf("ñu"), dictionary.search("nu", lang).map { it.word })
            assertEquals("ñu", dictionary.lookup("ÑU", lang).entries.single().word)
            assertEquals("árbol", dictionary.search("arbol", lang).single().word)
            assertEquals("pingüino", dictionary.search("pingu\u0308ino", lang).single().word)
        } finally {
            http.close()
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun italianLookupAndSearchShareFoldedShardsButRankExactAccentsFirst() = runTest {
        val lang = Languages.ITALIAN
        assertEquals("per", dictionaryShardKey("perché", setOf("pe")))
        assertEquals(listOf("l'amico", "amico"), dictionaryLookupCandidates("«l’amico»", lang))
        assertEquals(listOf("un'amica", "amica"), dictionaryLookupCandidates("un'amica", lang))
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-italian-${Random.nextLong()}"
        val shards = mapOf(
            "am" to """{"entries":[[1,"amico","noun",4,"","m"]]}""",
            "e_" to """{"entries":[[2,"è","verb",9],[3,"e","conjunction",4]]}""",
            "te" to """{"entries":[[4,"tè","noun",9,"","m"],[5,"te","pronoun",4]]}""",
            "la" to """{"entries":[[6,"là","adverb",9],[7,"la","article",4]]}""",
            "per" to """{"entries":[[8,"perché","conjunction",4]]}""",
        )
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            assertTrue(path.contains("/it/v2/"), path)
            val key = path.substringAfterLast('/').removeSuffix(".json")
            respond(if (key == "index") {
                """{"lang":"it","format":2,"version":1,"shards":["am","e_","te","la","per"],"split":{"pe":3}}"""
            } else shards.getValue(key))
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root)
            assertEquals("amico", dictionary.lookup("l’amico", lang).entries.single().word)
            assertEquals("è", dictionary.lookup("e\u0300", lang).entries.single().word)
            for ((plain, accented) in listOf("e" to "è", "te" to "tè", "la" to "là")) {
                assertEquals(listOf(plain, accented), dictionary.search(plain, lang).map { it.word })
                assertEquals(listOf(accented, plain), dictionary.search(accented, lang).map { it.word })
            }
            for (query in listOf("perche", "perchè", "perché")) {
                assertEquals("perché", dictionary.search(query, lang).single().word)
            }
        } finally {
            http.close()
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun russianNormalizationAndShardKeysFollowTheContract() {
        assertEquals("все", normalizeDictionaryQuery("Всё"))
        assertEquals("мой", normalizeDictionaryQuery("мо\u0301и\u0306"))
        assertEquals("молоко", normalizeDictionaryQuery("молоко\u0301"))
        assertEquals(listOf("молоко"), dictionaryLookupCandidates("«молоко\u0301»", Languages.RUSSIAN))
        for ((word, key) in listOf("дом" to "do", "ёж" to "ej", "йод" to "yo", "щука" to "wu", "чай" to "qa",
                "юг" to "ug", "объём" to "ob", "подъезд" to "po", "э" to "e_", "мы" to "my", "ь" to "__")) {
            assertEquals(key, dictionaryShardKey(word), word)
        }
        assertEquals("ob_", dictionaryShardKey("объём", setOf("ob")))
    }

    @Test fun russianFormsFollowThePackContract() {
        val lang = Languages.RUSSIAN
        val noun = decodeDictionaryEntry(Json.parseToJsonElement(
            """[1,"вода","noun",4,"","f","",[],{"stressed":["вода\u0301"],"nominative":["вода\u0301","во\u0301ды"],"genitive":["воды\u0301",""]}]"""))
        assertEquals("вода\u0301", noun.displayDictionaryHeadword(lang))
        assertEquals("вода", noun.word)
        assertEquals(listOf("nominative" to listOf("вода\u0301", "во\u0301ды"), "genitive" to listOf("воды\u0301", "")), russianCaseRows(noun.forms))
        assertEquals(listOf("nominative" to listOf("я")), russianCaseRows(mapOf("nominative" to listOf("я"))))
        val verb = decodeDictionaryEntry(Json.parseToJsonElement(
            """[2,"читать","verb",4,"","","",[],{"aspect":["imperfective"],"present":["чита\u0301ю","","","","",""],"future":["бу\u0301ду чита\u0301ть"],"past":["чита\u0301л","чита\u0301ла","чита\u0301ло","чита\u0301ли"],"imperative":["чита\u0301й","чита\u0301йте"]}]"""))
        assertEquals(listOf("pres", "fut", "past", "imperative"), dictionaryConjugationTenses(verb.forms, lang))
        assertEquals(listOf("я", "ты", "он/она/оно", "мы", "вы", "они"), dictionaryTensePronouns("pres", lang))
        assertEquals(listOf("он", "она", "оно", "они"), dictionaryTensePronouns("past", lang))
        assertEquals(listOf("ты", "вы"), dictionaryTensePronouns("imperative", lang))
    }

    @Test fun italianNounArticlesAndVerbFormsFollowThePackContract() {
        val lang = Languages.ITALIAN
        val noun = decodeDictionaryEntry(Json.parseToJsonElement(
            """[1,"acqua","noun",4,"","f","",[],{"plural":["acque"]}]"""))
        assertEquals("l'acqua", noun.displayDictionaryHeadword(lang))
        assertEquals("il cane", noun.copy(word = "cane", gender = "m").displayDictionaryHeadword(lang))
        assertEquals("lo zaino", noun.copy(word = "zaino", gender = "m").displayDictionaryHeadword(lang))
        assertEquals("l'amico", noun.copy(word = "amico", gender = "m").displayDictionaryHeadword(lang))
        assertEquals("l'artista", noun.copy(word = "artista", gender = "mf").displayDictionaryHeadword(lang))
        assertEquals("i", dictionaryPluralArticle("cani", "m", lang))
        assertEquals("gli", dictionaryPluralArticle("zaini", "m", lang))
        assertEquals("gli", dictionaryPluralArticle("amici", "m", lang))
        assertEquals("le", dictionaryPluralArticle("acque", "f", lang))
        val verb = decodeDictionaryEntry(Json.parseToJsonElement(
            """[2,"parlare","verb",4,"","","",[],{"present":["parlo","parli","parla","parliamo","parlate","parlano"],"imperfect":["parlavo"],"past_historic":["parlai"],"future":["parlerò"],"conditional":["parlerei"],"present_perfect":["ho parlato"],"subjunctive_present":["parli"],"subjunctive_imperfect":["parlassi"],"imperative":["","parla","parli","parliamo","parlate","parlino"],"gerund":["parlando"],"past_participle":["parlato"],"auxiliary":["avere"]}]"""))
        assertEquals(listOf("io", "tu", "lui/lei", "noi", "voi", "loro"), lang.dictionaryPronouns)
        assertEquals(listOf("pres", "impf", "past_historic", "fut", "cond", "present_perfect", "subjunctive_present", "subjunctive_imperfect", "imperative"),
            dictionaryConjugationTenses(verb.forms, lang))
        assertEquals(listOf("parlo", "parli", "parla", "parliamo", "parlate", "parlano"), verb.forms["pres"])
        assertEquals(listOf("", "parla", "parli", "parliamo", "parlate", "parlino"), verb.forms["imperative"])
        assertEquals(listOf("parlando"), verb.forms["gerund"])
        assertEquals(listOf("parlato"), verb.forms["pp"])
        assertEquals(listOf("avere"), verb.forms["aux"])
    }

    @Test fun spanishNounArticlesAndVerbFormsFollowThePackContract() {
        val lang = Languages.SPANISH
        val noun = decodeDictionaryEntry(Json.parseToJsonElement(
            """[1,"agua","noun",4,"","f","",[],{"plural":["aguas"],"feminine":["agua"]}]"""))
        assertEquals("el agua", noun.displayDictionaryHeadword(lang))
        assertEquals("f", noun.gender)
        assertEquals("el águila", noun.copy(word = "águila").displayDictionaryHeadword(lang))
        assertEquals("la casa", noun.copy(word = "casa").displayDictionaryHeadword(lang))
        assertEquals("el/la artista", noun.copy(word = "artista", gender = "mf").displayDictionaryHeadword(lang))
        assertEquals("las", lang.dictionaryPluralArticles[noun.gender])
        assertEquals(listOf("aguas"), noun.forms["plural"])
        assertEquals(listOf("agua"), noun.forms["feminine"])
        val verb = decodeDictionaryEntry(Json.parseToJsonElement(
            """[2,"hablar","verb",4,"","","",[],{"imperative":["","habla","hable","hablemos","hablad","hablen"],"present":["hablo"],"gerund":["hablando"],"past_participle":["hablado"]}]"""))
        assertEquals(listOf("", "habla", "hable", "hablemos", "hablad", "hablen"), verb.forms["imperative"])
        assertEquals(listOf("hablo"), verb.forms["pres"])
        assertEquals(listOf("hablando"), verb.forms["gerund"])
        assertEquals(listOf("hablado"), verb.forms["pp"])
    }

    @Test fun germanFamilyNounArticlesIncludeNeuterAndNeverElide() {
        val noun = decodeDictionaryEntry(Json.parseToJsonElement("""[1,"Haus","noun",4,"","n"]"""))
        val lang = Languages.GERMAN
        assertEquals("der ", noun.copy(word = "Mann", gender = "m").wordFamilyArticle(lang))
        assertEquals("die ", noun.copy(word = "Frau", gender = "f").wordFamilyArticle(lang))
        assertEquals("das ", noun.wordFamilyArticle(lang))
        assertEquals("die ", noun.copy(word = "Äpfel", gender = "p").wordFamilyArticle(lang))
        assertEquals("der/die ", noun.copy(word = "Bekannte", gender = "m/f").wordFamilyArticle(lang))
    }

    @Test fun shardsComeFromSiblingAppOnlyWhenItsIndexVersionMatches() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-peer-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        fs.createDirectories(root / lang.code / "v2")
        fs.write(root / lang.code / "v2" / "index.json") {
            writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":["ra"]}""")
        }
        val shard = """{"entries":[[1,"rapide","adjective",5]]}"""
        var peerVersion = 2
        val http = HttpClient(MockEngine { respond("offline", HttpStatusCode.ServiceUnavailable) })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs, readPeer = { path ->
                when (path) {
                    "fr/v2/index.json" -> """{"lang":"fr","format":2,"version":$peerVersion,"shards":["ra"]}"""
                    "fr/v2/ra.json" -> shard
                    else -> null
                }
            })
            assertFails { dictionary.lookup("rapide", lang) } // version mismatch: falls through to the offline network
            peerVersion = 1
            assertEquals(listOf("rapide"), dictionary.lookup("rapide", lang).entries.map { it.word })
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun bundledAdverbLinksEnrichCachedHeadwordsInBothDirections() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-adverbs-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        val directory = root / lang.code / "v2"
        fs.createDirectories(directory)
        fs.write(directory / "index.json") {
            writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":["ra","de"]}""")
        }
        fs.write(directory / "ra.json") {
            writeUtf8("""{"entries":[[1,"rapide","adjective",5,"","","",[],{},[],[],[],[["décélérer","verb"],["rapidité","noun"]]],[2,"rapide","noun",4],[3,"rapidement","adverb",4],[4,"rapidité","noun",4]]}""")
        }
        fs.write(directory / "de.json") {
            writeUtf8("""{"entries":[[5,"décélérer","verb",4,"","","",[],{},[],[],[],[["rapide","adjective"]]]]}""")
        }
        val http = HttpClient(MockEngine { respond("offline", HttpStatusCode.ServiceUnavailable) })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs,
                readFamilyExclusions = { "rapide\tadjective\tdécélérer\tverb" }) { "rapide\tadjective\trapidement" }
            val entries = dictionary.lookup("rapide", lang).entries
            val adjective = entries.single { it.pos == "adjective" }
            val noun = entries.single { it.pos == "noun" }
            val adverb = dictionary.lookup("rapidement", lang).entries.single()
            assertEquals(listOf("rapidité", "rapidement"), dictionary.wordFamily(adjective, lang).map { it.word })
            val unrelated = dictionary.lookup("décélérer", lang).entries.single()
            assertTrue(dictionary.wordFamily(unrelated, lang).isEmpty())
            assertEquals(listOf("rapide"), dictionary.wordFamily(adverb, lang).map { it.word })
            assertTrue(noun.wordFamily.isEmpty())
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun moreFrequentPartOfSpeechLeadsEvenWithFewerSenses() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-pos-order-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        val directory = root / lang.code / "v2"
        fs.createDirectories(directory)
        fs.write(directory / "index.json") { writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":["pe"]}""") }
        fs.write(directory / "pe.json") {
            writeUtf8("""{"entries":[[1,"pendant","noun",2,"","m","",[["pendant"],["counterpart"]]],[2,"pendant","preposition",5,"","","",[["during"]]]]}""")
        }
        val http = HttpClient(MockEngine { respond("offline", HttpStatusCode.ServiceUnavailable) })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs, readNegationLinks = { "" }) { "" }
            assertEquals(listOf("preposition", "noun"), dictionary.lookup("pendant", lang).entries.map { it.pos })
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun negationLinksPairOppositesInsideTheWordFamily() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-negations-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        val directory = root / lang.code / "v2"
        fs.createDirectories(directory)
        fs.write(directory / "index.json") {
            writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":["co","in"]}""")
        }
        fs.write(directory / "co.json") {
            writeUtf8("""{"entries":[[1,"comprendre","verb",5,"","","",[],{},[],[],[],[["compréhensible","adjective"]]],[2,"compréhensible","adjective",4]]}""")
        }
        fs.write(directory / "in.json") {
            writeUtf8("""{"entries":[[3,"incompréhensible","adjective",3]]}""")
        }
        val http = HttpClient(MockEngine { respond("offline", HttpStatusCode.ServiceUnavailable) })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs,
                readNegationLinks = { "# header\ncompréhensible\tadjective\tincompréhensible" }) { "" }
            val verb = dictionary.lookup("comprendre", lang).entries.single()
            val family = dictionary.wordFamily(verb, lang)
            assertEquals(listOf("compréhensible", "incompréhensible"), family.map { it.word })
            assertEquals("incompréhensible", family[0].opposite?.word)
            assertTrue(family[1].negative)

            val negative = dictionary.lookup("incompréhensible", lang).entries.single()
            assertEquals(DictionaryHeadword("compréhensible", "adjective"), negative.opposite)
            assertTrue(negative.negative)
            assertEquals(listOf("compréhensible"), dictionary.wordFamily(negative, lang).map { it.word })
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun dictionaryAutocompleteFindsHeadwordsUnderSplitPrefix() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-autocomplete-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH
        val directory = root / lang.code / "v2"
        fs.createDirectories(directory)
        fs.write(directory / "index.json") {
            writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":["cal","cas"],"split":{"ca":["cal","cas"]}}""")
        }
        fs.write(directory / "cal.json") {
            writeUtf8("""{"entries":[[1,"calme","noun",5],[2,"calme","adjective",5],[3,"calmement","adverb",4]]}""")
        }
        fs.write(directory / "cas.json") {
            writeUtf8("""{"entries":[[4,"cas","noun",5]]}""")
        }
        val http = HttpClient(MockEngine { respond("offline", HttpStatusCode.ServiceUnavailable) })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            assertEquals(listOf("calme", "calmement", "cas"), dictionary.completeHeadwords("CA", lang))
            assertEquals(listOf("calmement"), dictionary.completeHeadwords("calme", lang))
            assertEquals(setOf("calme", "calmement", "cas"), dictionary.search("ca", lang).map { it.word }.toSet())
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun lookupPrefersTheSpellingOfAnAccentedInflection() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-accents-${Random.nextLong()}"
        val lang = Languages.FRENCH.copy(learnerPackId = null)
        val http = HttpClient(MockEngine { request ->
            respond(when (request.url.encodedPath.substringAfter("/fr/")) {
                "v2/index.json" -> """{"lang":"fr","format":2,"version":1,"shards":["pe"]}"""
                "v2/pe.json" -> """{"entries":[[1,"pécher","verb",5],[2,"pêcher","verb",4],[3,"pêche","noun",4]],
                    "redirects":{"pèches":[[1,0]],"pêches":[[2,0],[3,1]]},
                    "targets":{"1":["pécher","verb"],"2":["pêcher","verb"],"3":["pêche","noun"]},"form_labels":["ind.pres.2s","pl"]}"""
                "monolingual/v1/index.json" -> """{"lang":"fr","format":1,"version":1,"shards":["pe"]}"""
                "monolingual/v1/pe.json" -> """{"entries":[{"word":"pécher","pos":"verb","senses":[{"definition":"Commettre un péché."}]}]}"""
                else -> error("Unexpected dictionary request: ${request.url}")
            })
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, loadLemmas = {
                loadLemmaLexicon("pêches\tpêche,pêcher", "", it)
            })
            assertEquals(listOf("pêcher", "pêche"), dictionary.lookup(" PÊCHES ", lang).entries.map { it.word })
            assertEquals(listOf("pécher"), dictionary.lookup("pèches", lang).entries.map { it.word })
            assertEquals(setOf("pécher", "pêcher", "pêche"), dictionary.lookup("peches", lang).entries.map { it.word }.toSet())
            assertEquals(setOf("pêcher", "pêche"), dictionary.search("pêches", lang).map { it.word }.toSet())
        } finally {
            http.close()
            FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun invalidIndexRefreshLeavesCachedDictionaryUsable() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-index-${Random.nextLong()}"
        val lang = Languages.FRENCH.copy(monolingualPackId = null, learnerPackId = null)
        val index = root / lang.code / "v2" / "index.json"
        val http = HttpClient(MockEngine { respond("<html>Maintenance</html>") })
        val fs = FileSystem.SYSTEM
        try {
            fs.createDirectories(index.parent!!)
            fs.write(index) { writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":["pa"]}""") }
            fs.write(index.parent!! / "pa.json") { writeUtf8("""{"entries":[[1,"page","noun",5]]}""") }
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            assertEquals("page", dictionary.lookup("page", lang).entries.single().word)
            assertTrue(fs.read(index) { readUtf8() }.startsWith("{"))
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun invalidDefinitionsIndexPreservesDownloadedDefinitions() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-definitions-index-${Random.nextLong()}"
        val lang = Languages.FRENCH.copy(learnerPackId = null)
        val fs = FileSystem.SYSTEM
        val bilingual = root / lang.code / "v2"
        val definitions = root / lang.code / "monolingual" / "v1"
        val http = HttpClient(MockEngine { respond("<html>Maintenance</html>") })
        try {
            fs.createDirectories(bilingual)
            fs.createDirectories(definitions)
            fs.write(bilingual / "index.json") { writeUtf8("""{"lang":"fr","format":2,"version":1,"shards":[]}""") }
            fs.write(definitions / "index.json") { writeUtf8("""{"lang":"fr","format":1,"version":1,"shards":["ap"]}""") }
            fs.write(definitions / "ap.json") {
                writeUtf8("""{"entries":[{"word":"approfondi","pos":"adjective","senses":[{"definition":"Examiné à fond."}]}]}""")
            }
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs, loadLemmas = { null })
            val entry = dictionary.lookup("approfondi", lang).entries.single()
            assertEquals("Examiné à fond.", entry.monolingualDefinitions.single().definition)
            assertTrue(fs.exists(definitions / "ap.json"))
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun downloadReusesCachedShardsWithoutCreatingCopies() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-download-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH
        var shardRequests = 0
        val http = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/index.json")) {
                respond("""{"lang":"fr","format":2,"version":1,"shards":["ca"]}""")
            } else {
                shardRequests++
                respond("""{"entries":[]}""")
            }
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            dictionary.downloadAll(lang) { _, _ -> }
            val downloaded = dictionary.status(lang)
            dictionary.downloadAll(lang) { _, _ -> }
            assertTrue(downloaded.complete)
            assertEquals(downloaded, dictionary.status(lang))
            assertEquals(1, shardRequests)
            assertEquals(setOf("ca.json", "index.json"), fs.list(root / lang.code / "v2").map { it.name }.toSet())
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun frenchDefinitionsAreIncompleteUntilBothPackIndexesAreCached() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-partial-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val lang = Languages.FRENCH
        val directory = root / lang.code / "monolingual" / "v1"
        fs.createDirectories(directory)
        fs.write(directory / "index.json") {
            writeUtf8("""{"lang":"fr","format":1,"shards":["ca"]}""")
        }
        fs.write(directory / "ca.json") { writeUtf8("""{"entries":[]}""") }
        val http = HttpClient(MockEngine { error("Reading cached status must stay offline") })
        try {
            val status = OwnDictionary(http, InMemoryKeyValueCache(), root, fs).monolingualStatus(lang)
            assertEquals(1, status.completed)
            assertFalse(status.complete)
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }

    @Test fun lookupReportsShardDownloadFailureInsteadOfEmptyResult() = runTest {
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictionary-offline-${Random.nextLong()}"
        val fs = FileSystem.SYSTEM
        val http = HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/index.json")) {
                respond("""{"lang":"fr","format":2,"version":1,"entries":1,"persian":1,"shards":["mo"],"split":{},"audio_prefixes":[]}""")
            } else respond("offline", HttpStatusCode.ServiceUnavailable)
        })
        try {
            val dictionary = OwnDictionary(http, InMemoryKeyValueCache(), root, fs)
            assertFails { dictionary.lookup("monde", Languages.FRENCH) }
        } finally {
            http.close()
            fs.deleteRecursively(root, mustExist = false)
        }
    }
}
