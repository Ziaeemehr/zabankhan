package com.ziaee.zabankhan.learning

internal actual fun readDialoguePreviewFixture(): String =
    java.io.File("src/commonMain/composeResources/files/learning/previews/dialogues.json").readText()
