package com.ziaee.zabankhan

import com.ziaee.zabankhan.content.parseDeckImageIndex
import kotlin.test.Test
import kotlin.test.assertEquals

class DeckImagesTest {
    @Test fun indexKeepsOnlySafeNames() {
        val ok = "0123456789abcdef0123.webp"
        val parsed = parseDeckImageIndex("""{"chat":"$ok","bad":"../x.webp","up":"0123456789ABCDEF0123.webp"}""")
        assertEquals(mapOf("chat" to ok), parsed)
    }
}
