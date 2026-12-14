# English offline dictionary: findings and how to resume

Status: researched, NOT built. Work postponed by owner (2026-12-14). Part of `docs/ENGLISH-LANGUAGE-PLAN.md` phase 2.

## Decisions
- Two packs, same format and builders as French: `en/learner` (English to Persian meanings, plus English definitions) and `en/monolingual` (English to English). Downloaded per language, never bundled in the APK.
- Persian meanings are generated with **Codex Luna** (`scripts/codex-run.sh`, owner's choice for translations; Luna is not used for code). Local Gemma is the fallback.
- English definitions come from the English Wiktionary entry itself (CC BY-SA); the model only shortens them.
- The app is free and open source, so non-commercial (NC) licenses are acceptable, but NC-SA forces the pack to be NC-SA too. Do not add ads, paid tiers or donations without rechecking.
- Word families: add as for French (direct `derived`/`related` links from Wiktionary, allowlist), see `content-tools/WORD_FAMILIES.md`.

## Source findings
- English Wiktionary via kaikki (`https://kaikki.org/dictionary/English/kaikki.org-dictionary-English.jsonl`, 3.4 GB, 1.5M entries): Persian translations use language code **`fa-ira`** (not `fa`). Only 1,842 single words / 3,441 pairs have Persian (no `give`, `tree`, `manage`; common words keep translations on subpages that kaikki omits). Good quality, tiny coverage. Extracted to `content-tools/data/en-fa-wiktionary.json` (word -> [{fa, sense, pos}]). `extract_fa_translations.py` now accepts `fa-ira`. TODO: check whether the French pack lost `fa-ira` translations the same way.
- `shirin-manzari/english-persian-dictionary-dataset` (880k rows, 308k headwords, `dictionary.jsonl` 90 MB, fields english/pos/sense_order/persian): big coverage but noisy (give -> گریه, tree -> شجر / قالب کفش), 99% rows have no POS, senses not tied to English glosses. The repo has NO license; upstreams are mixed (VahidN and semnan: Apache-2.0 for code, provenance of data unverified; hkhojasteh: GPL-3.0; wiktionary-dsl: none; MHM: none). Do NOT ship or bundle it. Use only as a hidden candidate list for the model, owner accepts the residual risk only if confirmed again.
- Rejected: Aryanpour TEI (copyrighted, no license), ELEXIS Persian-English (wrong direction, ~10.6k entries, NC-SA), FarsNet (no download license). PanLex: license contradictory (site CC BY-NC-SA, download README CC0), pairs are unsensed; not tested.

## Next steps (resume here)
1. Generalize `content-tools` scripts with `--lang` (French is hardcoded: Lexique, `fr/learner` paths, `le/la` articles, Wiktionnaire inputs). Frequency list for English: wordfreq or SUBTLEX-US.
2. Build pilot of 500 top-frequency words. Compare three methods against the 1,842 Wiktionary Persian pairs as ground truth:
   1. Luna alone, 2. Luna + Wiktionary hints, 3. Luna + candidates from the shirin dataset.
   Also run the existing automatic judges (back-translation, Gemma check). Keep Codex effort low and outputs short.
3. Pick the method, then scale: top 5-10k words first (learner pack), later 30-50k.
4. Package as `en/learner/v1` and `en/monolingual/v1` shards in `zabankhan-dict`, set `ENGLISH.ownDictionaryAvailable = true`, `learnerPackId = "en/learner"`, `monolingualPackId = "en/monolingual"`, credit Wiktionary (CC BY-SA) in the app.
5. English lexicon for `LemmaLexicon`/`ComprehensionAnalyzer` (lemmas, phrasal verbs, idioms) from kaikki forms.

Existing pipeline files: `content-tools/build_dictionary.py`, `gen_persian_meanings.py`, `improve_persian_pack.py`, `check_meanings.py`, `gen_fr_learner.py`, `merge_french_definitions.py`.
