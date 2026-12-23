package com.ziaee.zabankhan.lang

enum class TextDir { LTR, RTL }
enum class Script { LATIN, ARABIC, OTHER }

data class DictionaryLink(
    val name: String,
    val urlTemplate: String,
    val meaningLangs: Set<String> = emptySet(),
) {
    fun urlFor(word: String): String = urlTemplate.replace("{word}", percentEncode(word))
    fun supportsMeaningLanguage(code: String): Boolean = meaningLangs.isEmpty() || code in meaningLangs
}

data class OfflineSpeechModel(val name: String, val url: String, val downloadMb: Int)

class OfflineTtsModel(
    val dirName: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    val modelFile: String,
    val voiceId: String,
    val voiceLabel: String,
) {
    val downloadMb get() = (sizeBytes / 1_000_000).toInt()
}

data class LanguageSpec(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val script: Script,
    val direction: TextDir,
    val elisionPrefixes: List<String>,
    val ttsLocale: String,
    val sttLocale: String,
    val dictionaryLinks: List<DictionaryLink>,
    val onlineVoices: List<String> = emptyList(),
    val voicePreview: String = "",
    val offlineSpeechModel: OfflineSpeechModel? = null,
    val channelCatalogFile: String? = null,
    val bundledContent: Boolean = false,
    val grammarSearchStopWords: Set<String> = emptySet(),
    val grammarAlternativeSeparator: String? = null,
    val vocabularyLessonTag: Regex? = null,
    val ownDictionaryAvailable: Boolean = false,
    val dictionaryLeadingArticles: Set<String> = emptySet(),
    val monolingualPackId: String? = null,
    val learnerPackId: String? = null,
    val monolingualSourceUrlTemplate: String? = null,
    val dictionaryNounArticles: Map<String, String> = emptyMap(),
    val hasBundledDictionaryLinks: Boolean = false,
    val dictionaryElidingInitials: String = "",
    val dictionaryAmbiguousArticleInitials: String = "",
    val dictionaryUnelidedHeadwords: Set<String> = emptySet(),
    val offlineTtsModel: OfflineTtsModel? = null,
    /** Accented letters that make different words ("schon" / "schön"), so clip search must not fold them. */
    val distinctAccents: String = "",
)

object Languages {
    val FRENCH = LanguageSpec(
        "fr", "French", "Français", Script.LATIN, TextDir.LTR,
        listOf("l'", "d'", "j'", "m'", "t'", "s'", "n'", "c'", "qu'", "jusqu'", "lorsqu'", "puisqu'"),
        "fr-FR", "fr-FR", listOf(
            // Keep this reference available even when the app's meaning language is Persian;
            // WordReference still provides a useful French-English entry.
            DictionaryLink("WordReference", "https://www.wordreference.com/fren/{word}"),
            DictionaryLink("Reverso Conjugaison", "https://conjugator.reverso.net/conjugation-french-verb-{word}.html"),
            DictionaryLink("B-amooz", "https://dic.b-amooz.com/fr/dictionary/w?word={word}", setOf("fa")),
            DictionaryLink("Glosbe", "https://glosbe.com/fr/fa/{word}", setOf("fa")),
            DictionaryLink("Larousse", "https://www.larousse.fr/dictionnaires/francais/{word}"),
            DictionaryLink("Linguee", "https://www.linguee.com/french-english/search?source=auto&query={word}", setOf("en")),
            DictionaryLink("Wiktionary", "https://fr.wiktionary.org/wiki/{word}"),
        ),
        onlineVoices = listOf("fr-FR-DeniseNeural", "fr-FR-HenriNeural", "fr-FR-VivienneMultilingualNeural", "fr-FR-RemyMultilingualNeural", "fr-CA-SylvieNeural", "fr-CA-AntoineNeural", "fr-BE-CharlineNeural", "fr-CH-ArianeNeural"),
        offlineSpeechModel = OfflineSpeechModel("vosk-model-small-fr-0.22", "https://alphacephei.com/vosk/models/vosk-model-small-fr-0.22.zip", 41),
        offlineTtsModel = OfflineTtsModel(
            dirName = "vits-piper-fr_FR-tom-medium",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fr_FR-tom-medium.tar.bz2",
            sha256 = "3d8258ef8466b5d5f2cc46c06e1415d3d01c9cbaeed8b6d5b3d152073672472c",
            sizeBytes = 67202955L,
            modelFile = "fr_FR-tom-medium.onnx",
            voiceId = "tom",
            voiceLabel = "Tom (fr)",
        ),
        channelCatalogFile = "channel-sorbonne.json",
        bundledContent = true,
        voicePreview = "Bonjour ! Voici un exemple de cette voix naturelle.",
        grammarSearchStopWords = setOf("et", "ou", "vs", "la", "le", "les", "de", "des", "du", "un", "une"),
        grammarAlternativeSeparator = " ou ",
        vocabularyLessonTag = Regex("\\s*—\\s*Leçon\\s+(\\d+)\\s*$"),
        ownDictionaryAvailable = true,
        dictionaryLeadingArticles = setOf("le", "la", "les", "un", "une", "du", "des", "l'"),
        dictionaryNounArticles = mapOf("m" to "le", "f" to "la", "p" to "les"),
        dictionaryElidingInitials = "aàâæeéèêëiîïoôœuùûü",
        dictionaryAmbiguousArticleInitials = "hy",
        dictionaryUnelidedHeadwords = setOf("onze", "oui", "un"),
        hasBundledDictionaryLinks = true,
        monolingualPackId = "fr/monolingual",
        learnerPackId = "fr/learner",
        monolingualSourceUrlTemplate = "https://fr.wiktionary.org/wiki/{word}",
    )
    val ENGLISH = LanguageSpec(
        "en", "English", "English", Script.LATIN, TextDir.LTR, emptyList(), "en-US", "en-US", listOf(
            DictionaryLink("B-amooz", "https://dic.b-amooz.com/en/dictionary/w?word={word}", setOf("fa")),
            DictionaryLink("Glosbe", "https://glosbe.com/en/fa/{word}", setOf("fa")),
            DictionaryLink("Abadis", "https://abadis.ir/entofa/{word}/", setOf("fa")),
            DictionaryLink("Cambridge", "https://dictionary.cambridge.org/dictionary/english/{word}"),
            DictionaryLink("WordReference", "https://www.wordreference.com/definition/{word}", setOf("en")),
            DictionaryLink("Oxford Learner's", "https://www.oxfordlearnersdictionaries.com/definition/english/{word}"),
            DictionaryLink("Collins", "https://www.collinsdictionary.com/dictionary/english/{word}"),
            DictionaryLink("Wiktionary", "https://en.wiktionary.org/wiki/{word}"),
            DictionaryLink("Merriam-Webster", "https://www.merriam-webster.com/dictionary/{word}"),
        ),
        onlineVoices = listOf("en-US-AriaNeural", "en-US-GuyNeural", "en-US-JennyNeural", "en-US-AvaMultilingualNeural", "en-US-AndrewMultilingualNeural", "en-GB-SoniaNeural", "en-GB-RyanNeural", "en-AU-NatashaNeural"),
        offlineSpeechModel = OfflineSpeechModel("vosk-model-small-en-us-0.15", "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip", 40),
        offlineTtsModel = OfflineTtsModel(
            dirName = "vits-piper-en_US-lessac-medium",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
            sha256 = "9e3febfacf0abf4270172d2958bcec246032b7e88efc2720840cc80c93de334e",
            sizeBytes = 67230653L,
            modelFile = "en_US-lessac-medium.onnx",
            voiceId = "lessac",
            voiceLabel = "Lessac (en)",
        ),
        voicePreview = "Hello! Here is a sample of this natural voice.",
        grammarSearchStopWords = setOf("and", "or", "vs", "the", "a", "an", "of"),
        grammarAlternativeSeparator = " or ",
        dictionaryLeadingArticles = setOf("the", "a", "an"),
        ownDictionaryAvailable = true,
        learnerPackId = "en/learner",
    )
    val GERMAN = LanguageSpec(
        "de", "German", "Deutsch", Script.LATIN, TextDir.LTR, emptyList(), "de-DE", "de-DE", listOf(
            DictionaryLink("B-amooz", "https://dic.b-amooz.com/de/dictionary/w?word={word}", setOf("fa")),
            DictionaryLink("Glosbe", "https://glosbe.com/de/fa/{word}", setOf("fa")),
            DictionaryLink("Duden", "https://www.duden.de/rechtschreibung/{word}"),
            DictionaryLink("DWDS", "https://www.dwds.de/wb/{word}"),
            DictionaryLink("PONS", "https://en.pons.com/translate/german-english/{word}", setOf("en")),
            DictionaryLink("Collins", "https://www.collinsdictionary.com/dictionary/german-english/{word}", setOf("en")),
            DictionaryLink("Verbformen", "https://www.verbformen.de/konjugation/?w={word}"),
            DictionaryLink("Wiktionary", "https://de.wiktionary.org/wiki/{word}"),
        ),
        onlineVoices = listOf(
            "de-DE-KatjaNeural", "de-DE-ConradNeural",
            "de-DE-SeraphinaMultilingualNeural", "de-DE-FlorianMultilingualNeural",
            "de-AT-IngridNeural", "de-AT-JonasNeural", "de-CH-LeniNeural", "de-CH-JanNeural",
        ),
        offlineSpeechModel = OfflineSpeechModel(
            "vosk-model-small-de-0.15", "https://alphacephei.com/vosk/models/vosk-model-small-de-0.15.zip", 46,
        ),
        offlineTtsModel = OfflineTtsModel(
            dirName = "vits-piper-de_DE-thorsten-medium",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-de_DE-thorsten-medium.tar.bz2",
            sha256 = "50487d9c95fdf2191f31d2588569381063ba1591dcd4c7d4bdd30f12b2191714",
            sizeBytes = 67214254L,
            modelFile = "de_DE-thorsten-medium.onnx",
            voiceId = "thorsten",
            voiceLabel = "Thorsten (de)",
        ),
        voicePreview = "Hallo! So klingt diese Stimme beim Vorlesen.",
        grammarSearchStopWords = setOf("und", "oder", "vs", "der", "die", "das", "den", "dem", "des", "ein", "eine", "von"),
        grammarAlternativeSeparator = " oder ",
        dictionaryLeadingArticles = setOf(
            "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "eines", "einer",
        ),
        ownDictionaryAvailable = true,
        dictionaryNounArticles = mapOf("m" to "der", "f" to "die", "n" to "das", "p" to "die"),
        distinctAccents = "äöü",
    )
    val PERSIAN = LanguageSpec(
        "fa", "Persian", "فارسی", Script.ARABIC, TextDir.RTL, emptyList(), "fa-IR", "fa-IR", listOf(
            DictionaryLink("Dehkhoda / Vajehyab", "https://vajehyab.com/?q={word}"),
            DictionaryLink("Glosbe", "https://glosbe.com/fa/en/{word}", setOf("en")),
            DictionaryLink("Abadis", "https://abadis.ir/fatofa/{word}/"),
        ),
    )
    val all: List<LanguageSpec> = listOf(FRENCH, ENGLISH, GERMAN, PERSIAN)

    /** Supported learning content, including temporarily unavailable language choices. */
    val learnable: List<LanguageSpec> = listOf(FRENCH, ENGLISH, GERMAN)
    val visibleLearning: List<LanguageSpec> get() = learnable.filter { it != GERMAN || DebugPilot.germanEnabled }
    /** Languages currently selectable in onboarding and settings. */
    val enabledLearning: List<LanguageSpec> get() = visibleLearning.filter { it != ENGLISH || DebugPilot.assets != null }
    fun byCode(code: String): LanguageSpec? = all.firstOrNull { it.code == code.lowercase() }
}

/** RFC 3986 UTF-8 encoding, safe for both path segments and query values. */
fun percentEncode(word: String): String = buildString {
    val hex = "0123456789ABCDEF"
    for (byte in word.encodeToByteArray()) {
        val value = byte.toInt() and 255
        if (value in 65..90 || value in 97..122 || value in 48..57 || value.toChar() in "-._~") append(value.toChar())
        else { append('%'); append(hex[value shr 4]); append(hex[value and 15]) }
    }
}
