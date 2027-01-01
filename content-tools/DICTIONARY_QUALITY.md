# Improving a published dictionary pack

`improve_pack.py` improves the Persian side of a finished v2 pack: it reviews the most frequent entries,
fills empty Persian senses, and gives each frequent entry one translated example. Pronunciation is not covered.

## Steps

1. Download the Tatoeba sentences of the language: `https://downloads.tatoeba.org/exports/per_language/<iso3>/<iso3>_sentences_detailed.tsv.bz2`.
2. `review PACK --work DIR --tatoeba FILE.bz2`: the model sees each of the top 5,000 entries whole. It reports
   problems, picks one example and translates it. Resumable.
3. `fill PACK --work DIR`: translates empty Persian senses, then checks them in a second pass. Resumable.
4. Read the reported problems and write a decisions file. The format is in the docstring of `collect`.
   Ignore most `junk_sense` reports, and expect the second pass of `fill` to reject many good answers.
5. `collect` writes `data/<lang>-quality.jsonl`, and `apply` changes the pack. Then run `add_en_reverse.py`
   and `validate.py` from the dictionary repository.
6. Read 200 random entries. Publish only when at most 2% have a serious error.

Run `collect` only on the pack that was reviewed. After `apply` the senses are renumbered, so the same decisions
would hit other senses. `apply` finds senses by their English gloss, so its fixes file also works on a rebuilt pack.

Tatoeba sentences are CC BY 2.0 FR. Publish `tatoeba_credits.tsv` with the pack and name it in the pack's document.

## Results, December 2026

| Language | Senses with Persian, before | After | Translated examples |
|---|---|---|---|
| Spanish | 94.7% | 98.1% | 3,790 |
| German | 95.9% | 98.4% | 3,972 |
| Italian | 97.9% | 98.9% | 3,692 |
| Russian | 96.9% | 98.3% | 4,333 |

## Growing the packs to 40,000 headwords, January 2027

The published es, de, it and ru packs are built with `--limit 40000`; the builders still default to 25,000.
Copy the newest work database into the output folder first: a rebuild keeps every Persian sense that already passed.
The databases of this build are in `out/grow40/<lang>/<lang>_work.sqlite` (not in git).

1. `build_<lang>_dictionary.py --limit 40000 --out DIR`, then `select_en_persian.py`, `judge_en_persian.py --all`,
   `select_en_persian.py --status uncertain` and the judge once more.
2. `build_<lang>_dictionary.py --out DIR --with-persian`, then `improve_pack.py apply` with `data/<lang>-quality.jsonl`.
   Never run `--with-persian` on a pack that was already changed by `apply`: its senses have moved and meanings get lost.
   Build from the dump again first.
3. `improve_pack.py fill`, and add the accepted meanings to `data/<lang>-quality.jsonl`.
4. Import, reverse index, validate. The importer drops `tatoeba_credits.tsv` and its note in `index.json`: put both back.

| Language | Entries | Senses with Persian |
|---|---|---|
| Spanish | 50,505 | 98.6% |
| German | 44,164 | 98.9% |
| Italian | 48,080 | 99.0% |
| Russian | 42,398 | 98.4% |
