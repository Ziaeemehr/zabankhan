package com.ziaee.zabankhan.learning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LessonImagesTest {
    @Test fun distinguishesBundledKeysFromRemotePaths() {
        assertFalse(isRemoteLessonImageKey("meeting"))
        assertFalse(isRemoteLessonImageKey(null))
        assertTrue(isRemoteLessonImageKey("images/unit-7/lessonimg_travail_1.webp"))
        assertFalse(isRemoteLessonImageKey("/images/cover.webp"))
        assertFalse(isRemoteLessonImageKey("images/../cover.webp"))
    }

    @Test fun buildsCachePathUnderLearningImages() {
        assertEquals(
            "/app/files/learning/images/images/unit-7/lessonimg_travail_1.webp",
            learningImageCachePath("/app/files/", "images/unit-7/lessonimg_travail_1.webp"),
        )
    }
}
