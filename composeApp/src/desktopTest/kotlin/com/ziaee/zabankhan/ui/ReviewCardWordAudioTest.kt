package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.accessibility_play_sentence
import com.ziaee.zabankhan.resources.accessibility_play_word
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ReviewCardWordAudioTest {
    private fun check(word: String, revealed: Boolean, wordButtons: Int, sentenceButtons: Int) = runComposeUiTest {
        var playWord = ""
        var playSentence = ""
        setContent {
            playWord = stringResource(Res.string.accessibility_play_word)
            playSentence = stringResource(Res.string.accessibility_play_sentence)
            MaterialTheme {
                Box(Modifier.size(640.dp, 360.dp)) {
                    EntryFlashcard(VocabEntry(id = 1, lang = "fr", word = word, meaning = "x", sentence = "Bonjour à tous."),
                        revealed = revealed, interactive = true, onFlip = {}, onPlayWord = {}, onPlaySentence = {},
                        sentenceTranslation = null, sentenceTranslationLoading = false, sentenceTranslationError = false,
                        modifier = Modifier)
                }
            }
        }
        waitForIdle()
        onAllNodesWithContentDescription(playWord).assertCountEquals(wordButtons)
        onAllNodesWithContentDescription(playSentence).assertCountEquals(sentenceButtons)
    }

    @Test fun frenchFrontHasSpeaker() = check("bonjour", revealed = false, wordButtons = 1, sentenceButtons = 0)
    @Test fun frenchBackHasBothSpeakers() = check("bonjour", revealed = true, wordButtons = 1, sentenceButtons = 1)
    @Test fun persianFrontHasNoSpeaker() = check("سلام به همه", revealed = false, wordButtons = 0, sentenceButtons = 0)
    @Test fun persianBackKeepsOnlySentenceSpeaker() = check("سلام به همه", revealed = true, wordButtons = 0, sentenceButtons = 1)
}
