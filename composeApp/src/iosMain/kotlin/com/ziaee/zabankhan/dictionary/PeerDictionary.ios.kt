package com.ziaee.zabankhan.dictionary

// shortcut: no sibling-app sharing on iOS yet; would need an App Group container shared with the dictionary app.
internal actual suspend fun readPeerDictionaryFile(path: String): String? = null

internal actual suspend fun readDictionaryPreviewFile(path: String): String? = null
