package com.ziaee.zabankhan.dictionary

/** Reads a dictionary file (path relative to the dictionary root) from the sibling dictionary app, or null. */
internal expect suspend fun readPeerDictionaryFile(path: String): String?
