# Russian offline dictionary

## Build and validate

Run from the app repository root with Python 3.12 and wordfreq 3.1.1. The
default dump is `~/git/zabankhan-dict-src/kaikki.org-dictionary-Russian.jsonl.gz`.

```sh
python3.12 -m venv content-tools/out/ru/venv
RU_PY=content-tools/out/ru/venv/bin/python
"$RU_PY" -m pip install wordfreq==3.1.1
"$RU_PY" content-tools/build_ru_dictionary.py
"$RU_PY" -m unittest discover -s content-tools -p 'test_*.py'
"$RU_PY" content-tools/build_ru_dictionary.py --lookup стол столами читаю шел люди лучше всё из-за
PYTHONDONTWRITEBYTECODE=1 "$RU_PY" "$HOME/git/zd-wt-russian/tools/validate.py" \
  --pack content-tools/out/ru/v2 --lang ru --kind v2
```

## Selection

The builder takes 25,000 single-word lemmas and adds linked idioms and phrases.
A lemma's rank is the wordfreq frequency summed over all of its own forms. A form
shared by several lemmas counts once: for the lemma spelled like it, otherwise for
the one whose unshared forms are most frequent. Hyphenated words are not in the
wordfreq list, so their frequency is estimated from the parts. Each homograph keeps
at most 8 senses.

## Spelling and forms

Headwords and redirect keys carry no stress marks and keep ё. Lookup folds ё to е
and keeps й. Shard file names are ASCII: `shard_key` in `build_de_dictionary.py`
maps each Cyrillic letter to one Latin letter, as the app and the dictionary
repository do. Form cells keep the stress mark (monosyllables have none).

- Nouns: six cases as `[singular, plural]`, plus `animacy` or `indeclinable`.
- Adjectives and adjective-like pronouns: `[masculine, neuter, feminine, plural]`,
  plus `short_forms`, `comparative`, `superlative`.
- Numerals and personal pronouns: `[form]`. The personal pronoun paradigms are
  written in the builder, because Wiktionary repeats one shared table on each page.
- Verbs: `aspect`, `aspect_partner`, `present`, `future`, `past` (он, она, оно,
  они), `imperative`, `gerund`, `participles`.

Participles and gerunds redirect to the verb, including the participle's own
declension. Dated and pre-reform spellings are ignored. Predicatives such as
можно are stored as adverbs.

## Persian fill, judge and overlay

The work database is `content-tools/out/ru/ru_work.sqlite`. Add `--dry-run` for
eligible counts. Rerun a shard to resume.

```sh
RU_DB=content-tools/out/ru/ru_work.sqlite
for i in 0 1 2 3; do
  "$RU_PY" content-tools/select_en_persian.py --lang ru --db "$RU_DB" --shard "$i/4" --batch 150 || break
done
for i in 0 1 2 3; do
  "$RU_PY" content-tools/judge_en_persian.py --lang ru --db "$RU_DB" --all --shard "$i/4" || break
done
"$RU_PY" content-tools/build_ru_dictionary.py --with-persian
```

Core meanings that the model leaves unsure go in `content-tools/data/ru-fa-manual.tsv`
(word, POS, English gloss, Persian; tab-separated). Keep the pack and the work
database paired while filling.

## Sources and licences

- The pack adapts the Russian entries, glosses, forms and examples from English Wiktionary via Kaikki. Credit English Wiktionary contributors with a link to the Russian section of the entry and preserve CC BY-SA 4.0 attribution and share-alike terms on redistribution. [Kaikki Russian](https://kaikki.org/dictionary/Russian/) · [English Wiktionary](https://en.wiktionary.org/) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
- wordfreq 3.1.1 supplies frequency estimates. Its code is Apache-2.0 and its frequency data is CC BY-SA 4.0. [wordfreq licensing](https://github.com/rspeer/wordfreq#licensing)
- Credit future Persian translations as machine-assisted.
