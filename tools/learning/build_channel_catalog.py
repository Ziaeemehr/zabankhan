"""Build the link-only Sorbonne channel catalog from Telegram Desktop HTML exports.

Reads private exports locally (never copied to git) and writes learning-suitable
metadata plus t.me post links. Re-run with more export files: entries merge by messageId.
"""
import argparse
import collections
import json
import re
import sys
import unicodedata
from datetime import datetime
from pathlib import Path

from scan_resources import scan

DEFAULT_OUTPUT = Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources/files/learning/channel-sorbonne.json"
LEVEL = re.compile(r"\b(A1|A2|B1|B2|C1|C2)\b")
HORS_SERIE = re.compile(r"\b(?:hs|hors serie)\b")

def fold(text):
    text = unicodedata.normalize("NFD", text.lower())
    text = "".join(c for c in text if unicodedata.category(c) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", text).strip()

# (folded-title regex, series or None=standalone, category, subcategory, audience, level)
# Order matters: first match wins. Anything unmatched is excluded (news, lifestyle, celebrity...).
def _mag(sub, audience, level, *rules):
    return [(pattern, series, "magazines", sub, audience, level) for pattern, series in rules]

RULES = (
    _mag("children", "children", "A2",
        (r"spirou|les amis de spirou", "Spirou"), (r"le journal de mickey", "Le Journal de Mickey"),
        (r"mon premier journal de mickey", "Mon premier Journal de Mickey"), (r"mickey junior", "Mickey Junior"),
        (r"super picsou geant", "Super Picsou Géant"), (r"picsou magazine", "Picsou Magazine"),
        (r"les tresors de picsou", "Les Trésors de Picsou"), (r"disney princesses", "Disney Princesses"),
        (r"mon premier abricot", "Mon premier Abricot"), (r"abricot", "Abricot"), (r"pirouette", "Pirouette"),
        (r"mille et une histoires", "Mille et Une Histoires"), (r"les mini mondes", "Les Mini Mondes"),
        (r"(?:l atelier des )?les? petites princesses", "Les Petites Princesses"), (r"mini girl", "Mini Girl"),
        (r"papoum", "Papoum"), (r"faunetastique", "Faunetastique"), (r"virgule", "Virgule"),
        (r"je lis deja", "Je lis déjà"), (r"mortelle adele", "Mortelle Adèle"), (r"le petit leonard", "Le Petit Léonard"),
        (r"l elephant junior", "L'Éléphant Junior")) +
    _mag("science", "children", "A2",
        (r"mon petit science vie histoire", "Mon petit Science&Vie Histoire"),
        (r"mon petit science vie", "Mon petit Science&Vie avec Nano"), (r"national geographic kids", "National Geographic Kids"),
        (r"cosinus", "Cosinus"), (r"arkeo", "Arkéo"), (r"diverto", "Diverto")) +
    _mag("science", "teenagers", "B1",
        (r"science vie junior", "Science&Vie Junior"), (r"science vie decouvertes", "Science&Vie Découvertes")) +
    _mag("teen", "teenagers", "B1",
        (r"le monde des ados", "Le Monde des Ados"), (r"sporteen", "Sporteen"), (r"so foot club", "So Foot Club"),
        (r"daphne s diary", "Daphne's Diary"), (r"geek junior", "Geek Junior"),
        (r"tout comprendre junior", "Tout Comprendre Junior"), (r"histoire junior", "Histoire Junior")) +
    [
    (r"bien dire initial", "Bien Dire Initial", "fle", "magazine", "general", "A2"),
    (r"bien dire", "Bien Dire", "fle", "magazine", "general", "B1"),
    (r"ecoute\b", "Écoute", "fle", "magazine", "general", "B1"),
    (r"le francais dans le monde", "Le français dans le monde", "fle", "magazine", "general", None),
    (r"le fle en jeux", "Le FLE en jeux", "fle", "exercises", "general", None),
    (r"fle au top|au top objectif", "FLE Au Top", "fle", "method", "general", None),
    (r"bonne nouvelle", "Bonne nouvelle !", "fle", "method", "general", None),
    (r"mission revisions|bonne journee|je pige enfin le fle|ecrire en fle|le francais en jouant", None, "fle", "method", "general", None),
    (r"grammaire en contexte|l orthographe en schemas|je pige enfin l orthographe|les nombres et les lettres|fle les homonymes|fle voyage au pays des verbes", None, "grammar", "grammar", "general", None),
    (r"les mots d aujourd hui", None, "grammar", "vocabulary", "general", None),
    (r"tef canada", "TEF Canada", "exams", "tef", "general", None),
    (r"abc tefaq", "ABC TEFAQ", "exams", "tef", "general", None),
    (r"tef livre", "TEF", "exams", "tef", "general", None),
    (r"mes p ?tites? questions", "Mes p'tites questions", "readers", "documentary", "children", "A2"),
    (r"mes p ?tits docs", "Mes p'tits docs", "readers", "documentary", "children", "A2"),
    (r"mes p ?tits pourquoi", "Mes p'tits pourquoi", "readers", "documentary", "children", "A2"),
    (r"mes annees pourquoi", "Mes années pourquoi", "readers", "documentary", "children", "A2"),
    (r"mes docs ", "Mes docs", "readers", "documentary", "children", "A2"),
    (r"(?:lili|max) (?:veut|est|part|a|et)\b", "Lili et Max", "readers", "graded", "children", "A1"),
    (r"voyage immersif|premier vol avec", "Voyage immersif", "readers", "graded", "general", "A1"),
    (r"arsene lupin", "Albums et romans", "readers", "story", "teenagers", "B1"),
    (r"matilda|la nuit mouvementee de rachel|silence je dors|le petit chaperon|le maitre est un dragon|mais que dit l escargot|philo fables|le panier|la tarte aux fees|la course de l escargot|dans la foret|sous le parapluie|d ou vient le miel|c est quoi",
     "Albums et romans", "readers", "story", "children", "A2"),
    (r"un bonhomme de neige|une lettre pour le pere noel|un ourson nomme teddy|l oie de noel|le pere noel et le loup|il faut sauver le magnifique|le noel de |p tit loup prepare noel|noel avec les lutins|panique chez les lutins|l as tu vu|les lutins de l armoire|lettres au pere noel|le noel des animaux|mystere au pole nord|l etoile de neige|la lune pour noel|la vraie belle histoire des sapins|la diligence de noel|roule buchette|le chateau du pere noel|un noel plein d etincelles|les apprentis du pere noel",
     "Contes de Noël", "readers", "story", "children", "A2"),
    ]
)
RULES = [(re.compile(p), *rest) for p, *rest in RULES]
CATEGORIES = ("magazines", "fle", "grammar", "readers", "exams")

def normalize_title(filename):
    title = re.sub(r"\.(pdf|epub)\s*$", "", filename, flags=re.I).replace("_", " ")
    title = re.sub(r"\s+", " ", title).strip()
    match = re.fullmatch(r"(.*?)\s*\(\s*(Mes [^)]*)\)", title, flags=re.I)
    return (match[1].strip(" -") or title) if match else title

def classify(record):
    title = normalize_title(record["filename"])
    key = fold(record["filename"].rsplit(".", 1)[0])
    for pattern, series, category, sub, audience, level in RULES:
        if (pattern.match(key) if category in ("magazines", "fle") and sub != "method" and series else pattern.search(key)):
            found = LEVEL.search(title)
            return {"title": title, "series": series or title, "category": category, "subcategory": sub,
                    "level": found[1] if found else level, "audience": audience}
    return None

def parse_size(text):
    match = re.fullmatch(r"([\d.,]+)\s*(B|KB|MB|GB)", text.strip(), flags=re.I)
    if not match:
        return None
    return int(float(match[1].replace(",", "")) * {"B": 1, "KB": 1024, "MB": 1024 ** 2, "GB": 1024 ** 3}[match[2].upper()])

def parse_date(text):
    try:
        return datetime.strptime(text.split(",")[0].strip(), "%d %B %Y").date().isoformat()
    except ValueError:
        return None

def detect_username(paths):
    counts = collections.Counter()
    for path in paths:
        counts.update(re.findall(r'href="https://t\.me/([A-Za-z0-9_]{5,32})"', path.read_text(encoding="utf-8")))
    return counts.most_common(1)[0][0] if counts else None

def entry_for(record, username):
    info = classify(record)
    if info is None:
        return None
    return {"id": f"sorbonne.{record['message_id']}", **info,
            "fileType": record["filename"].rsplit(".", 1)[-1].lower(),
            "sizeBytes": parse_size(record["size"]), "date": parse_date(record["date"]),
            "messageId": record["message_id"], "url": f"https://t.me/{username}/{record['message_id']}"}

def dedupe(entries):
    """Same series + same issue title (accent/case/punctuation-insensitive): keep the lowest messageId."""
    kept = {}
    for entry in sorted(entries, key=lambda e: e["messageId"]):
        kept.setdefault((entry["series"].lower(), HORS_SERIE.sub("hs", fold(entry["title"]))), entry)
    return sorted(kept.values(), key=lambda e: (CATEGORIES.index(e["category"]), fold(e["series"]), -e["messageId"]))

def merge(existing, new):
    by_id = {e["messageId"]: e for e in existing}
    by_id.update({e["messageId"]: e for e in new})
    return dedupe(by_id.values())

def build(paths, existing, username=None):
    username = username or detect_username(paths)
    if not username:
        raise SystemExit("No public channel username found in export; pass --username explicitly")
    records = scan(paths)
    new = [e for e in (entry_for(r, username) for r in records) if e]
    return username, len(records), merge(existing, new)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("exports", nargs="+", type=Path, help="messages*.html files or export directories")
    p.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    p.add_argument("--username", help="override detected channel username")
    args = p.parse_args()
    paths = [f for e in args.exports for f in (sorted(e.glob("messages*.html")) if e.is_dir() else [e])]
    existing = json.loads(args.output.read_text(encoding="utf-8"))["entries"] if args.output.exists() else []
    username, scanned, entries = build(paths, existing, args.username)
    args.output.write_text(json.dumps({"schemaVersion": 1, "channel": username, "entries": entries},
                                      ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(f"channel @{username}: {len(entries)} entries kept, {scanned} attachments scanned")
    for category, count in collections.Counter(e["category"] for e in entries).items():
        print(f"  {category}: {count}")

if __name__ == "__main__":
    main()
