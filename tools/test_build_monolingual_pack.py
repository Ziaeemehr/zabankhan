"""python3 tools/test_build_monolingual_pack.py"""
import json
import tempfile
from pathlib import Path

from build_monolingual_pack import extract_headwords, tidy


def row(lang, word, pos, gloss, tags=(), example=""):
    return {"lang_code": lang, "word": word, "pos": pos, "tags": list(tags),
            "senses": [{"glosses": [gloss], "examples": [{"text": example}] if example else []}]}


def run(rows, lang, wanted):
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "x.jsonl"
        path.write_text("\n".join(map(json.dumps, rows)), encoding="utf-8")
        return extract_headwords(path, lang, wanted)


out = run([row("es", "año", "noun", "Intervalo de tiempo.", ["masculine"]), row("es", "ano", "noun", "Orificio."),
           row("es", "capital", "noun", "Población.", ["feminine"]), row("es", "capital", "noun", "Bienes.", ["masculine"]),
           row("es", "por favor", "phrase", "Expresión de cortesía.")],
          "es", {("año", "noun"), ("capital", "noun"), ("por favor", "adverb")})
assert set(out) == {("año", "noun"), ("capital", "noun"), ("por favor", "adverb")}
assert out["año", "noun"]["gender"] == "m"
assert out["capital", "noun"]["gender"] == ""
assert [s["tags"] for s in out["capital", "noun"]["senses"]] == [["feminine"], ["masculine"]]

out = run([row("de", "konkret", "adj", "anschaulich"), row("de", "gut", "adj", "nicht schlecht"), row("de", "gut", "adv", "leicht")],
          "de", {("konkret", "adverb"), ("gut", "adverb"), ("gut", "adjective")})
assert out["konkret", "adverb"]["senses"][0]["definition"] == "anschaulich"
assert [s["definition"] for s in out["gut", "adverb"]["senses"]] == ["leicht"]

assert tidy("Bewohner in dem unter [2] beschriebenen Gebäude") == "Bewohner in dem Gebäude"
assert tidy("población de las ciudades₁.") == "población de las ciudades."
print("ok")
