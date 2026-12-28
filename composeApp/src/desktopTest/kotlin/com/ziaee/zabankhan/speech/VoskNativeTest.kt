package com.ziaee.zabankhan.speech

import org.vosk.LibVosk
import org.vosk.LogLevel
import kotlin.test.Test

class VoskNativeTest {
    /** The first call binds every native function, so it fails when the jar and its library disagree. */
    @Test fun nativeLibraryHasEveryFunction() = LibVosk.setLogLevel(LogLevel.WARNINGS)
}
