package com.ziaee.zabankhan.content.zstd

import kotlin.test.Test
import kotlin.test.assertContentEquals

class ZstdFrameTest {
    @Test
    fun decodesKnownRawBlockFrame() {
        val frame = byteArrayOf(
            0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte(), // magic
            0x20, 0x03, // single-segment header, content size 3
            0x19, 0x00, 0x00, // last raw block, 3 bytes
            0x48, 0x69, 0x21, // Hi!
        )

        assertContentEquals("Hi!".encodeToByteArray(), decompressZstd(frame))
    }

    @Test
    fun decodesKnownHuffmanAndSequenceFrame() {
        val hex = "28b52ffd648600ed010062830b10b0eb3c21ded324f5b826d081b1cc5bc5005bbe5c9f158cec77eb4dd682da30be29c3ae3211e3b9fa5abcdf140103004244501aa2844bc364022d7fedd4"
        val frame = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val expected = "Roses are red. Violets are blue. Sugar is sweet. And so are you.\n".repeat(6)

        assertContentEquals(expected.encodeToByteArray(), decompressZstd(frame))
    }
}
