package com.ziaee.zabankhan.content

import com.ziaee.zabankhan.lang.Languages
import java.io.File
import kotlin.test.Test

class AnkiPackageSmokeTest {
    @Test fun readsAvailableRealAnkiPackages() {
        val paths = listOf(
            "/Users/ziaee/git/ankideck/Comm_diag_a2b1_units.apkg",
            "/Users/ziaee/projects/FR/AnkiDecks_develop/TCF Vocabulary.apkg",
            "/Users/ziaee/Documents/Edito_A2_unite_6.apkg",
            "/Users/ziaee/Downloads/anki_commu_dial/A1 (V2).apkg",
        )
        paths.filter { File(it).isFile }.forEach { path ->
            val pkg = readAnkiPackage(
                File(path).readBytes(), System.currentTimeMillis(),
                cacheDirectory = requireNotNull(System.getProperty("java.io.tmpdir")),
            )
            val mapped = pkg.export.cards.mapNotNull { card ->
                mapAnkiCard(card, Languages.FRENCH, Languages.PERSIAN.code)?.let { card to it }
            }
            val swapped = mapped.count { (card, result) ->
                result.word != cleanAnkiText(card.front).lines().joinToString(" ").trim()
            }
            val decks = pkg.export.cards.flatMap { ankiDeckPaths(it.deck) }.distinct().size
            println("$path cards=${pkg.export.cards.size} decks=$decks swapped=$swapped")
        }
    }
}
