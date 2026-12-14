package com.ziaee.zabankhan.lang

/** Debug-only English pilot: set by the Android debug build; null (release, iOS) keeps everything French-only. */
object DebugPilot {
    var assets: ((String) -> ByteArray?)? = null
    fun read(path: String): ByteArray? = assets?.invoke(path)
}
