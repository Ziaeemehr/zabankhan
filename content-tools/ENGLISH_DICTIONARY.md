# English dictionary build (en/v2 and en/learner/v1)

Run (needs wordfreq; first run streams the 3.4 GB kaikki dump, about 7 min, cached in `out/en/src/kaikki-slim.jsonl`):

    /private/tmp/claude-501/s/294583084924/scratchpad/venv/bin/python content-tools/build_en_dictionary.py --limit 30000
    python3 -m unittest content-tools/test_build_en_dictionary.py   # run inside content-tools

Flags: `--limit N` lemmas by wordfreq rank, `--max-expr N` expressions per lemma (default 8), `--reextract`, `--out DIR`.
Inputs in `out/en/src/`: `cmudict.dict` (github cmusphinx/cmudict), `oewn.xml.gz` (en-word.net english-wordnet-2024). Persian: `data/en-fa-wiktionary.json`, shirin `dictionary.jsonl` (path constant `SHIRIN`).
Output (gitignored `out/`): `out/en/v2/`, `out/en/learner/v1/`, `en_work.sqlite`, `needs_examples.jsonl`, `report.txt`.

## Formats
- `v2`: same as fr/v2 (shards, redirects `[entry_id, label_idx]`, `targets`, `form_labels`, `split`). Wire entry `[id,word,pos,freq,ipa,"","",senses,forms,expressions,[],family,ipa_uk]`; sense `[en,fa,tags,synonyms,examples,antonyms]`; example `[text,"",""]`. The last two entry slots and the sense antonym slot are English additions (index `ext`); existing readers ignore trailing items. `forms` is an object (plural, past, past_participle, present_participle, third_person, comparative, superlative). Form labels: past, pp, ppr, 3s, pl, comp, sup, alt (alternative spelling), form.
- `learner/v1`: objects `{word,pos,ipa,uk,freq,senses[{d,ex,reg,syn,ant}],more,phrases,family,forms}`; shard also carries `redirects {form: [[lemma,pos]]}`.
- Both packs carry every entry; `en` (v2) is the full Wiktionary gloss, `d` (learner) a shortened English definition (cut at `;`, at most about 18 words).
- Expressions (phrasal verbs, idioms) are own entries (pos `phrasal verb`, `phrase`, ...) linked from the lemma's `expressions`.
- Every synonym, antonym, family and expression target is a headword or redirect in the pack (unresolved ones are dropped at build time), so tapping always resolves.

## Sources and provenance
Per-sense relation and example source (`kaikki` or `oewn`) are in the sqlite `sense.rel_source` and `example.source`; IPA source in `entry.ipa_source` (`kaikki` or `cmudict`). OEWN synsets are mapped to senses by order (k-th synset to k-th sense), only where kaikki has nothing. Examples are never invented; senses without one are listed in `needs_examples.jsonl` for a later Tatoeba/LLM step.

## Persian stage (resumable, for the later LLM step)
- `sense_fa(word,pos,sense,gloss,fa,source,status)`: `passed` with source `wiktionary` when a fa-ira translation names the same sense; others `todo`. Rebuilds keep rows the LLM stage marked `passed` (same gloss).
- `fa_cand(word,pos,source,fa,sense_hint)`: per word candidates, `wiktionary` (with sense hint) and `shirin` (noisy, no POS, up to 10). The LLM picks per sense from these and writes `sense_fa`; the next export puts `fa` of passed rows into the pack. shirin has no license; keep candidates out of shipped packs until picked.

## Known limits
Simple English Wiktionary not used. ARPAbet to IPA stress placement is approximate. Wiktionary fa-ira covers only a few thousand words.
