package com.ziaee.zabankhan.lang

enum class TextDir { LTR, RTL }
enum class Script { LATIN, ARABIC, CYRILLIC, OTHER }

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

data class DictionaryArticleRule(val initial: Regex, val singular: String, val plural: String)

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
    /** Selectable, but its content is still incomplete; pickers say so. */
    val experimental: Boolean = false,
    val sentenceAbbreviations: Regex? = null,
    val sentenceOpeners: String = "",
    val matchDistinctAccents: String = "",
    val dictionaryIgnoredPunctuation: String = "",
    val dictionaryHeadwordArticles: Boolean = false,
    val dictionaryFeminineArticleOverrides: Map<String, String> = emptyMap(),
    val dictionaryUncertainFeminineArticle: Regex? = null,
    val dictionaryPluralArticles: Map<String, String> = emptyMap(),
    val dictionaryPronouns: List<String> = emptyList(),
    val meaningVerbSubjects: Set<String> = emptySet(),
    val dictionaryMasculineArticleRules: List<DictionaryArticleRule> = emptyList(),
    val dictionarySearchFoldsTypedAccents: Boolean = false,
    val idiomGapWords: Set<String> = emptySet(),
    val idiomGapLemmas: Set<String> = emptySet(),
    /** Repository that serves all downloads of this language; null keeps the original learn and dict repositories, which are near the 1 GB Pages limit. */
    val contentRepo: String? = null,
) {
    /** Lessons, images, audio, datasets and video clips. */
    val learnBase: String get() = PAGES + (contentRepo ?: "zabankhan-learn") + "/"
    val dictionaryBase: String get() = PAGES + (contentRepo ?: "zabankhan-dict") + "/"
}

private const val PAGES = "https://ziaeemehr.github.io/"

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
        // Henri is the default: Denise adds a t or d before a lone word that starts with a vowel (école, éléphant).
        onlineVoices = listOf("fr-FR-HenriNeural", "fr-FR-DeniseNeural", "fr-FR-VivienneMultilingualNeural", "fr-FR-RemyMultilingualNeural", "fr-CA-SylvieNeural", "fr-CA-AntoineNeural", "fr-BE-CharlineNeural", "fr-CH-ArianeNeural"),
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
        dictionaryPronouns = listOf("ich", "du", "er/sie/es", "wir", "ihr", "sie/Sie"),
        dictionaryHeadwordArticles = true,
        experimental = true,
    )
    val SPANISH = LanguageSpec(
        "es", "Spanish", "Español", Script.LATIN, TextDir.LTR, emptyList(), "es-ES", "es-ES", listOf(
            DictionaryLink("B-amooz", "https://dic.b-amooz.com/es/dictionary/w?word={word}", setOf("fa")),
            DictionaryLink("SpanishDict", "https://www.spanishdict.com/translate/{word}", setOf("en")),
            DictionaryLink("Glosbe", "https://glosbe.com/es/fa/{word}", setOf("fa")),
            DictionaryLink("RAE DLE", "https://dle.rae.es/{word}"),
            DictionaryLink("WordReference", "https://www.wordreference.com/esen/{word}", setOf("en")),
            DictionaryLink("Collins", "https://www.collinsdictionary.com/dictionary/spanish-english/{word}", setOf("en")),
            DictionaryLink("SpanishDict Conjugation", "https://www.spanishdict.com/conjugate/{word}"),
            DictionaryLink("Wiktionary", "https://es.wiktionary.org/wiki/{word}"),
        ),
        onlineVoices = listOf(
            "es-ES-ElviraNeural", "es-ES-AlvaroNeural", "es-ES-XimenaNeural",
            "es-MX-DaliaNeural", "es-MX-JorgeNeural", "es-AR-ElenaNeural",
            "es-AR-TomasNeural", "es-CO-SalomeNeural",
        ),
        offlineSpeechModel = OfflineSpeechModel(
            "vosk-model-small-es-0.42", "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip", 39,
        ),
        offlineTtsModel = OfflineTtsModel(
            dirName = "vits-piper-es_ES-davefx-medium",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-es_ES-davefx-medium.tar.bz2",
            sha256 = "a3f6beb54a9cb893279f72978a22f807a4d9fc9c7848157b524d5cc7b7f58b22",
            sizeBytes = 67184952L,
            modelFile = "es_ES-davefx-medium.onnx",
            voiceId = "davefx",
            voiceLabel = "Davefx (es)",
        ),
        voicePreview = "¡Hola! Así suena esta voz al leer en voz alta.",
        grammarSearchStopWords = setOf("y", "o", "vs", "el", "la", "los", "las", "lo", "un", "una", "unos", "unas", "de", "del"),
        grammarAlternativeSeparator = " o ",
        ownDictionaryAvailable = true,
        dictionaryLeadingArticles = setOf("el", "la", "los", "las", "un", "una", "unos", "unas", "lo"),
        dictionaryNounArticles = mapOf("m" to "el", "f" to "la", "mf" to "el/la"),
        dictionaryHeadwordArticles = true,
        dictionaryFeminineArticleOverrides = (
            "agua águila alma arma hambre hacha hada área aula ala arpa acta asma hampa habla alba ancla asta alga ama ave"
        ).split(' ').associateWith { "el" },
        dictionaryUncertainFeminineArticle = Regex("^h?[aá]", RegexOption.IGNORE_CASE),
        dictionaryPluralArticles = mapOf("m" to "los", "f" to "las", "mf" to "los/las"),
        dictionaryPronouns = listOf("yo", "tú", "él/ella/usted", "nosotros", "vosotros", "ellos/ustedes"),
        meaningVerbSubjects = setOf("yo", "tú", "él", "ella", "usted", "nosotros", "nosotras", "vosotros", "vosotras", "ellos", "ellas", "ustedes"),
        sentenceAbbreviations = Regex(
            """(?<!\p{L})(?:sra?|srt[ao]|dr[ao]?|uds?|vds?|prof[ao]?|d|dña|núm|pág|p\.\s*ej|ee\.\s*uu|rr\.\s*hh|cc\.\s*oo)\.""",
            RegexOption.IGNORE_CASE,
        ),
        sentenceOpeners = "¿¡",
        dictionaryIgnoredPunctuation = "¿¡«»?!",
        distinctAccents = "ñ",
        matchDistinctAccents = "ñ",
        experimental = true,
    )
    val ITALIAN = LanguageSpec(
        "it", "Italian", "Italiano", Script.LATIN, TextDir.LTR,
        listOf("l'", "un'", "dell'", "all'", "dall'", "nell'", "sull'", "coll'", "d'", "c'", "dov'", "com'", "quest'", "quell'", "bell'", "sant'"),
        "it-IT", "it-IT", listOf(
            DictionaryLink("Treccani", "https://www.treccani.it/vocabolario/{word}/"),
            DictionaryLink("WordReference", "https://www.wordreference.com/iten/{word}", setOf("en")),
            DictionaryLink("Reverso Context", "https://context.reverso.net/translation/italian-english/{word}", setOf("en")),
            DictionaryLink("Collins", "https://www.collinsdictionary.com/dictionary/italian-english/{word}", setOf("en")),
            DictionaryLink("Wiktionary", "https://it.wiktionary.org/wiki/{word}"),
            DictionaryLink("Reverso Coniugazione", "https://conjugator.reverso.net/conjugation-italian-verb-{word}.html"),
        ),
        onlineVoices = listOf("it-IT-IsabellaNeural", "it-IT-DiegoNeural", "it-IT-ElsaNeural", "it-IT-GiuseppeMultilingualNeural"),
        offlineSpeechModel = OfflineSpeechModel(
            "vosk-model-small-it-0.22", "https://alphacephei.com/vosk/models/vosk-model-small-it-0.22.zip", 48,
        ),
        offlineTtsModel = OfflineTtsModel(
            dirName = "vits-piper-it_IT-paola-medium",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-it_IT-paola-medium.tar.bz2",
            sha256 = "7541f75778afa164e44e34baaef63befad7698595df26a95ca944b63ef1a16b4",
            sizeBytes = 67_221_173L,
            modelFile = "it_IT-paola-medium.onnx",
            voiceId = "paola",
            voiceLabel = "Paola (it)",
        ),
        voicePreview = "Ciao! Ecco come suona questa voce quando legge ad alta voce.",
        grammarSearchStopWords = setOf("e", "o", "vs", "il", "lo", "la", "i", "gli", "le", "un", "uno", "una", "di", "del"),
        grammarAlternativeSeparator = " o ",
        ownDictionaryAvailable = true,
        dictionaryLeadingArticles = setOf("il", "lo", "la", "i", "gli", "le", "l'", "un", "uno", "una", "un'"),
        dictionaryNounArticles = mapOf("m" to "il", "f" to "la", "mf" to "il/la"),
        dictionaryElidingInitials = "aàeèéiìoòuù",
        dictionaryMasculineArticleRules = listOf(
            DictionaryArticleRule(Regex("^(?:s[^aeiouàèéìòù]|[zx]|gn|pn|ps|[iy][aeiou])", RegexOption.IGNORE_CASE), "lo", "gli"),
            DictionaryArticleRule(Regex("^[aàeèéiìoòuù]", RegexOption.IGNORE_CASE), "l'", "gli"),
        ),
        dictionaryHeadwordArticles = true,
        dictionaryPluralArticles = mapOf("m" to "i", "f" to "le", "mf" to "i/le"),
        dictionaryPronouns = listOf("io", "tu", "lui/lei", "noi", "voi", "loro"),
        meaningVerbSubjects = setOf("io", "tu", "lui", "lei", "noi", "voi", "loro", "egli", "ella", "essi", "esse"),
        idiomGapWords = setOf("mi", "ti", "si", "ci", "vi", "lo", "la", "li", "le", "gli", "ne", "non", "mai", "già", "sempre", "ancora", "davvero", "molto"),
        idiomGapLemmas = setOf("essere", "avere"),
        sentenceAbbreviations = Regex(
            """(?<!\p{L})(?:sig(?:\.\s*ra|\.\s*na|g)?|dott(?:\.\s*ssa)?|prof(?:\.\s*ssa)?|avv|ing|geom|ecc|es|p\.\s*es|pag|pp|n|art|cap|a\.\s*c|d\.\s*c)\.""",
            RegexOption.IGNORE_CASE,
        ),
        dictionaryIgnoredPunctuation = "«»?!",
        matchDistinctAccents = "èéàìòù",
        dictionarySearchFoldsTypedAccents = true,
        experimental = true,
        contentRepo = "zabankhan-langs",
    )
    val RUSSIAN = LanguageSpec(
        "ru", "Russian", "Русский", Script.CYRILLIC, TextDir.LTR, emptyList(), "ru-RU", "ru-RU", listOf(
            DictionaryLink("Wiktionary", "https://ru.wiktionary.org/wiki/{word}"),
            DictionaryLink("OpenRussian", "https://en.openrussian.org/ru/{word}", setOf("en")),
            DictionaryLink("Glosbe", "https://glosbe.com/ru/fa/{word}", setOf("fa")),
            DictionaryLink("Reverso Context", "https://context.reverso.net/translation/russian-english/{word}", setOf("en")),
            DictionaryLink("Academic", "https://academic.ru/searchall.php?SWord={word}"),
            DictionaryLink("Reverso Спряжение", "https://conjugator.reverso.net/conjugation-russian-verb-{word}.html"),
        ),
        onlineVoices = listOf("ru-RU-SvetlanaNeural", "ru-RU-DmitryNeural"),
        offlineSpeechModel = OfflineSpeechModel(
            "vosk-model-small-ru-0.22", "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip", 46,
        ),
        offlineTtsModel = OfflineTtsModel(
            dirName = "vits-piper-ru_RU-irina-medium",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ru_RU-irina-medium.tar.bz2",
            sha256 = "1fc0f54e5e084fe287c07909f2f6e0ba6d857864cf800e3ab80286a4e8233008",
            sizeBytes = 67_153_308L,
            modelFile = "ru_RU-irina-medium.onnx",
            voiceId = "irina",
            voiceLabel = "Irina (ru)",
        ),
        voicePreview = "Привет! Вот так звучит этот голос, когда читает вслух.",
        grammarSearchStopWords = setOf("и", "или", "vs", "в", "на", "с", "по"),
        grammarAlternativeSeparator = " или ",
        ownDictionaryAvailable = true,
        dictionaryPronouns = listOf("я", "ты", "он/она/оно", "мы", "вы", "они"),
        meaningVerbSubjects = setOf("я", "ты", "он", "она", "оно", "мы", "вы", "они"),
        idiomGapWords = setOf("не", "ни", "уже", "еще", "всегда", "никогда", "очень", "так", "же", "бы"),
        sentenceAbbreviations = Regex(
            """(?<!\p{L})(?:т\.\s*е|т\.\s*д|т\.\s*п|гг|г|вв|в|др|пр|им|ул|д|кв|стр|руб|тыс|млн|проф|см|напр)\.""",
            RegexOption.IGNORE_CASE,
        ),
        dictionaryIgnoredPunctuation = "«»„“?!",
        distinctAccents = "й",
        matchDistinctAccents = "й",
        experimental = true,
        contentRepo = "zabankhan-langs",
    )
    val PERSIAN = LanguageSpec(
        "fa", "Persian", "فارسی", Script.ARABIC, TextDir.RTL, emptyList(), "fa-IR", "fa-IR", listOf(
            DictionaryLink("Dehkhoda / Vajehyab", "https://vajehyab.com/?q={word}"),
            DictionaryLink("Glosbe", "https://glosbe.com/fa/en/{word}", setOf("en")),
            DictionaryLink("Abadis", "https://abadis.ir/fatofa/{word}/"),
        ),
    )
    val all: List<LanguageSpec> = listOf(FRENCH, ENGLISH, GERMAN, SPANISH, ITALIAN, RUSSIAN, PERSIAN)

    /** Supported learning content. */
    val learnable: List<LanguageSpec> = listOf(FRENCH, ENGLISH, GERMAN, SPANISH, ITALIAN, RUSSIAN)
    /** Languages currently selectable in onboarding and settings. */
    val enabledLearning: List<LanguageSpec> = learnable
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

/** Folders that are not a language (old French paths such as `images/a2`) stay in the original repository. */
fun learnBase(code: String): String = (Languages.byCode(code) ?: Languages.FRENCH).learnBase
