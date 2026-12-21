package com.ziaee.zabankhan.assistant

import kotlin.test.Test
import kotlin.test.assertEquals

class AssistantChatStoreTest {
    private fun msgs(n: Int) = List(n) { StoredChatMessage(it % 2 == 0, "m$it") }

    @Test fun keepsLast40Messages() {
        val out = upsertChatThread(emptyList(), "a", msgs(50), 1)
        assertEquals(40, out.single().messages.size)
        assertEquals("m10", out.single().messages.first().text)
    }

    @Test fun evictsOldestBeyond30Threads() {
        var t = emptyList<StoredChatThread>()
        repeat(31) { t = upsertChatThread(t, "k$it", msgs(1), it.toLong()) }
        assertEquals(30, t.size)
        assertEquals(false, t.any { it.key == "k0" })
        t = upsertChatThread(t, "k1", msgs(2), 100)
        assertEquals("k1", t.first().key)
    }

    @Test fun emptyMessagesRemoveThread() {
        val t = upsertChatThread(upsertChatThread(emptyList(), "a", msgs(2), 1), "a", emptyList(), 2)
        assertEquals(0, t.size)
    }
}
