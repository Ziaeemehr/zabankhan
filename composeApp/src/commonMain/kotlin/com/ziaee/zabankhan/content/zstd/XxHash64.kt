/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.ziaee.zabankhan.content.zstd

// Adapted from io.airlift.compress.v3.zstd.XxHash64 (Airlift Aircompressor).
private const val PRIME1 = 0x9E3779B185EBCA87uL
private const val PRIME2 = 0xC2B2AE3D27D4EB4FuL
private const val PRIME3 = 0x165667B19E3779F9uL
private const val PRIME4 = 0x85EBCA77C2B2AE63uL
private const val PRIME5 = 0x27D4EB2F165667C5uL

private fun ByteArray.readUnsignedLE(offset: Int, count: Int): ULong {
    var value = 0uL
    repeat(count) { index -> value = value or (this[offset + index].toUByte().toULong() shl (8 * index)) }
    return value
}

private fun ULong.rotateLeftBy(bits: Int): ULong = (this shl bits) or (this shr (64 - bits))

private fun round(accumulator: ULong, lane: ULong): ULong =
    (accumulator + lane * PRIME2).rotateLeftBy(31) * PRIME1

internal fun xxHash64(input: ByteArray, start: Int, end: Int): ULong {
    require(start in 0..end && end <= input.size)
    val length = end - start
    var offset = start
    var hash = if (length >= 32) {
        var v1 = PRIME1 + PRIME2
        var v2 = PRIME2
        var v3 = 0uL
        var v4 = 0uL - PRIME1
        while (offset <= end - 32) {
            v1 = round(v1, input.readUnsignedLE(offset, 8))
            v2 = round(v2, input.readUnsignedLE(offset + 8, 8))
            v3 = round(v3, input.readUnsignedLE(offset + 16, 8))
            v4 = round(v4, input.readUnsignedLE(offset + 24, 8))
            offset += 32
        }
        var merged = v1.rotateLeftBy(1) + v2.rotateLeftBy(7) + v3.rotateLeftBy(12) + v4.rotateLeftBy(18)
        for (lane in listOf(v1, v2, v3, v4)) merged = (merged xor round(0uL, lane)) * PRIME1 + PRIME4
        merged
    } else PRIME5
    hash += length.toULong()
    while (offset <= end - 8) {
        hash = (hash xor round(0uL, input.readUnsignedLE(offset, 8))).rotateLeftBy(27) * PRIME1 + PRIME4
        offset += 8
    }
    if (offset <= end - 4) {
        hash = (hash xor (input.readUnsignedLE(offset, 4) * PRIME1)).rotateLeftBy(23) * PRIME2 + PRIME3
        offset += 4
    }
    while (offset < end) {
        hash = (hash xor (input[offset++].toUByte().toULong() * PRIME5)).rotateLeftBy(11) * PRIME1
    }
    hash = (hash xor (hash shr 33)) * PRIME2
    hash = (hash xor (hash shr 29)) * PRIME3
    return hash xor (hash shr 32)
}
