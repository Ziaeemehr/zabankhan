package com.ziaee.zabankhan

import java.io.File
import kotlin.test.*

class StringNamesTest {
    /** The build accepts the same name in two files, but the app then crashes when it shows that text. */
    @Test fun everyNameIsInOnlyOneFile() {
        val folders = File("src/commonMain/composeResources").listFiles { file -> file.name.startsWith("values") }.orEmpty()
        assertTrue(folders.size >= 3)
        folders.forEach { folder ->
            val names = folder.listFiles { file -> file.extension == "xml" }.orEmpty().flatMap { file ->
                Regex("<(?:string|plurals|string-array) name=\"([^\"]+)\"").findAll(file.readText()).map { it.groupValues[1] }
            }
            assertEquals(emptySet(), names.groupingBy { it }.eachCount().filterValues { it > 1 }.keys, folder.name)
        }
    }
}
