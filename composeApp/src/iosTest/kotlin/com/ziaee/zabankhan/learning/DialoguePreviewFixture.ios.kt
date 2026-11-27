package com.ziaee.zabankhan.learning

import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSProcessInfo

internal actual fun readDialoguePreviewFixture(): String {
    val module = (NSProcessInfo.processInfo.environment["PDF_FIXTURE"] as String).toPath()
        .parent!!.parent!!.parent!!.parent!!
    return FileSystem.SYSTEM.read(module / "src/commonMain/composeResources/files/learning/previews/dialogues.json") { readUtf8() }
}
