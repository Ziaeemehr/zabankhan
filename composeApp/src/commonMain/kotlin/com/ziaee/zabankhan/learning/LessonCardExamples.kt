package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.resources.Res
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal object LessonCardExamples {
    private val lock = Mutex()
    private var examples: Map<String, Map<String, String>>? = null

    suspend fun forLesson(lesson: DialoguePreviewLesson): Map<String, String> = lock.withLock {
        val all = examples ?: strictJson.decodeFromString<Map<String, Map<String, String>>>(
            Res.readBytes("files/learning/card-examples.json").decodeToString(),
        ).also { examples = it }
        all[lesson.id].orEmpty()
    }
}
