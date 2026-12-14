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

/** Standard Zstandard frames, adapted from Airlift Aircompressor's ZstdFrameDecompressor. */
internal fun decompressZstd(input: ByteArray): ByteArray {
    val reader = ZstdReader(input)
    val output = ZstdOutput()
    val compressed = ZstdCompressedBlockDecoder()
    while (reader.remaining > 0) {
        reader.requireBytes(4)
        val magic = reader.readU32()
        if (magic and 0xfffffff0L == 0x184d2a50L) {
            reader.requireBytes(4)
            val size = reader.readU32()
            require(size <= reader.remaining.toLong()) { "Truncated Zstandard skippable frame" }
            reader.skip(size.toInt())
            continue
        }
        require(magic == ZSTD_MAGIC) { "Invalid Zstandard frame magic" }
        compressed.reset()
        val frameOutputStart = output.size

        val descriptor = reader.readU8()
        require(descriptor and 0x08 == 0) { "Reserved Zstandard frame header bits are set" }
        val singleSegment = descriptor and 0x20 != 0
        val dictionaryFlag = descriptor and 3
        val contentSizeFlag = descriptor ushr 6
        var windowSize = -1L
        if (!singleSegment) {
            val windowDescriptor = reader.readU8()
            val exponent = windowDescriptor ushr 3
            val mantissa = windowDescriptor and 7
            val base = 1L shl (10 + exponent)
            windowSize = base + (base / 8) * mantissa
        }
        val dictionaryIdSize = when (dictionaryFlag) { 0 -> 0; 1 -> 1; 2 -> 2; else -> 4 }
        if (dictionaryIdSize != 0) {
            val dictionaryId = reader.readLittleEndian(dictionaryIdSize)
            require(dictionaryId == 0L) { "Zstandard dictionaries are not supported" }
        }
        val contentSizeSize = when (contentSizeFlag) {
            0 -> if (singleSegment) 1 else 0
            1 -> 2
            2 -> 4
            else -> 8
        }
        val expectedSize = if (contentSizeSize == 0) -1L else {
            val value = reader.readLittleEndian(contentSizeSize)
            require(value in 0..MAX_ZSTD_OUTPUT_BYTES.toLong()) { "Invalid Zstandard content size" }
            if (contentSizeSize == 2) value + 256 else value
        }
        if (singleSegment) windowSize = expectedSize
        require(windowSize <= MAX_ZSTD_OUTPUT_BYTES && expectedSize <= MAX_ZSTD_OUTPUT_BYTES - frameOutputStart) {
            "Zstandard frame exceeds supported size"
        }
        val hasChecksum = descriptor and 4 != 0

        var lastBlock: Boolean
        do {
            reader.requireBytes(3)
            val header = reader.readU24()
            lastBlock = header and 1 != 0
            val blockType = (header ushr 1) and 3
            val blockSize = header ushr 3
            require(blockSize <= MAX_ZSTD_BLOCK_BYTES) { "Zstandard block exceeds maximum size" }
            val blockOutputStart = output.size
            when (blockType) {
                0 -> {
                    reader.requireBytes(blockSize)
                    output.append(input, reader.position, blockSize)
                    reader.skip(blockSize)
                }
                1 -> {
                    reader.requireBytes(1)
                    output.appendRepeated(reader.readU8(), blockSize)
                }
                2 -> {
                    reader.requireBytes(blockSize)
                    compressed.decode(input, reader.position, blockSize, output, frameOutputStart, windowSize.toInt())
                    reader.skip(blockSize)
                }
                else -> error("Reserved Zstandard block type")
            }
            require(output.size - blockOutputStart <= MAX_ZSTD_BLOCK_BYTES) { "Zstandard decoded block exceeds maximum size" }
        } while (!lastBlock)

        require(expectedSize < 0 || expectedSize == (output.size - frameOutputStart).toLong()) { "Zstandard content size does not match frame header" }
        if (hasChecksum) {
            reader.requireBytes(4)
            val checksum = reader.readU32()
            require(checksum == output.checksumFrom(frameOutputStart)) { "Invalid Zstandard frame checksum" }
        }
    }
    return output.toByteArray()
}

private const val ZSTD_MAGIC = 0xfd2fb528L
private const val MAX_ZSTD_OUTPUT_BYTES = 256 * 1024 * 1024
private const val MAX_ZSTD_BLOCK_BYTES = 128 * 1024

private class ZstdReader(private val bytes: ByteArray) {
    var position: Int = 0
        private set
    val remaining: Int get() = bytes.size - position

    fun requireBytes(count: Int) { require(count >= 0 && count <= remaining) { "Truncated Zstandard frame" } }
    fun readU8(): Int { requireBytes(1); return bytes[position++].toInt() and 0xff }
    fun readU24(): Int = readU8() or (readU8() shl 8) or (readU8() shl 16)
    fun readU32(): Long = readLittleEndian(4)
    fun readLittleEndian(count: Int): Long {
        require(count in 1..8)
        requireBytes(count)
        var result = 0L
        repeat(count) { result = result or (readU8().toLong() shl (8 * it)) }
        return result
    }
    fun skip(count: Int) { requireBytes(count); position += count }
}

private class ZstdOutput {
    private var bytes = ByteArray(256)
    var size = 0
        private set

    private fun ensureCapacity(additional: Int) {
        require(additional >= 0 && size <= Int.MAX_VALUE - additional) { "Zstandard output is too large" }
        val required = size + additional
        require(required <= MAX_ZSTD_OUTPUT_BYTES) { "Zstandard output exceeds maximum size" }
        if (required <= bytes.size) return
        var capacity = bytes.size
        while (capacity < required) capacity = if (capacity > Int.MAX_VALUE / 2) required else capacity * 2
        bytes = bytes.copyOf(capacity)
    }

    fun append(source: ByteArray, offset: Int, length: Int) {
        ensureCapacity(length)
        source.copyInto(bytes, size, offset, offset + length)
        size += length
    }

    fun appendRepeated(value: Int, count: Int) {
        ensureCapacity(count)
        repeat(count) { bytes[size + it] = value.toByte() }
        size += count
    }

    fun appendMatch(offset: Int, count: Int) {
        ensureCapacity(count)
        // The match can overlap its source, so each byte is available for the next copy.
        for (index in size until size + count) bytes[index] = bytes[index - offset]
        size += count
    }

    fun checksumFrom(start: Int): Long = xxHash64(bytes, start, size).toUInt().toLong()

    fun append(source: ByteArray) = append(source, 0, source.size)
    fun toByteArray(): ByteArray = bytes.copyOf(size)
}

/** Stateful frame-local pieces retained across compressed blocks. */
private class ZstdCompressedBlockDecoder {
    private val huffman = Huffman()
    private val fse = FseTableReader()
    private val literalsLengthTable = FiniteStateEntropy.Table(LITERAL_LENGTH_TABLE_LOG)
    private val offsetTable = FiniteStateEntropy.Table(OFFSET_TABLE_LOG)
    private val matchLengthTable = FiniteStateEntropy.Table(MATCH_LENGTH_TABLE_LOG)
    private var currentLiteralsLengthTable: FiniteStateEntropy.Table? = null
    private var currentOffsetTable: FiniteStateEntropy.Table? = null
    private var currentMatchLengthTable: FiniteStateEntropy.Table? = null
    private val previousOffsets = intArrayOf(1, 4, 8)

    fun reset() {
        huffman.reset()
        currentLiteralsLengthTable = null
        currentOffsetTable = null
        currentMatchLengthTable = null
        previousOffsets[0] = 1
        previousOffsets[1] = 4
        previousOffsets[2] = 8
    }

    fun decode(input: ByteArray, offset: Int, blockSize: Int, decoded: ZstdOutput, frameStart: Int, windowSize: Int) {
        val blockStart = decoded.size
        require(blockSize >= 2) { "Compressed Zstandard block is too small" }
        val end = offset + blockSize
        require(offset >= 0 && end <= input.size) { "Truncated compressed Zstandard block" }
        val (literals, afterLiterals) = huffman.readLiterals(input, offset, end)
        require(afterLiterals < end) { "Missing Zstandard sequence count" }
        var cursor = afterLiterals
        val first = input[cursor++].toInt() and 0xff
        var sequenceCount = first
        if (first == 255) {
            require(cursor + 2 <= end) { "Truncated Zstandard sequence count" }
            sequenceCount = (input[cursor].toInt() and 0xff) or ((input[cursor + 1].toInt() and 0xff) shl 8)
            sequenceCount += 0x7f00
            cursor += 2
        } else if (first > 127) {
            require(cursor < end) { "Truncated Zstandard sequence count" }
            sequenceCount = ((first - 128) shl 8) or (input[cursor++].toInt() and 0xff)
        }
        if (sequenceCount == 0) {
            require(cursor == end) { "Unexpected data after empty Zstandard sequence stream" }
            decoded.append(literals)
            return
        }
        require(cursor < end) { "Missing Zstandard sequence mode byte" }
        val modes = input[cursor++].toInt() and 0xff
        require(modes and 3 == 0) { "Reserved Zstandard sequence mode bits are set" }
        val llResult = readTable((modes ushr 6) and 3, currentLiteralsLengthTable, literalsLengthTable, input, cursor, end, 35, LITERAL_LENGTH_TABLE_LOG)
        currentLiteralsLengthTable = llResult.first
        cursor += llResult.second
        val ofResult = readTable((modes ushr 4) and 3, currentOffsetTable, offsetTable, input, cursor, end, 28, OFFSET_TABLE_LOG)
        currentOffsetTable = ofResult.first
        cursor += ofResult.second
        val mlResult = readTable((modes ushr 2) and 3, currentMatchLengthTable, matchLengthTable, input, cursor, end, 52, MATCH_LENGTH_TABLE_LOG)
        currentMatchLengthTable = mlResult.first
        cursor += mlResult.second

        val bits = BackwardZstdBits(input, cursor, end)
        val llTable = currentLiteralsLengthTable!!
        val ofTable = currentOffsetTable!!
        val mlTable = currentMatchLengthTable!!
        var llState = bits.read(llTable.log2Size)
        var ofState = bits.read(ofTable.log2Size)
        var mlState = bits.read(mlTable.log2Size)

        var literalsPosition = 0
        for (sequenceIndex in 0 until sequenceCount) {
            val llCode = llTable.symbol[llState].toInt() and 0xff
            val ofCode = ofTable.symbol[ofState].toInt() and 0xff
            val mlCode = mlTable.symbol[mlState].toInt() and 0xff
            val offsetBits = ofCode
            var matchOffset = OFFSET_CODES_BASE[ofCode]
            if (ofCode > 0) {
                matchOffset += bits.read(offsetBits)
            }
            if (ofCode <= 1) {
                if (llCode == 0) matchOffset++
                if (matchOffset != 0) {
                    var previous = if (matchOffset == 3) previousOffsets[0] - 1 else previousOffsets[matchOffset]
                    if (previous == 0) previous = 1
                    if (matchOffset != 1) previousOffsets[2] = previousOffsets[1]
                    previousOffsets[1] = previousOffsets[0]
                    previousOffsets[0] = previous
                    matchOffset = previous
                } else matchOffset = previousOffsets[0]
            } else {
                previousOffsets[2] = previousOffsets[1]
                previousOffsets[1] = previousOffsets[0]
                previousOffsets[0] = matchOffset
            }
            val mlBits = MATCH_LENGTH_BITS[mlCode]
            var matchLength = MATCH_LENGTH_BASE[mlCode]
            if (mlCode > 31) {
                matchLength += bits.read(mlBits)
            }
            val llBits = LITERALS_LENGTH_BITS[llCode]
            var literalLength = LITERALS_LENGTH_BASE[llCode]
            if (llCode > 15) {
                literalLength += bits.read(llBits)
            }

            require(literalLength <= literals.size - literalsPosition) { "Zstandard literals are truncated" }
            require(decoded.size - blockStart + literalLength + matchLength <= MAX_ZSTD_BLOCK_BYTES) {
                "Zstandard decoded block exceeds maximum size"
            }
            decoded.append(literals, literalsPosition, literalLength)
            literalsPosition += literalLength
            require(matchOffset in 1..minOf(windowSize, decoded.size - frameStart)) { "Invalid Zstandard match offset" }
            decoded.appendMatch(matchOffset, matchLength)

            if (sequenceIndex != sequenceCount - 1) {
                val llStateBits = llTable.numberOfBits[llState].toInt() and 0xff
                llState = llTable.newState[llState] + bits.read(llStateBits)
                val mlStateBits = mlTable.numberOfBits[mlState].toInt() and 0xff
                mlState = mlTable.newState[mlState] + bits.read(mlStateBits)
                val ofStateBits = ofTable.numberOfBits[ofState].toInt() and 0xff
                ofState = ofTable.newState[ofState] + bits.read(ofStateBits)
            }
        }
        require(bits.remaining == 0) { "Unexpected bits after Zstandard sequence stream" }
        decoded.append(literals, literalsPosition, literals.size - literalsPosition)
    }

    private fun readTable(
        mode: Int,
        previous: FiniteStateEntropy.Table?,
        table: FiniteStateEntropy.Table,
        input: ByteArray,
        offset: Int,
        end: Int,
        maxSymbol: Int,
        maxTableLog: Int,
    ): Pair<FiniteStateEntropy.Table, Int> = when (mode) {
        0 -> when (maxSymbol) {
            35 -> DEFAULT_LITERALS_LENGTH_TABLE
            28 -> DEFAULT_OFFSET_CODES_TABLE
            else -> DEFAULT_MATCH_LENGTH_TABLE
        } to 0
        1 -> {
            require(offset < end) { "Missing RLE sequence table" }
            require((input[offset].toInt() and 255) <= maxSymbol) { "Invalid RLE sequence symbol" }
            FseTableReader.initializeRleTable(table, input[offset])
            table to 1
        }
        2 -> table to fse.readFseTable(table, input, offset, end, maxSymbol, maxTableLog)
        3 -> (previous ?: error("Missing repeated Zstandard sequence table")) to 0
        else -> error("Invalid Zstandard sequence table mode")
    }
}
