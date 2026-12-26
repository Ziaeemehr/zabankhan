import importlib.util
import pathlib
import unittest


MODULE_PATH = pathlib.Path(__file__).with_name("build_pack.py")
SPEC = importlib.util.spec_from_file_location("build_pack", MODULE_PATH)
build_pack = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(build_pack)


class BuildPackTest(unittest.TestCase):
    def test_parse_channels(self):
        text = '''private val frenchChannels = listOf(
    VideoChannel("UCabc", "French One", "A1"),
    VideoChannel("UCdef", "News", "B2", category = "news"),
)
private val other = listOf()
'''
        self.assertEqual(build_pack.parse_channels(text, "fr"), [
            {"channel_id": "UCabc", "title": "French One", "category": "education"},
            {"channel_id": "UCdef", "title": "News", "category": "news"},
        ])

    def test_parse_vtt_rolling_duplicates_and_tags(self):
        vtt = '''WEBVTT

00:00:01.000 --> 00:00:02.000
<c>Bonjour</c>

00:00:02.000 --> 00:00:03.000
<c>Bonjour tout</c>

00:00:03.000 --> 00:00:04.000
<00:00:03.100>Bonjour tout le monde.</c>
'''
        self.assertEqual(build_pack.parse_vtt(vtt), [
            (1000, 2000, "Bonjour"), (2000, 3000, "tout"), (3000, 4000, "le monde.")])

    def test_html_entities_are_decoded(self):
        vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\n&gt;&gt; Tom &amp;&nbsp;Anna sono qui.\n"
        self.assertEqual("Tom & Anna sono qui.", build_pack.merge_sentences(build_pack.parse_vtt(vtt))[0][2])

    def test_merge_splits_and_filters(self):
        cues = [(0, 500, "Ceci est bon."), (600, 900, "[Music]."),
                (1000, 1200, "No."), (3000, 3500, "On continue sans fin avec beaucoup de mots pour dépasser la limite de vingt cinq mots et être rejeté par le filtre car cette phrase contient encore plusieurs mots supplémentaires pour dépasser vingt cinq."),
                (5000, 5500, "Encore une phrase utile !")]
        self.assertEqual(build_pack.merge_sentences(cues), [
            (0, 500, "Ceci est bon."), (5000, 5500, "Encore une phrase utile !")])

    def test_shards(self):
        import json, tempfile
        self.assertEqual(build_pack.shard_of("a"), "{:02x}".format(0xE40C292C % 256))
        with tempfile.TemporaryDirectory() as tmp:
            build_pack.build_shards(tmp, "fr", [{"youtube_id": "a", "channel": "c", "manual": True}],
                {"a": [(0, 100, "La chair de poule"), (100, 200, "L'eau froide, très froide.")]})
            shard = pathlib.Path(tmp, "fr", "shards", build_pack.shard_of("poule") + ".json")
            hits = json.loads(shard.read_bytes())["poule"]
            self.assertEqual(hits, [[0, 0, 100, "La chair de poule"]])
            index = json.loads(pathlib.Path(tmp, "fr", "index.json").read_text())
            self.assertEqual(index["videos"], [["a", "c", 1]])
            self.assertIn(build_pack.shard_of("tres"), index["shards"])

    def test_common_phrases(self):
        videos = [{"youtube_id": v} for v in "abcd"]
        cues = {v: [(0, 1, "Je ne sais pas."), (1, 2, "Il y a a il y.")] for v in "abc"}
        cues["d"] = [(0, 1, "Autre chose entierement."), (1, 2, "Il y a a il y.")]
        old = build_pack.COMMON_WORDS
        build_pack.COMMON_WORDS = 3  # il, a, y are in all 4 videos, the rest in 3
        try:
            phrases = build_pack.common_phrases(videos, cues, min_videos=3)
        finally:
            build_pack.COMMON_WORDS = old
        self.assertIn("je ne sais pas", phrases)
        self.assertIn("sais pas", phrases)
        self.assertNotIn("il y", phrases)          # only very common words
        self.assertNotIn("autre chose", phrases)   # one video only

    def test_german_keeps_umlauts_apart(self):
        self.assertEqual(build_pack.norm_text("Schön, Straße! Café", "de"), "schön straße cafe")
        self.assertEqual(build_pack.norm_text("scho\u0308n", "de"), "schön")
        self.assertEqual(build_pack.norm_text("Très schön", "fr"), "tres schon")

    def test_spanish_catalog_and_normalization(self):
        catalog = MODULE_PATH.parents[2] / "composeApp/src/commonMain/kotlin/com/ziaee/zabankhan/watch/VideoCatalog.kt"
        self.assertIn("Dreaming Spanish", {channel["title"] for channel in build_pack.parse_channels(catalog.read_text(encoding="utf-8"), "es")})
        self.assertEqual(build_pack.norm_text("«AÑO», ano, ¡pingüino! ¿Canción?", "es"), "año ano pinguino cancion")
        self.assertEqual(build_pack.norm_text("an\u0303o", "es"), "año")

    def test_spanish_caption_abbreviations_and_inverted_punctuation(self):
        words = ["El", "Sr.", "García", "vive", "en", "EE.", "UU.", "desde", "abril.", "¿Desde", "cuándo?"]
        timed = [(i * 100, (i + 1) * 100, word) for i, word in enumerate(words)]
        expected = [(0, 900, "El Sr. García vive en EE. UU. desde abril."), (900, 1100, "¿Desde cuándo?")]
        self.assertEqual(build_pack.word_sentences(timed, lang="es"), expected)
        self.assertEqual(build_pack.merge_sentences(timed, lang="es"), expected)
        self.assertFalse(build_pack.language_sentence_end("Dijo p.", "ej. Madrid", "es"))
        self.assertTrue(build_pack.language_sentence_end("Dijo eso…", "¡sí!", "es"))

    def test_italian_catalog_and_elision_postings(self):
        catalog = MODULE_PATH.parents[2] / "composeApp/src/commonMain/kotlin/com/ziaee/zabankhan/watch/VideoCatalog.kt"
        source = catalog.read_text(encoding="utf-8")
        self.assertIn("Easy Italian", {channel["title"] for channel in build_pack.parse_channels(source, "it")})
        self.assertEqual(build_pack.norm_text("L'amico, un’amica, dell’acqua: dov'è? Quest’anno c’è!", "it"),
                         "l amico un amica dell acqua dov e quest anno c e")
        self.assertEqual(build_pack.norm_text("PERCHÉ perchè perche\u0301 là lì ciò più", "it"),
                         "perche perche perche la li cio piu")

    def test_italian_caption_abbreviations(self):
        words = ["La", "sig.ra", "Rossi", "citò", "p.", "es.", "l’art.", "3.", "Poi", "uscì."]
        timed = [(i * 100, (i + 1) * 100, word) for i, word in enumerate(words)]
        expected = [(0, 800, "La sig.ra Rossi citò p. es. l’art. 3."), (800, 1000, "Poi uscì.")]
        self.assertEqual(build_pack.word_sentences(timed, lang="it"), expected)
        self.assertEqual(build_pack.merge_sentences(timed, lang="it"), expected)
        self.assertFalse(build_pack.language_sentence_end("Nel 44 a.", "C. a Roma", "it"))
        self.assertFalse(build_pack.language_sentence_end("Il dott.", "Verdi", "it"))

    def test_russian_catalog_and_normalization(self):
        source = 'private val russianChannels = listOf<VideoChannel>(\n    VideoChannel("russian-channel", "Русский", category = "education"),\n)\n'
        self.assertEqual(["Русский"], [channel["title"] for channel in build_pack.parse_channels(source, "ru")])
        self.assertEqual(build_pack.norm_text("Всё ещё мо\u0301й и\u0306од, кто-то!", "ru"), "все еще мой йод кто то")

    def test_russian_caption_abbreviations(self):
        words = ["В", "2020", "г.", "Москва,", "т.", "е.", "ул.", "Мира.", "Потом", "всё."]
        timed = [(i * 100, (i + 1) * 100, word) for i, word in enumerate(words)]
        expected = [(0, 800, "В 2020 г. Москва, т. е. ул. Мира."), (800, 1000, "Потом всё.")]
        self.assertEqual(build_pack.word_sentences(timed, lang="ru"), expected)
        self.assertEqual(build_pack.merge_sentences(timed, lang="ru"), expected)

    def test_word_times_cut_sentences_inside_a_line(self):
        vtt = """WEBVTT

00:00:00.360 --> 00:00:02.910 align:start position:0%
 
Das<00:00:01.040><c> ist</c><00:00:01.520><c> gut.</c><00:00:02.160><c> Am</c><00:00:02.600><c> 3.</c>

00:00:02.910 --> 00:00:02.920 align:start position:0%
Das ist gut. Am 3.
 

00:00:02.920 --> 00:00:05.110 align:start position:0%
Das ist gut. Am 3.
Oktober<00:00:03.160><c> geht's</c><00:00:03.520><c> los.</c>

00:00:05.110 --> 00:00:05.120 align:start position:0%
Oktober geht's los.
 

00:00:05.120 --> 00:00:06.000 align:start position:0%
Oktober geht's los.
[Musik]

00:00:06.000 --> 00:00:07.000 align:start position:0%
[Musik]
Bis<00:00:06.500><c> bald</c>
"""
        self.assertEqual(build_pack.word_sentences(build_pack.parse_word_times(vtt)), [
            (360, 2160, "Das ist gut."), (2160, 5110, "Am 3. Oktober geht's los."), (6000, 7000, "Bis bald")])

    def test_waits_when_youtube_throttles(self):
        from types import SimpleNamespace as R
        from unittest import mock
        answers = [R(returncode=1, stderr="ERROR: HTTP Error 429: Too Many Requests"), R(returncode=0, stderr="")]
        with mock.patch.object(build_pack, "_run", side_effect=answers), mock.patch.object(build_pack.time, "sleep") as sleep, \
                mock.patch("builtins.print"):
            self.assertEqual(build_pack._run_politely([]).returncode, 0)
            sleep.assert_called_once_with(build_pack.THROTTLE_PAUSE_S)


if __name__ == "__main__":
    unittest.main()
