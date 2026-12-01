package com.ziaee.zabankhan.speech.offline

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import okio.FileSystem
import okio.Path.Companion.toPath

class OfflineVoiceTest {
    @Test fun modelPathsAndCompleteness() {
        val fs = FileSystem.SYSTEM
        val base = (FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "offline-model-test")
        fs.deleteRecursively(base, mustExist = false)
        val p = OfflineVoiceModel.paths(base)
        assertTrue(p.model.toString().endsWith("${OfflineVoiceModel.DIR_NAME}/${OfflineVoiceModel.MODEL_FILE}"))
        fs.createDirectories(p.root)
        fs.write(p.model) { writeUtf8("m") }
        fs.write(p.tokens) { writeUtf8("t") }
        fs.createDirectories(p.dataDir)
        assertTrue(OfflineVoiceModel.isComplete(base, fs))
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
        assertEquals(VoiceChoice(VoiceEngine.OFFLINE_FRENCH, true), OfflineVoicePolicy.chooseDecision("online", false, true, true, "fr-FR"))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, true), OfflineVoicePolicy.chooseDecision("online", false, true, false, "fr"))
        assertEquals(VoiceChoice(VoiceEngine.ONLINE, false), OfflineVoicePolicy.chooseDecision("online", true, true, true, "fr"))
        assertEquals(VoiceChoice(VoiceEngine.LOCAL, false), OfflineVoicePolicy.chooseDecision("local", false, true, true, "fr"))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, false), OfflineVoicePolicy.chooseDecision("device", false, true, true, "fr"))
    }

    @Test fun explicitPiperChoiceRequiresFrenchFlagAndModel() {
        assertEquals(VoiceChoice(VoiceEngine.OFFLINE_FRENCH, false), OfflineVoicePolicy.chooseDecision("offline", true, true, true, "fr"))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, false), OfflineVoicePolicy.chooseDecision("offline", true, true, true, "en"))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, false), OfflineVoicePolicy.chooseDecision("offline", true, true, false, "fr"))
        assertEquals(VoiceChoice(VoiceEngine.DEVICE, false), OfflineVoicePolicy.chooseDecision("offline", true, false, true, "fr"))
    }
}
