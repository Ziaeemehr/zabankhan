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

// Adapted from Airlift Aircompressor's Huffman, FiniteStateEntropy and literal readers.
internal class Huffman {
    private val weights = IntArray(256)
    private val ranks = IntArray(MAX_TABLE_LOG + 1)
    private val symbols = ByteArray(1 shl MAX_TABLE_LOG)
    private val bitCounts = IntArray(1 shl MAX_TABLE_LOG)
    private val fseReader = FseTableReader()
    private val fseTable = FiniteStateEntropy.Table(6)
    private var tableLog = 0

    fun reset() { tableLog = 0 }

    fun readLiterals(input: ByteArray, offset: Int, end: Int): Pair<ByteArray, Int> {
        require(offset < end) { "Missing Zstandard literals" }
        val descriptor = input[offset].toInt() and 255
        val type = descriptor and 3
        val format = descriptor shr 2 and 3
        val compressed = type >= 2
        val headerSize = if (compressed) maxOf(3, format + 2) else when (format) {
            1 -> 2
            3 -> 3
            else -> 1
        }
        require(headerSize <= end - offset) { "Truncated Zstandard literals header" }
        val header = input.littleEndian(offset, headerSize)
        val start = offset + headerSize
        if (!compressed) {
            val size = (header shr (if (headerSize == 1) 3 else 4)).toInt()
            require(size <= BLOCK_LIMIT)
            val stored = if (type == 1) 1 else size
            require(stored <= end - start) { "Truncated Zstandard literals" }
            val decoded = if (type == 1) ByteArray(size) { input[start] } else input.copyOfRange(start, start + size)
            return decoded to start + stored
        }

        val sizeBits = when (headerSize) {
            3 -> 10
            4 -> 14
            else -> 18
        }
        val mask = (1 shl sizeBits) - 1
        val size = (header shr 4).toInt() and mask
        val stored = (header shr (4 + sizeBits)).toInt() and mask
        require(size <= BLOCK_LIMIT && stored <= end - start) { "Invalid Zstandard literals sizes" }
        val next = start + stored
        val streamStart = if (type == 2) start + readTable(input, start, next) else start
        return decode(input, streamStart, next, size, format == 0) to next
    }

    private fun readTable(input: ByteArray, offset: Int, end: Int): Int {
        require(offset < end) { "Missing Zstandard Huffman table" }
        val descriptor = input[offset].toInt() and 255
        val start = offset + 1
        val stored: Int
        val count: Int
        if (descriptor >= 128) {
            count = descriptor - 127
            stored = (count + 1) / 2
            require(stored <= end - start) { "Truncated Zstandard Huffman table" }
            repeat(count) { index ->
                val pair = input[start + index / 2].toInt() and 255
                weights[index] = if (index % 2 == 0) pair shr 4 else pair and 15
            }
        } else {
            stored = descriptor
            require(stored in 1..(end - start)) { "Truncated Zstandard Huffman weights" }
            val limit = start + stored
            val tableBytes = fseReader.readFseTable(fseTable, input, start, limit, 255, 6)
            count = readWeights(input, start + tableBytes, limit)
        }
        require(count in 1..255)
        ranks.fill(0)
        var total = 0
        repeat(count) { index ->
            val weight = weights[index]
            require(weight in 0..MAX_TABLE_LOG) { "Invalid Zstandard Huffman weight" }
            ranks[weight]++
            total += (1 shl weight) shr 1
        }
        require(total != 0)
        val log = Int.SIZE_BITS - total.countLeadingZeroBits()
        require(log <= MAX_TABLE_LOG)
        val rest = (1 shl log) - total
        require(rest > 0 && rest and (rest - 1) == 0) { "Invalid Zstandard Huffman weights" }
        val lastWeight = Int.SIZE_BITS - rest.countLeadingZeroBits()
        weights[count] = lastWeight
        ranks[lastWeight]++
        require(ranks[1] >= 2 && ranks[1] % 2 == 0)
        var next = 0
        for (weight in 1..log) {
            val startRank = next
            next += ranks[weight] shl (weight - 1)
            ranks[weight] = startRank
        }
        for (symbol in 0..count) {
            val weight = weights[symbol]
            if (weight == 0) continue
            val startRank = ranks[weight]
            val endRank = startRank + (1 shl (weight - 1))
            require(endRank <= 1 shl log)
            symbols.fill(symbol.toByte(), startRank, endRank)
            bitCounts.fill(log + 1 - weight, startRank, endRank)
            ranks[weight] = endRank
        }
        tableLog = log
        return stored + 1
    }

    private fun readWeights(input: ByteArray, start: Int, end: Int): Int {
        val bits = BackwardZstdBits(input, start, end)
        val states = IntArray(2) { bits.read(fseTable.log2Size) }
        var index = 0
        var stream = 0
        while (true) {
            require(index <= 253) { "Too many Zstandard Huffman weights" }
            val state = states[stream]
            weights[index++] = fseTable.symbol[state].toInt() and 255
            val count = fseTable.numberOfBits[state].toInt()
            stream = 1 - stream
            if (count > bits.remaining) {
                weights[index++] = fseTable.symbol[states[stream]].toInt() and 255
                return index
            }
            states[1 - stream] = fseTable.newState[state] + bits.read(count)
        }
    }

    private fun decode(input: ByteArray, start: Int, end: Int, size: Int, singleStream: Boolean): ByteArray {
        require(tableLog != 0) { "Missing previous Zstandard Huffman table" }
        val output = ByteArray(size)
        if (singleStream) {
            decodeStream(input, start, end, output, 0, size)
        } else {
            require(end - start >= 10) { "Truncated Zstandard Huffman streams" }
            val segment = (size + 3) / 4
            require(3 * segment <= size)
            var cursor = start + 6
            repeat(4) { index ->
                val limit = if (index == 3) end else cursor + input.littleEndian(start + 2 * index, 2).toInt()
                require(limit in (cursor + 1)..end) { "Invalid Zstandard Huffman stream size" }
                decodeStream(input, cursor, limit, output, segment * index, if (index == 3) size else segment * (index + 1))
                cursor = limit
            }
        }
        return output
    }

    private fun decodeStream(input: ByteArray, start: Int, end: Int, output: ByteArray, from: Int, to: Int) {
        val bits = BackwardZstdBits(input, start, end)
        for (position in from until to) {
            val symbol = bits.peekPadded(tableLog)
            val count = bitCounts[symbol]
            require(count in 1..bits.remaining) { "Truncated Zstandard Huffman stream" }
            bits.remaining -= count
            output[position] = symbols[symbol]
        }
        require(bits.remaining == 0) { "Extra data in Zstandard Huffman stream" }
    }

    private companion object {
        const val MAX_TABLE_LOG = 12
        const val BLOCK_LIMIT = 128 * 1024
    }
}

private fun ByteArray.littleEndian(offset: Int, count: Int): Long {
    var value = 0L
    repeat(count) { index -> value = value or ((this[offset + index].toLong() and 255) shl (index * 8)) }
    return value
}

/** The highest set bit of the last byte ends the stream and is excluded from decoding. */
internal class BackwardZstdBits(private val input: ByteArray, private val start: Int, end: Int) {
    var remaining: Int

    init {
        require(start < end) { "Missing Zstandard bitstream" }
        val last = input[end - 1].toInt() and 255
        require(last != 0) { "Missing Zstandard bitstream end mark" }
        remaining = (end - start - 1) * 8 + (31 - last.countLeadingZeroBits())
    }

    fun peekPadded(count: Int): Int {
        val firstBit = maxOf(0, remaining - count)
        val byte = firstBit / 8
        val shift = firstBit % 8
        val available = remaining - firstBit
        if (available == 0) return 0
        val byteCount = (shift + available + 7) / 8
        val value = (input.littleEndian(start + byte, byteCount) ushr shift) and ((1L shl available) - 1)
        return (value shl (count - available)).toInt()
    }

    fun read(count: Int): Int {
        require(count <= remaining) { "Truncated Zstandard bitstream" }
        val value = peekPadded(count)
        remaining -= count
        return value
    }
}
