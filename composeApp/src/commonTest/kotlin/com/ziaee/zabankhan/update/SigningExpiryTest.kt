package com.ziaee.zabankhan.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class SigningExpiryTest {
    @Test fun readsExpirationDateFromProfilePlist() {
        val profile = "0\u0082junk<plist><dict><key>CreationDate</key><date>2026-12-05T10:00:00Z</date>" +
            "<key>ExpirationDate</key>\n\t<date>2026-12-12T10:00:00Z</date></dict></plist>junk"
        assertEquals(Instant.parse("2026-12-12T10:00:00Z"), parseProvisionExpiry(profile))
    }
    @Test fun missingDateIsNull() = assertNull(parseProvisionExpiry("<plist></plist>"))
}
