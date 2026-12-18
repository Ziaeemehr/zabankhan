package com.ziaee.zabankhan.dictionary

internal actual suspend fun readPeerDictionaryFile(path: String): String? = DictionaryShareProvider.readPeer(path)

internal actual suspend fun readDictionaryPreviewFile(path: String): String? = DictionaryShareProvider.readPreview(path)
