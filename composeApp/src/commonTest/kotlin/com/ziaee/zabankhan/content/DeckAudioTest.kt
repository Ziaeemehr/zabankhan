package com.ziaee.zabankhan.content

import okio.Buffer
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals

class DeckAudioTest {
    @Test fun clipNamesMatchGenerator() {
        assertEquals("2c6886824abffc2eed2a.mp3", deckClipName("Ça te dit ?"))
        assertEquals("2c6886824abffc2eed2a.mp3", deckClipName("Ça\u00a0te dit\u202f?"))
        assertEquals("b1cdb591fd24d0989209.mp3", deckClipName("On va à la campagne ce week-end, ça te dit ?"))
    }

    @Test fun extractsOnlySafeStoredEntries() {
        val good = "0123456789abcdef0123.mp3"
        val zip = storedZip(listOf(good to "abc".encodeToByteArray(), "../evil.mp3" to byteArrayOf(1), "x/y.mp3" to byteArrayOf(2)))
        val fs = FileSystem.SYSTEM
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "deckaudio-${deckClipName("t")}"
        fs.deleteRecursively(dir)
        assertEquals(1, extractDeckAudio(zip, dir, fs))
        assertEquals("abc", fs.read(dir / good) { readUtf8() })
        assertEquals(listOf(dir / good), fs.list(dir))
        fs.deleteRecursively(dir)
    }

    private fun storedZip(files: List<Pair<String, ByteArray>>): ByteArray {
        val out = Buffer(); val central = Buffer(); val offsets = ArrayList<Int>()
        files.forEach { (name, data) ->
            offsets += out.size.toInt()
            out.writeIntLe(0x04034b50).writeShortLe(20).writeShortLe(0).writeShortLe(0).writeIntLe(0).writeIntLe(0)
                .writeIntLe(data.size).writeIntLe(data.size).writeShortLe(name.length).writeShortLe(0).writeUtf8(name).write(data)
        }
        files.forEachIndexed { i, (name, data) ->
            central.writeIntLe(0x02014b50).writeShortLe(20).writeShortLe(20).writeShortLe(0).writeShortLe(0).writeIntLe(0).writeIntLe(0)
                .writeIntLe(data.size).writeIntLe(data.size).writeShortLe(name.length).writeShortLe(0).writeShortLe(0)
                .writeShortLe(0).writeShortLe(0).writeIntLe(0).writeIntLe(offsets[i]).writeUtf8(name)
        }
        val start = out.size.toInt(); val size = central.size.toInt()
        out.writeAll(central)
        out.writeIntLe(0x06054b50).writeShortLe(0).writeShortLe(0).writeShortLe(files.size).writeShortLe(files.size)
            .writeIntLe(size).writeIntLe(start).writeShortLe(0)
        return out.readByteArray()
    }
}
