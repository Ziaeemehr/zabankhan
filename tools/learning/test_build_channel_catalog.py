import tempfile
import unittest
from pathlib import Path

from build_channel_catalog import build, classify, dedupe, detect_username, merge, parse_date, parse_size

def message(mid, name, size="10 MB", date="3 May 2025, 10:00:00"):
    return f"""<div class="message default clearfix" id="message{mid}"><div class="body">
    <div class="pull_right date details" title="{date}"></div>
    <a class="media_file" href="f.pdf"><div class="title">{name}</div><div class="status">{size}</div></a></div></div>"""

class ChannelCatalogTest(unittest.TestCase):
    def test_classify_keeps_learning_and_drops_news(self):
        spirou = classify({"filename": "Spirou_23_Avril_2025.pdf"})
        self.assertEqual((spirou["series"], spirou["category"], spirou["subcategory"]), ("Spirou", "magazines", "children"))
        fle = classify({"filename": "Le FLE en jeux ! Niveau A2.pdf"})
        self.assertEqual((fle["category"], fle["level"]), ("fle", "A2"))
        book = classify({"filename": "Les volcans (Mes p'tites questions).pdf"})
        self.assertEqual((book["title"], book["series"]), ("Les volcans", "Mes p'tites questions"))
        self.assertIsNone(classify({"filename": "Le_Figaro_Jeudi_6_Mars_2025.pdf"}))
        self.assertIsNone(classify({"filename": "Gala_France_Mai_2025.pdf"}))

    def test_parse(self):
        self.assertEqual(parse_size("53.1 MB"), int(53.1 * 1024 ** 2))
        self.assertIsNone(parse_size(""))
        self.assertEqual(parse_date("10 May 2026, 11:06:49"), "2026-05-10")

    def test_dedupe_same_issue_different_spelling(self):
        a = {"messageId": 2, "series": "Mon petit Science&Vie avec Nano", "title": "Mon_petit_Science&Vie Novembre 2025", "category": "magazines"}
        b = {"messageId": 9, "series": "Mon petit Science&Vie avec Nano", "title": "Mon Petit Science & Vie - novembre 2025", "category": "magazines"}
        self.assertEqual([e["messageId"] for e in dedupe([b, a])], [2])

    def test_build_detects_username_and_merges_additively(self):
        with tempfile.TemporaryDirectory() as directory:
            first, second = Path(directory) / "messages.html", Path(directory) / "messages2.html"
            link = '<a href="https://t.me/some_channel">x</a>'
            first.write_text(link + message(10, "Spirou_1_Mai_2025.pdf") + message(11, "Le_Figaro_1_Mai_2025.pdf"), encoding="utf-8")
            second.write_text(link + message(12, "Spirou_8_Mai_2025.pdf"), encoding="utf-8")
            self.assertEqual(detect_username([first]), "some_channel")
            username, scanned, entries = build([first], [])
            self.assertEqual((username, scanned, [e["messageId"] for e in entries]), ("some_channel", 2, [10]))
            self.assertEqual(entries[0]["url"], "https://t.me/some_channel/10")
            _, _, entries = build([second], entries)
            self.assertEqual(sorted(e["messageId"] for e in entries), [10, 12])
            self.assertEqual(len(merge(entries, entries)), 2)

    def test_missing_username_stops(self):
        with tempfile.TemporaryDirectory() as directory:
            page = Path(directory) / "messages.html"
            page.write_text(message(1, "Spirou_1_Mai_2025.pdf"), encoding="utf-8")
            with self.assertRaises(SystemExit):
                build([page], [])

if __name__ == "__main__":
    unittest.main()
