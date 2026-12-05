package com.ziaee.zabankhan.update

import kotlin.time.Instant

/** When the installed build's signing profile expires (free iOS provisioning lasts 7 days); null when not applicable. */
expect fun signingExpiry(): Instant?

private val expirationDate = Regex("<key>ExpirationDate</key>\\s*<date>([^<]+)</date>")

/** Reads ExpirationDate from the plist embedded in a .mobileprovision file. */
internal fun parseProvisionExpiry(profile: String): Instant? =
    expirationDate.find(profile)?.groupValues?.get(1)?.let { runCatching { Instant.parse(it.trim()) }.getOrNull() }
