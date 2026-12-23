package com.ziaee.zabankhan.lang

/** Android pilot content and the independent debug-only German rollout. */
object DebugPilot {
    var assets: ((String) -> ByteArray?)? = null
    var germanEnabled: Boolean = false
    fun read(path: String): ByteArray? = assets?.invoke(path)
}
