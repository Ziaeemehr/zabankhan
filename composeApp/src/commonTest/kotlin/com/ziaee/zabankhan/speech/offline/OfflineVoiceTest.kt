package com.ziaee.zabankhan.speech.offline

import com.ziaee.zabankhan.lang.Languages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import okio.FileSystem

class OfflineVoiceTest {
    @Test fun modelPathsAndCompleteness() {
        val fs = FileSystem.SYSTEM
        val base = (FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "offline-model-test")
        fs.deleteRecursively(base, mustExist = false)
        val model = Languages.FRENCH.offlineTtsModel!!
        val p = OfflineVoiceModel.paths(base, model)
        assertEquals(listOf(model.dirName, model.modelFile), p.model.segments.takeLast(2))
        fs.createDirectories(p.root)
        fs.write(p.model) { writeUtf8("m") }
        fs.write(p.tokens) { writeUtf8("t") }
        fs.createDirectories(p.dataDir)
        assertTrue(OfflineVoiceModel.isComplete(base, model, fs))
        fs.deleteRecursively(base)
    }

    @Test fun checksumMatchesAndRejectsMismatch() {
        val path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "offline-checksum.txt"
        FileSystem.SYSTEM.write(path) { writeUtf8("abc") }
        assertIs<ChecksumResult.Ok>(verifySha256(path, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
        assertIs<ChecksumResult.Mismatch>(verifySha256(path, "bad"))
        FileSystem.SYSTEM.delete(path)
    }

    @Test fun sentenceSplittingPreservesOriginalRanges() {
        val text = "  Bonjour !  Salut?\nEncore…  "
        assertEquals(listOf("Bonjour !", "Salut?", "Encore…"), splitSentences(text).map { text.substring(it.first, it.last + 1) })
        assertEquals(emptyList(), splitSentences(" \n  "))
    }

    @Test fun onlineFallsBackToPiperOnlyWhenDisconnectedAndEligible() {
        val french = Languages.FRENCH.code
        assertEquals(VoiceChoice(VoiceEngine.OFFLINE_TTS, true), OfflineVoicePolicy.chooseDecision("online", false, true, true, Languages.FRENCH.ttsLocale))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, true), OfflineVoicePolicy.chooseDecision("online", false, true, false, french))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, true), OfflineVoicePolicy.chooseDecision("online", false, false, true, french))
        assertEquals(VoiceChoice(VoiceEngine.OFFLINE_TTS, true), OfflineVoicePolicy.chooseDecision("online", false, true, true, "en_US"))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, true), OfflineVoicePolicy.chooseDecision("online", false, true, true, Languages.PERSIAN.code))
        assertEquals(VoiceChoice(VoiceEngine.ONLINE, false), OfflineVoicePolicy.chooseDecision("online", true, true, true, french))
        assertEquals(VoiceChoice(VoiceEngine.LOCAL, false), OfflineVoicePolicy.chooseDecision("local", false, true, true, french))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, false), OfflineVoicePolicy.chooseDecision("device", false, true, true, french))
    }

    @Test fun explicitPiperChoiceFallsBackToOnlineThenDevice() {
        val french = Languages.FRENCH.code
        assertEquals(VoiceChoice(VoiceEngine.OFFLINE_TTS, false), OfflineVoicePolicy.chooseDecision("offline", true, true, true, french))
        assertEquals(VoiceChoice(VoiceEngine.OFFLINE_TTS, false), OfflineVoicePolicy.chooseDecision("offline", true, true, true, Languages.ENGLISH.code))
        assertEquals(VoiceChoice(VoiceEngine.ONLINE, false), OfflineVoicePolicy.chooseDecision("offline", true, true, true, Languages.PERSIAN.code))
        assertEquals(VoiceChoice(VoiceEngine.ONLINE, false), OfflineVoicePolicy.chooseDecision("offline", true, true, false, french))
        assertEquals(VoiceChoice(VoiceEngine.ONLINE, false), OfflineVoicePolicy.chooseDecision("offline", true, false, true, french))
        assertEquals(VoiceChoice(VoiceEngine.OFFLINE_TTS, false), OfflineVoicePolicy.chooseDecision("offline", false, true, true, french))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, false), OfflineVoicePolicy.chooseDecision("offline", false, true, false, french))
    }
}
