package com.ziaee.zabankhan.learning

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class EnglishPilotPackTest {
    @Test
    fun bundledEnglishPackPassesAppValidationAndHasItsImages() {
        val assets = File("src/androidMain/assets/pilot")
        val catalog = Json.decodeFromString<LearningPackCatalog>(assets.resolve("catalog-en.json").readText())
        val entry = assertNotNull(catalog.newestFor("en", "A1"))
        val pack = verifiedLearningPack(assets.resolve(entry.file.substringAfterLast('/')).readBytes(), entry)
        val images = pack.lessons.flatMap { lesson ->
            listOfNotNull(lesson.cover) + lesson.turns.mapNotNull { it.image }
        }.filter(::isRemoteLessonImageKey).distinct()
        assertTrue(images.isNotEmpty())
        images.forEach { path -> assertTrue(assets.resolve(path).isFile, "Missing pilot image: $path") }
    }
}
