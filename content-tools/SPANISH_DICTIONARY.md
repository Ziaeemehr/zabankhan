# Spanish offline dictionary

## Build and validate

Run from the app repository root with Python 3.12. The default dump is
`~/git/zabankhan-dict-src/kaikki.org-dictionary-Spanish.jsonl.gz`. The builder ranks
25,000 single-word spellings by default and adds linked idioms and phrases.
It uses Spanish wordfreq estimates when available and unique Spanish example
token counts otherwise. Use `--frequency-proxy` to reproduce the proxy ranking.

```sh
python3.12 -m venv content-tools/out/es/venv
ES_PY=content-tools/out/es/venv/bin/python
"$ES_PY" -m pip install wordfreq==3.1.1
gzip -t "$HOME/git/zabankhan-dict-src/kaikki.org-dictionary-Spanish.jsonl.gz"
"$ES_PY" content-tools/build_es_dictionary.py
"$ES_PY" -m unittest discover -s content-tools -p 'test_*.py'
"$ES_PY" content-tools/build_es_dictionary.py --lookup casa casas agua profesora fue hablé dímelo levantarse niño año ano ser estar por para vino como guapísimo buen gran
PYTHONDONTWRITEBYTECODE=1 "$ES_PY" "$HOME/git/zd-wt-spanish/tools/validate.py" \
  --pack content-tools/out/es/v2 --lang es --kind v2
```

The importer uses `content-tools/out/es/v2/`. The report records build totals
and missing core lookups. The app folds accents and ñ into shard prefixes and
retains the original headword spellings. Unavailable conjugation cells are empty.
Present-perfect forms use the standard present of *haber* plus the attested
participle. Redirects can carry multiple lemma targets.

## Persian fill, judge and overlay

The work database is `content-tools/out/es/es_work.sqlite`. Fill and judge
use `gpt-6-luna` with low effort. The fill includes expressions by default.
Add `--dry-run` to either command for eligible counts. Rerun a shard to resume.

```sh
ES_PY=content-tools/out/es/venv/bin/python
ES_DB=content-tools/out/es/es_work.sqlite

for i in 0 1 2 3; do
  "$ES_PY" content-tools/select_en_persian.py --lang es --db "$ES_DB" --shard "$i/4" --batch 30 || break
done

for i in 0 1 2 3; do
  "$ES_PY" content-tools/judge_en_persian.py --lang es --db "$ES_DB" --all --shard "$i/4" || break
done

"$ES_PY" content-tools/build_es_dictionary.py --with-persian
```

Overlay copies passed Persian senses whose word, POS, position and English
gloss still match the pack. Keep the pack and work database paired while filling.

## Sources and licences

- The pack adapts the Spanish entries, glosses, forms, examples and English example translations from English Wiktionary via Kaikki. Credit English Wiktionary contributors with a link to the Spanish section of the entry and preserve CC BY-SA 4.0 attribution and share-alike terms on redistribution. [Kaikki Spanish](https://kaikki.org/dictionary/Spanish/) · [English Wiktionary](https://en.wiktionary.org/) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
- Optional wordfreq 3.1.1 supplies frequency estimates. Its code is Apache-2.0 and its frequency data is CC BY-SA 4.0. [wordfreq licensing](https://github.com/rspeer/wordfreq#licensing)
- Credit future Persian translations as machine-assisted.
