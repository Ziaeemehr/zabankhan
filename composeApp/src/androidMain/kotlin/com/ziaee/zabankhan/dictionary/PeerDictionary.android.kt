package com.ziaee.zabankhan.dictionary

internal actual suspend fun readPeerDictionaryFile(path: String): String? = DictionaryShareProvider.readPeer(path)
