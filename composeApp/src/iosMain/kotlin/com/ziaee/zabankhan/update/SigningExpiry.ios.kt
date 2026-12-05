package com.ziaee.zabankhan.update

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSISOLatin1StringEncoding
import platform.Foundation.NSString
import platform.Foundation.stringWithContentsOfFile
import kotlin.time.Instant

// The profile is a signed CMS blob; Latin-1 decodes any bytes, and the plist inside is plain ASCII.
@OptIn(ExperimentalForeignApi::class)
actual fun signingExpiry(): Instant? {
    val path = NSBundle.mainBundle.pathForResource("embedded", "mobileprovision") ?: return null
    val text = NSString.stringWithContentsOfFile(path, NSISOLatin1StringEncoding, null) ?: return null
    return parseProvisionExpiry(text)
}
