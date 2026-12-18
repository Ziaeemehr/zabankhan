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


if __name__ == "__main__":
    unittest.main()
