package com.ziaee.zabankhan.lang

/** English pilot content bundled in Android assets; null on iOS keeps it French-only. */
object DebugPilot {
    var assets: ((String) -> ByteArray?)? = null
    fun read(path: String): ByteArray? = assets?.invoke(path)
}
