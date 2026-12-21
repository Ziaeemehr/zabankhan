package com.ziaee.zabankhan.assistant

import kotlin.test.Test
import kotlin.test.assertEquals

class AssistantProviderTest {
    @Test fun choosesSavedAvailableProviderThenOfflineThenCloud() {
        assertEquals(AssistantProvider.CLOUD, chooseAssistantProvider("CLOUD", true, true))
        assertEquals(AssistantProvider.OFFLINE, chooseAssistantProvider("CLOUD", true, false))
        assertEquals(AssistantProvider.CLOUD, chooseAssistantProvider("", false, true))
        assertEquals(null, chooseAssistantProvider("", false, false))
    }
}
