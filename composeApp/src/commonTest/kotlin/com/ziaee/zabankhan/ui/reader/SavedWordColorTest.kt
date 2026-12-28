package com.ziaee.zabankhan.ui.reader

import androidx.compose.ui.graphics.Color
import com.ziaee.zabankhan.srs.VocabStatus
import com.ziaee.zabankhan.ui.theme.HighlightColor
import com.ziaee.zabankhan.ui.theme.highlightSwatch
import kotlin.test.Test
import kotlin.test.assertEquals

class SavedWordColorTest {
    @Test fun chosenColorReplacesTheStageTintAndUnknownNamesFallBack() {
        val stage = VocabStatus.NEW.containerColor(false).copy(alpha = .7f)
        assertEquals(stage, VocabStatus.NEW.savedWordBackground("", false))
        assertEquals(stage, VocabStatus.NEW.savedWordBackground("GONE", false))
        assertEquals(Color.Unspecified, VocabStatus.NEW.savedWordBackground(NO_SAVED_WORD_COLOR, false))
        val blue = highlightSwatch(HighlightColor.BLUE, false)
        assertEquals(blue.copy(alpha = .7f), VocabStatus.NEW.savedWordBackground("BLUE", false))
        assertEquals(blue.copy(alpha = .12f), VocabStatus.LEARNED.savedWordBackground("BLUE", false))
    }
}
