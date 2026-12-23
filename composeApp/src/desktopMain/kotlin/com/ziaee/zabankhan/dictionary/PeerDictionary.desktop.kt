package com.ziaee.zabankhan.dictionary

// There is no desktop sibling dictionary or Android preview content provider.
internal actual suspend fun readPeerDictionaryFile(path: String): String? = null
internal actual suspend fun readDictionaryPreviewFile(path: String): String? = null
