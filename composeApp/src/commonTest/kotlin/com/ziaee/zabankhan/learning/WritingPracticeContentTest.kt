package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.exams.ExamQuestionSet
import com.ziaee.zabankhan.exams.ExamQuestionItem
import com.ziaee.zabankhan.exams.ExamQuestionText
import com.ziaee.zabankhan.exams.ExamQuestionTask
import com.ziaee.zabankhan.exams.ExamSource
import kotlin.test.Test
import kotlin.test.assertEquals

class WritingPracticeContentTest {
    @Test
    fun countsFrenchContractionsAndHyphensAsOneWord() {
        assertEquals(5, writingWordCount("  J’habite ici !\nC’est-à-dire près d’ici.  "))
        assertEquals(0, writingWordCount("  ! … "))
    }

    @Test
    fun filtersBothLanguagesAndAllDocuments() {
        val item = ExamQuestionItem("x", 1, emptyList(), listOf(
            ExamQuestionText("Vivre à l’étranger", "زندگی در خارج"),
            ExamQuestionText("Chercher un emploi", "به‌دنبال کار"),
        ))
        val items = listOf(item)
        assertEquals(items, items.searchWritingTopics("etranger emploi"))
        assertEquals(items, items.searchWritingTopics("به دنبال كار"))
        assertEquals(emptyList(), items.searchWritingTopics("anniversaire"))
    }

    @Test
    fun onlyIncludesWrittenTasksInExamOrder() {
        fun task(skill: String, number: Int) = ExamQuestionTask("", skill, number, "", "", emptyList())
        val set = ExamQuestionSet("TCF Canada", ExamSource("", "", ""), listOf(
            task("EE", 3), task("EO", 2), task("EE", 1), task("EE", 2),
        ))
        assertEquals(listOf(1, 2, 3), set.writingTasks().map { it.task })
        assertEquals(listOf(60..120, 120..150, 120..180), set.writingTasks().map { tcfWritingWordRange(it.task) })
    }
}
