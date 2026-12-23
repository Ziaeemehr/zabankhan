# German offline dictionary

## Build and verify

Run from the app repository root with Python 3.12:

```sh
python3.12 -m venv content-tools/out/de/venv
DE_PY=content-tools/out/de/venv/bin/python
"$DE_PY" -m pip install wordfreq==3.1.1
"$DE_PY" content-tools/build_de_dictionary.py
"$DE_PY" -m unittest discover -s content-tools -p 'test_*.py'
"$DE_PY" content-tools/build_de_dictionary.py --lookup Haus Häuser ging aufgestanden anzurufen besser den Straße Strasse Mädchen schönen Äpfel isst
PYTHONDONTWRITEBYTECODE=1 "$DE_PY" "$HOME/git/zd-wt-german/tools/validate.py" \
  --pack content-tools/out/de/v2 --lang de --kind v2
```

If the install is unavailable, the build automatically uses counts from unique German example texts in the dump. Reproduce the offline ranking explicitly with `"$DE_PY" content-tools/build_de_dictionary.py --frequency-proxy`. The ranker transfers the strongest surface-form frequency to its attested lemmas and preserves case-sensitive headwords. It reserves places for function-word entries, core verbs and diagnostics, and every resolvable draft token. The 10,000 budget counts distinct single-word spellings. Multiple POS and linked expressions can add entry rows. If required words exceed a custom `--limit`, required words take precedence.

Outputs are gitignored under `content-tools/out/de/`. The `v2/` directory is ready for the shard importer, `de_work.sqlite` is the Persian work database, and `report.json` records build totals and unresolved draft tokens. Some draft tokens are names or deliberately incorrect examples. Some have no eligible sense or form in this dump. Missing forms, examples, and translations stay empty.

## Persian fill and judge

Run the fill from a Codex CLI environment that can reach the model. `--lang de` defaults to all German entries, including expressions. The commands below run four zero-based shards over one WAL database. Each fill prompt uses the exact German word, available noun article, POS, full English gloss, and any Wiktionary Persian candidates. The judge sees the same context and the proposed Persian. Both use `gpt-6-luna` with low effort.

```sh
DE_PY=content-tools/out/de/venv/bin/python
DE_DB=content-tools/out/de/de_work.sqlite

# Count todo rows without invoking a model.
for i in 0 1 2 3; do
  "$DE_PY" content-tools/select_en_persian.py --lang de --db "$DE_DB" --shard "$i/4" --dry-run
done

# Fill. Rerun the same shard to resume. Use --status uncertain for a second pass.
for i in 0 1 2 3; do
  "$DE_PY" content-tools/select_en_persian.py --lang de --db "$DE_DB" --shard "$i/4" --batch 30 || break
done

# Optional sample review. Counts up to 500 passed Luna senses.
"$DE_PY" content-tools/judge_en_persian.py --lang de --db "$DE_DB" --n 500 --seed 7

# Full review of passed Luna rows. Flags failures as uncertain and resumes from per-shard JSONL.
for i in 0 1 2 3; do
  "$DE_PY" content-tools/judge_en_persian.py --lang de --db "$DE_DB" --all --shard "$i/4" || break
done

# Overlay passing senses onto the existing pack and re-split it as needed.
"$DE_PY" content-tools/build_de_dictionary.py --with-persian
PYTHONDONTWRITEBYTECODE=1 "$DE_PY" "$HOME/git/zd-wt-german/tools/validate.py" \
  --pack content-tools/out/de/v2 --lang de --kind v2
```

Add `--dry-run` to a judge command for its eligible count. Keep the pack and its working database paired while workers run. Rebuilds keep status and translations when the same case-sensitive word, POS, sense position and gloss are present. The overlay checks those fields and leaves uncertain or unmatched translations blank. The build report describes the source build before any Persian overlay.

## Sources and licences

- The German Kaikki JSONL dump is English Wiktionary content with English glosses. The build reads the gzip as JSON data and adapts it by filtering, ranking, truncating, and repacking. Attribute English Wiktionary contributors through the German section of each entry and preserve CC BY-SA 4.0 attribution and share-alike terms on redistribution. [Kaikki German](https://kaikki.org/dictionary/German/) · [English Wiktionary](https://en.wiktionary.org/) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
- The local dump defaults to `~/git/zabankhan-dict-src/kaikki.org-dictionary-German.jsonl.gz`. The local grammar drafts at `~/git/zl-wt-german/drafts/de/grammar` supply vocabulary priority. No draft prose or examples are copied into the dictionary.
- When installed, wordfreq 3.1.1 provides German frequency estimates. Its code is Apache-2.0 and its frequency data is CC BY-SA 4.0. The pack carries derived frequency bands. [wordfreq licensing](https://github.com/rspeer/wordfreq#licensing)
- The pack uses examples and English example translations from the same Wiktionary dump. Future Persian model output is machine-assisted and should be credited as such. Persian Wiktionary candidates, if present, remain in the work DB until reviewed or selected.

## Format and integration

Entries use the French positional v2 layout with an empty monolingual slot at index 11 and the existing antonym slot at sense index 5. The builder retains noun gender and the source spelling of each headword and form. The app's shard lookup folds umlauts and maps `ß` to `_` in the ASCII prefix. The lookup text still retains `ß`, so the builder adds explicit `ss` aliases and `ae/oe/ue` aliases for attested spellings. The redirect targets are IDs and carry their own case-sensitive word/POS. Each shard is below 999,999 bytes.

Forms use v2 string lists. Nouns use `genitive` and `plural`. Verbs include `third_person`, `past`, `past_participle`, `present_participle`, `auxiliary`, `infinitive`, `zu_infinitive`, and `separable` when attested or inferable from source forms. German conjugations use six-person arrays for available tenses, with empty cells for unattested slots, including separate subordinate arrays where the source provides them. All attested alternatives retained as redirects remain available even when a conjugation cell shows one form.

- **Dictionary repo.** `tools/import_en.py`, `tools/publish.py`, `tools/validate.py` and `tools/add_en_reverse.py` accept `--lang de`; see `docs/german-pack.md` there.
- **App.** `Languages.GERMAN.ownDictionaryAvailable` is on. The app downloads `de/v2/` from the published dictionary site, prefers exact German case, and shows German tense, person and form labels. Multi-gender entries store codes such as `m/f`.
