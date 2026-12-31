package com.ziaee.zabankhan.assistant

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExamGradeTest {
    @Test fun readsTheGradeAndLeavesTheFeedback() {
        assertEquals(ExamGrade("B1", 8, "- a mistake"), examGrade("GRADE: B1 8/20\n\n- a mistake"))
        assertEquals(ExamGrade("C1", 15, ""), examGrade("**Grade: c1 · 15 / 20**"))
    }

    @Test fun leavesOtherAnswersAlone() {
        assertNull(examGrade(""))
        assertNull(examGrade("Good text.\nGRADE: B1 8/20"))
        assertNull(examGrade("GRADE: B1 80/20"))
    }
}
