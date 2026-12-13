package com.ziaee.zabankhan.watch

import kotlin.test.*
import com.ziaee.zabankhan.lang.Languages


class CaptionCachePolicyTest {
    private val old = VideoCaptions("Imported", listOf(SubtitleCue(0, 1000, "Original.")), "Channel")
    private val fresh = VideoCaptions("YouTube", listOf(SubtitleCue(0, 500, "Fresh.")))

    @Test fun currentEntriesAreUsedAsIsRegardlessOfSource() {
        for (source in listOf("youtube", "file")) {
            val cached = CachedCaptions(old, CAPTION_CACHE_VERSION, source)
            assertFalse(shouldFetchCaptions(cached))
            assertEquals(CaptionCacheDecision(old, source, false), chooseCaptions(cached, fresh))
        }
    }

    @Test fun onlyOlderYoutubeEntriesAreEligibleForTimingRefresh() {
        val youtube = CachedCaptions(old, 2, "youtube")
        val imported = CachedCaptions(old, 2, "file")
        val timed = fresh.copy(cues = listOf(SubtitleCue(0, 500, "Fresh.", listOf(TimedSubtitleWord(0, 500, 0, 5)))))
        assertTrue(shouldFetchCaptions(youtube))
        assertEquals(CaptionCacheDecision(timed, "youtube", true), chooseCaptions(youtube, timed))
        assertEquals(CaptionCacheDecision(old, "youtube", false), chooseCaptions(youtube, null))
        assertEquals(CaptionCacheDecision(old, "youtube", true), chooseCaptions(youtube, fresh))
        assertFalse(shouldFetchCaptions(imported))
        assertEquals(CaptionCacheDecision(old, "file", false), chooseCaptions(imported, timed))
    }

    @Test fun legacyEntriesAreNeverReplacedByYoutubeCaptions() {
        val cached = CachedCaptions(old, null, null)
        assertFalse(shouldFetchCaptions(cached))
        assertEquals(CaptionCacheDecision(old, "file", true), chooseCaptions(cached, fresh))
    }

    @Test fun legacyEntriesPreserveImportedCuesOnEmptyOrFailedFetch() {
        val cached = CachedCaptions(old, null, null)
        for (fetched in listOf(null, fresh.copy(cues = emptyList()))) {
            assertEquals(CaptionCacheDecision(old, "file", true), chooseCaptions(cached, fetched))
        }
    }

    @Test fun uncachedFetchOnlyWritesNonemptyCaptions() {
        assertTrue(shouldFetchCaptions(null))
        assertEquals(CaptionCacheDecision(fresh, "youtube", true), chooseCaptions(null, fresh))
        assertEquals(null, chooseCaptions(null, null))
        val empty = fresh.copy(cues = emptyList())
        assertEquals(CaptionCacheDecision(empty, "youtube", false), chooseCaptions(null, empty))
    }
}

class CaptionCacheStorageTest {
    @kotlin.test.Test fun importedCaptionsAreNeverRefetchedAndLegacyIsUpgraded() = kotlinx.coroutines.test.runTest {
        val store = com.ziaee.zabankhan.translate.InMemoryKeyValueCache()
        store.put("watch:captions:en:dQw4w9WgXcQ", """{"title":"Imported","cues":[{"startMs":0,"endMs":1000,"text":"Original."}]}""")
        val http = io.ktor.client.HttpClient(io.ktor.client.engine.mock.MockEngine { error("Should not fetch imported captions") })
        try {
            val cache = CaptionCache(store)
            val loaded = cache.load("dQw4w9WgXcQ", com.ziaee.zabankhan.lang.Languages.ENGLISH, YoutubeCaptionFetcher(http))
            assertEquals("Original.", loaded.cues.single().text)
            val saved = cache.read("dQw4w9WgXcQ", com.ziaee.zabankhan.lang.Languages.ENGLISH)!!
            assertEquals(CAPTION_CACHE_VERSION, saved.version); assertEquals("file", saved.source)
        } finally { http.close() }
    }
    @Test fun failedTimingRefreshKeepsCachedYoutubeCaptions() = kotlinx.coroutines.test.runTest {
        val store = com.ziaee.zabankhan.translate.InMemoryKeyValueCache()
        val key = "watch:captions:en:dQw4w9WgXcQ"
        store.put(key, """{"title":"Cached","cues":[{"startMs":0,"endMs":1000,"text":"Original."}],"version":2,"source":"youtube"}""")
        val http = io.ktor.client.HttpClient(io.ktor.client.engine.mock.MockEngine { error("Offline") })
        try {
            val loaded = CaptionCache(store).load("dQw4w9WgXcQ", Languages.ENGLISH, YoutubeCaptionFetcher(http))
            assertEquals("Original.", loaded.cues.single().text)
        } finally { http.close() }
    }

    @kotlin.test.Test fun invalidCacheIsIgnoredAndLanguagesDoNotAlias() = kotlinx.coroutines.test.runTest {
        val store = com.ziaee.zabankhan.translate.InMemoryKeyValueCache()
        store.put("watch:captions:en:id", "invalid")
        val cache = CaptionCache(store)
        assertNull(cache.read("id", com.ziaee.zabankhan.lang.Languages.ENGLISH))
        cache.write("id", com.ziaee.zabankhan.lang.Languages.ENGLISH, VideoCaptions("title", listOf(SubtitleCue(0,1000,"Hello"))), "file")
        assertNull(cache.read("id", com.ziaee.zabankhan.lang.Languages.FRENCH))
    }
}
