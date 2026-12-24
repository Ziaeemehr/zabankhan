package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.translate.llm.TranslationEngine.*
import kotlin.test.*

class WatchEngineMenuTest {
    @Test fun namesTheEngineThatReallyRuns() {
        assertEquals(COMPUTER, effectiveEngine(COMPUTER, modelsOn = true, localReady = true, onlineReady = false))
        assertEquals(GOOGLE, effectiveEngine(COMPUTER, modelsOn = true, localReady = false, onlineReady = true))
        assertEquals(ONLINE, effectiveEngine(ONLINE, modelsOn = true, localReady = false, onlineReady = true))
        assertEquals(GOOGLE, effectiveEngine(ONLINE, modelsOn = true, localReady = true, onlineReady = false))
        assertEquals(GOOGLE, effectiveEngine(ONLINE, modelsOn = false, localReady = true, onlineReady = true))
    }

    @Test fun modelNameDropsTheVendor() {
        assertEquals("deepseek-chat-v3-0324", shortModelName("deepseek/deepseek-chat-v3-0324"))
        assertEquals("deepseek-chat", shortModelName("deepseek-chat"))
    }
}
