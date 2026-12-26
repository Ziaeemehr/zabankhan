# Italian offline dictionary

## Build and validate

Run from the app repository root with Python 3.12. The default dump is
`~/git/zabankhan-dict-src/kaikki.org-dictionary-Italian.jsonl.gz`. The builder ranks
25,000 single-word spellings by default and adds linked idioms and phrases.
It uses Italian wordfreq estimates when available and unique Italian example
token counts otherwise. Use `--frequency-proxy` to reproduce the proxy ranking.

```sh
python3.12 -m venv content-tools/out/it/venv
IT_PY=content-tools/out/it/venv/bin/python
"$IT_PY" -m pip install wordfreq==3.1.1
gzip -t "$HOME/git/zabankhan-dict-src/kaikki.org-dictionary-Italian.jsonl.gz"
"$IT_PY" content-tools/build_it_dictionary.py
"$IT_PY" -m unittest discover -s content-tools -p 'test_*.py'
"$IT_PY" content-tools/build_it_dictionary.py --lookup casa acqua amico parlo è ha dell'acqua città perché dimmelo alzarsi bello essere stare
PYTHONDONTWRITEBYTECODE=1 "$IT_PY" "$HOME/git/zd-wt-italian/tools/validate.py" \
  --pack content-tools/out/it/v2 --lang it --kind v2
```

The importer uses `content-tools/out/it/v2/`. The report records build totals
and missing core lookups. The app folds accents into shard prefixes and retains the original headword
spellings. Unavailable conjugation cells are empty. The app strips elided
articles and prepositions (*l'acqua*, *dell'amico*) before a lookup, so the pack
has no elided redirects; `lookups()` in the builder does the same. Clitic forms
such as *dimmelo* redirect to the verb. Redirects can carry multiple lemma targets.

## Persian fill, judge and overlay

The work database is `content-tools/out/it/it_work.sqlite`. Fill and judge
use `gpt-6-luna` with low effort. The fill includes expressions by default.
Add `--dry-run` to either command for eligible counts. Rerun a shard to resume.

```sh
IT_PY=content-tools/out/it/venv/bin/python
IT_DB=content-tools/out/it/it_work.sqlite

for i in 0 1 2 3; do
  "$IT_PY" content-tools/select_en_persian.py --lang it --db "$IT_DB" --shard "$i/4" --batch 150 || break
done

for i in 0 1 2 3; do
  "$IT_PY" content-tools/judge_en_persian.py --lang it --db "$IT_DB" --all --shard "$i/4" || break
done

"$IT_PY" content-tools/build_it_dictionary.py --with-persian
```

Core meanings that the model leaves unsure go in `content-tools/data/it-fa-manual.tsv`
(word, POS, English gloss, Persian; tab-separated).

Overlay copies passed Persian senses whose word, POS, position and English
gloss still match the pack. Keep the pack and work database paired while filling.

## Sources and licences

- The pack adapts the Italian entries, glosses, forms, examples and English example translations from English Wiktionary via Kaikki. Credit English Wiktionary contributors with a link to the Italian section of the entry and preserve CC BY-SA 4.0 attribution and share-alike terms on redistribution. [Kaikki Italian](https://kaikki.org/dictionary/Italian/) · [English Wiktionary](https://en.wiktionary.org/) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
- Optional wordfreq 3.1.1 supplies frequency estimates. Its code is Apache-2.0 and its frequency data is CC BY-SA 4.0. [wordfreq licensing](https://github.com/rspeer/wordfreq#licensing)
- Credit future Persian translations as machine-assisted.
