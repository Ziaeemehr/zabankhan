package com.ziaee.zabankhan.learning

internal actual fun readDialoguePreviewFixture(path: String): String =
    java.io.File("src/commonMain/composeResources/files/learning/$path").readText()
