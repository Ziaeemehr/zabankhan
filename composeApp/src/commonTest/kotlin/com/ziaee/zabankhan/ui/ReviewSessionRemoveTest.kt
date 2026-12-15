package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.srs.VocabAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReviewSessionRemoveTest {
    private fun card(id: Long) = VocabEntry(id = id, lang = Languages.ENGLISH.code, word = "word$id")

    @Test fun removesMiddleCardWithoutShiftingAnswers() {
        val first = card(1)
        val middle = card(2)
        val last = card(3)
        val answer = SessionAnswer(first, VocabAnswer.KNEW, first, 1)
        val session = ReviewSession(listOf(first, middle, last)).answered(answer)

        val removed = session.remove(middle.id)

        assertEquals(listOf(first, last), removed.cards)
        assertEquals(listOf(answer), removed.answers)
        assertEquals(last, removed.current)
    }

    @Test fun removingLastCardEndsSession() {
        val last = card(1)

        val removed = ReviewSession(listOf(last)).remove(last.id)

        assertEquals(emptyList(), removed.cards)
        assertEquals(emptyList(), removed.answers)
        assertNull(removed.current)
    }

    @Test fun removesPendingDuplicatesAndPreservesEarlierAnswerForSameCard() {
        val repeated = card(1)
        val other = card(2)
        val answer = SessionAnswer(repeated, VocabAnswer.FORGOT, repeated, 1)
        val session = ReviewSession(listOf(repeated, repeated, other)).answered(answer)

        val removed = session.remove(repeated.id)

        assertEquals(listOf(repeated, other), removed.cards)
        assertEquals(listOf(answer), removed.answers)
        assertEquals(other, removed.current)
        assertEquals(removed, removed.undo())
    }

    @Test fun undoFindsRequeuedCardAfterDeletionShiftsIt() {
        val cards = (1L..5L).map(::card)
        val first = cards.first()
        val session = ReviewSession(cards).answered(SessionAnswer(first, VocabAnswer.FORGOT, first, 1))

        assertEquals(ReviewSession(cards - cards[1]), session.remove(cards[1].id).undo())
    }
}
