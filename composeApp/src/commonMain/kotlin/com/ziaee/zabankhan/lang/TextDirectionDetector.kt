package com.ziaee.zabankhan.lang

/** The first letter or direction mark determines direction. */
fun isRtlText(text: String): Boolean {
    for (char in text) {
        if (char == '\u200F' || char == '\u061C') return true
        if (char == '\u200E') return false
        if (!char.isLetter()) continue
        return char.code in 0x0590..0x08FF || char.code in 0xFB1D..0xFDFF ||
            char.code in 0xFE70..0xFEFF
    }
    return false
}
