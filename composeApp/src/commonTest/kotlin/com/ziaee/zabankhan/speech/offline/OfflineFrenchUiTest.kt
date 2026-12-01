package com.ziaee.zabankhan.speech.offline

import kotlin.test.Test
import kotlin.test.assertEquals

class OfflineFrenchUiTest {
    @Test fun shouldOfferDownloadMatrix() {
        assertEquals(true, shouldOfferOfflineDownload(true, true, false, 0, true))
        assertEquals(true, shouldOfferOfflineDownload(true, true, false, 1, true))
        assertEquals(false, shouldOfferOfflineDownload(false, true, false, 0, true))
        assertEquals(false, shouldOfferOfflineDownload(true, false, false, 0, true))
        assertEquals(false, shouldOfferOfflineDownload(true, true, true, 0, true))
        assertEquals(false, shouldOfferOfflineDownload(true, true, false, 2, true))
        assertEquals(false, shouldOfferOfflineDownload(true, true, false, 0, false))
    }
}
