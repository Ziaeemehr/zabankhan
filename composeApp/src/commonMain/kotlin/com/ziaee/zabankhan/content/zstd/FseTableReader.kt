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

import kotlin.math.abs

/** FSE normalized-count reader derived from Airlift Aircompressor. */
internal class FseTableReader {
    private val nextSymbol = ShortArray(MAX_SYMBOL + 1)
    private val normalizedCounters = ShortArray(MAX_SYMBOL + 1)

    fun readFseTable(
        table: FiniteStateEntropy.Table,
        input: ByteArray,
        offset: Int,
        limit: Int,
        maxSymbol: Int,
        maxTableLog: Int,
    ): Int {
        require(offset >= 0 && limit <= input.size && limit - offset >= 4) { "Not enough input bytes" }
        require(maxSymbol in 0..MAX_SYMBOL && maxTableLog in MIN_TABLE_LOG..MAX_TABLE_LOG)
        var cursor = offset

        var bitStream = readIntLittleEndian(input, cursor, limit)
        val tableLog = (bitStream and 0x0f) + MIN_TABLE_LOG
        var numberOfBits = tableLog + 1
        bitStream = bitStream ushr 4
        var bitCount = 4
        require(tableLog <= maxTableLog) { "FSE table size exceeds maximum allowed size" }

        var remaining = (1 shl tableLog) + 1
        var threshold = 1 shl tableLog
        var symbolNumber = 0
        var previousIsZero = false

        while (remaining > 1 && symbolNumber <= maxSymbol) {
            if (previousIsZero) {
                var zeroEnd = symbolNumber
                while ((bitStream and 0xffff) == 0xffff) {
                    zeroEnd += 24
                    if (cursor < limit - 5) {
                        cursor += 2
                        bitStream = readIntLittleEndian(input, cursor, limit) ushr bitCount
                    } else {
                        bitStream = bitStream ushr 16
                        bitCount += 16
                    }
                }
                while ((bitStream and 3) == 3) {
                    zeroEnd += 3
                    bitStream = bitStream ushr 2
                    bitCount += 2
                }
                zeroEnd += bitStream and 3
                bitCount += 2
                require(zeroEnd <= maxSymbol) { "Symbol larger than max value" }
                while (symbolNumber < zeroEnd) normalizedCounters[symbolNumber++] = 0

                if (cursor <= limit - 7 || cursor + (bitCount ushr 3) <= limit - 4) {
                    cursor += bitCount ushr 3
                    bitCount = bitCount and 7
                    bitStream = readIntLittleEndian(input, cursor, limit) ushr bitCount
                } else {
                    bitStream = bitStream ushr 2
                }
            }

            val max = (2 * threshold - 1) - remaining
            var count: Int
            if ((bitStream and (threshold - 1)) < max) {
                count = bitStream and (threshold - 1)
                bitCount += numberOfBits - 1
            } else {
                count = bitStream and (2 * threshold - 1)
                if (count >= threshold) count -= max
                bitCount += numberOfBits
            }
            count-- // extra accuracy

            remaining -= abs(count)
            require(remaining >= 1) { "Input is corrupted" }
            normalizedCounters[symbolNumber++] = count.toShort()
            previousIsZero = count == 0
            while (remaining < threshold) {
                numberOfBits--
                threshold = threshold ushr 1
            }

            if (cursor <= limit - 7 || cursor + (bitCount ushr 3) <= limit - 4) {
                cursor += bitCount ushr 3
                bitCount = bitCount and 7
            } else {
                bitCount -= 8 * (limit - 4 - cursor)
                cursor = limit - 4
            }
            bitStream = readIntLittleEndian(input, cursor, limit) ushr (bitCount and 31)
        }

        require(remaining == 1 && bitCount <= 32) { "Input is corrupted" }
        val actualMaxSymbol = symbolNumber - 1
        require(actualMaxSymbol <= MAX_SYMBOL) { "Max symbol value too large (too many symbols for FSE)" }
        cursor += (bitCount + 7) ushr 3

        val symbolCount = actualMaxSymbol + 1
        val tableSize = 1 shl tableLog
        require(table.symbol.size >= tableSize && table.newState.size >= tableSize && table.numberOfBits.size >= tableSize) {
            "FSE table storage is too small"
        }
        table.log2Size = tableLog

        var highThreshold = tableSize - 1
        for (symbol in 0 until symbolCount) {
            if (normalizedCounters[symbol].toInt() == -1) {
                table.symbol[highThreshold--] = symbol.toByte()
                nextSymbol[symbol] = 1
            } else {
                nextSymbol[symbol] = normalizedCounters[symbol]
            }
        }

        val position = spreadSymbols(normalizedCounters, actualMaxSymbol, tableSize, highThreshold, table.symbol)
        require(position == 0) { "Input is corrupted" }

        for (i in 0 until tableSize) {
            val symbol = table.symbol[i].toInt() and 0xff
            val nextState = nextSymbol[symbol].toInt()
            nextSymbol[symbol] = (nextState + 1).toShort()
            val bits = tableLog - highestBit(nextState)
            table.numberOfBits[i] = bits.toByte()
            table.newState[i] = (nextState shl bits) - tableSize
        }

        return cursor - offset
    }

    companion object {
        private const val MAX_SYMBOL = 255
        private const val MIN_TABLE_LOG = 5
        private const val MAX_TABLE_LOG = 12

        fun initializeRleTable(table: FiniteStateEntropy.Table, value: Byte) {
            require(table.symbol.isNotEmpty() && table.newState.isNotEmpty() && table.numberOfBits.isNotEmpty()) {
                "FSE table storage is empty"
            }
            table.log2Size = 0
            table.symbol[0] = value
            table.newState[0] = 0
            table.numberOfBits[0] = 0
        }

        private fun spreadSymbols(
            normalized: ShortArray,
            maxSymbol: Int,
            tableSize: Int,
            highThreshold: Int,
            symbols: ByteArray,
        ): Int {
            val mask = tableSize - 1
            val step = (tableSize ushr 1) + (tableSize ushr 3) + 3
            var position = 0
            for (symbol in 0..maxSymbol) {
                repeat(normalized[symbol].toInt().coerceAtLeast(0)) {
                    symbols[position] = symbol.toByte()
                    do {
                        position = (position + step) and mask
                    } while (position > highThreshold)
                }
            }
            return position
        }

        private fun highestBit(value: Int): Int {
            require(value > 0)
            var current = value
            var result = 0
            while (current > 1) {
                result++
                current = current ushr 1
            }
            return result
        }

        private fun readIntLittleEndian(input: ByteArray, offset: Int, limit: Int): Int {
            require(offset >= 0 && offset <= limit - 4 && limit <= input.size) { "Not enough input bytes" }
            return (input[offset].toInt() and 0xff) or
                ((input[offset + 1].toInt() and 0xff) shl 8) or
                ((input[offset + 2].toInt() and 0xff) shl 16) or
                ((input[offset + 3].toInt() and 0xff) shl 24)
        }
    }
}
