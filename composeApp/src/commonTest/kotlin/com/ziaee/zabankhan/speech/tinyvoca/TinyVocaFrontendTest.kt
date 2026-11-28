package com.ziaee.zabankhan.speech.tinyvoca

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class TinyVocaFrontendTest {
    @Test fun chunksKeepNumbersAndAbbreviationsTogether() {
        val chunks=TinyVocaFrontend.chunks(TinyVocaFrontend.normalizeText("3.5 M. Dupont à 8:30"))
        assertEquals(listOf(false to "3.5 Monsieur Dupont à 8:30"),chunks)
    }
    @Test fun sentenceSplitDoesNotBreakAfterTitles() {
        assertEquals(listOf("M. Dupont arrive.","Il est là !"),TinyVocaFrontend.sentences("M. Dupont arrive. Il est là !"))
    }
    @Test fun phonemizationMatchesTheCheckpointInventory()=runTest {
        val pieces=TinyVocaFrontend.chunks(TinyVocaFrontend.normalizeText("Bonjour ! Je m'appelle Claire, et j'apprends le français avec plaisir."))
        val ph=TinyVocaFrontend.tokenize(pieces.map { (punct,text)-> if(punct) true to listOf(listOf(text to 0)) else false to when(text) {
            "Bonjour" -> TinyVocaFrontend.parseEspeak("b_ɔ̃_ʒ_ˈu_ʁ")
            "Je m'appelle Claire" -> TinyVocaFrontend.parseEspeak("ʒ_ə- m_a_p_ˈɛ_l k_l_ˈɛ_ʁ")
            "et j'apprends le français avec plaisir" -> TinyVocaFrontend.parseEspeak("e ʒ_a_p_ʁ_ˈɑ̃ l_ə- f_ʁ_ɑ̃_s_ˈɛ_ a_v_ˌɛ_k p_l_ɛ_z_ˈi_ʁ")
            else -> emptyList()
        } })
        assertContentEquals(intArrayOf(1,18,49,28,43,34,8,28,47,3,29,40,17,39,33,3,21,33,39,34,5,38,3,28,40,17,34,48,3,33,47,3,23,34,48,25,39,3,40,24,39,21,3,17,33,39,26,37,34,6,2),ph.ids)
        assertContentEquals(intArrayOf(0,0,0,0,1,0,0,0,0,0,0,0,0,1,0,0,0,0,1,0,0,0,0,0,0,0,0,1,0,0,0,0,0,0,0,0,1,0,0,0,2,0,0,0,0,0,0,1,0,0,0),ph.stress)
    }
}
