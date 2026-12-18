package com.ziaee.zabankhan.dictionary

/** Reads a dictionary file (path relative to the dictionary root) from the sibling dictionary app, or null. */
internal expect suspend fun readPeerDictionaryFile(path: String): String?

/** Optional packaged bilingual preview. Regular and release builds use the remote dictionary. */
internal expect suspend fun readDictionaryPreviewFile(path: String): String?
