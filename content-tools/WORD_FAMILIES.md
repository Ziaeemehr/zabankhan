# French family supplements

`complete_word_families.py` supplements existing v2 word families using an explicit
lemma/POS allowlist, checked against `derived` records in the French Wiktionary
JSONL dump. It adds only direct bidirectional links, not an unrestricted transitive
closure or same-spelling/POS guesses. Every target must exist in the dictionary.
The report cites the source page for each new edge. No model calls are needed.

```sh
python3 content-tools/complete_word_families.py PACK DATABASE FRENCH.jsonl.gz NEW_OUTPUT
```

The output contains a staged pack, matching SQLite family fields, changes.tsv and
report.json. Existing Persian translations are preserved in each input format.
Existing JSON families are authoritative when reconciling the two input formats.
The report separates new supplement links from pre-existing database drift.
The tool checks all staged SQLite family fields against the staged JSON entries.

Source: French Wiktionary, CC BY-SA 4.0. Supplements are in
`data/fr-family-supplements.json`. The dictionary resolver also loads the matching checked-in supplement at
`zabankhan-dict/tools/data/fr-family-supplements.json` during Démonette rebuilds
and shard-family refreshes. Keep the two supplement copies aligned when editing
the allowlist.

## Improve sparse families across the pack

Add `--english-dump FRENCH_FROM_ENGLISH_WIKTIONARY.jsonl.gz` to the staging
command to discover additional links. Use the Kaikki French-language extract
from English Wiktionary for this input and the French Wiktionary extract for
`FRENCH.jsonl.gz`.

Automatic links require a direct French Wiktionary derived term and a matching
French affix analysis on the English Wiktionary target page. The base must have
a single dictionary POS and the analysis must identify a single target POS.
The script skips inflection-only evidence, excludes flagged pairs, and keeps
each new relation bidirectional within the existing per-POS budget. It fills
empty families before one-relative families, prioritizing sparse verbs and
higher-frequency pairs within each pass. Reviewed supplements keep precedence.

The staged report includes source pages from both Wiktionaries for automatic
links and before/after counts by POS. The buckets are zero, one, and two or more
relatives, excluding the headword itself. Both Wiktionaries are CC BY-SA 4.0.
Reapply this stage after regenerating the upstream pack to reproduce the
automatic additions. The staging command does not publish the pack.

A second pass fills remaining sparse verb families using explicit French
prefix or suffix templates from English Wiktionary. It requires the affix and
base to reproduce the target's spelling exactly, with or without a hyphen.
This pass excludes surface analyses and records its single-source evidence
as `exact-affix` in the report. The two-source links take precedence.

The final pass uses productive French verb patterns. For example, replacing
`-er` with `-age`, `-ement` or `-ation` proposes action nouns, and replacing
`-ir` with `-issement` or `-issable` proposes nouns or adjectives. The pass also
checks prefixed verbs such as `re-`, `dé-` and `sur-`. A rule match is retained
only when both headwords have a unique POS in the pack and French Wiktionary
lists the candidate under the source verb's derived terms. The report records
the pattern and the source page on links marked `verb-rule`.

After filling empty and one-relative families, the script makes another pass
with a threshold of two relatives. A family that has reached two relatives
can gain a third attested relative, and the reciprocal link also benefits
the other headword. The pass considers stronger evidence first and retains
the same exclusions and per-POS limits. Counts exclude the headword.

## Derivative types

The final pass considers a new link when it gives either headword a relative
with a POS absent from its family. It applies even to families that already
have three or more relatives. Existing two-source, exact-affix and verb-rule
evidence takes precedence over the new suffix patterns.

The new patterns cover verb to noun/adjective, adjective to noun/adverb/verb,
and noun to adjective/verb, including spelling changes such as
`-if → -ivement` and `-eux → -eusement`. A spelling match is a candidate.
To add the link, the French Wiktionary source must list the derivative, and
both headwords must exist in the pack with an unambiguous POS. Links with this
evidence are labeled `diverse-rule` and record their pattern and source page.

## Richer families

Add `--rich-families` alongside `--english-dump` to fill remaining family
slots after the coverage and diversity passes. This pass considers all
remaining supported candidates, including extra relatives in a POS already
represented in the family. It prioritizes stronger evidence and then more
frequent headwords within each evidence group. Both directions must fit
the same exclusions and eight-relatives-per-POS limit.

## Build, compare and verify all modes

Run from the application repository root with Python 3.10 or later. Each
invocation makes a fresh output directory and uses the dictionary inputs
read-only. Adjust the four input paths for a different source snapshot.

```bash
bash content-tools/verify_word_families.sh
```

The command runs the family regression tests, then stages the reviewed-only,
coverage and rich modes. It checks every staged entry against SQLite, compares
non-family JSON fields against the input, verifies bidirectional links and
POS limits, and confirms that each later mode preserves all preceding
additions. It prints the output directory containing all three reports.

## Review two-hop candidates

After the verification command, point this audit at the original SQLite file
and the generated `rich` directory. The output is a review report.

```bash
python3 content-tools/audit_two_hop_families.py \
  ../zabankhan-dict/dist/fr-v2.sqlite \
  content-tools/out/family-verification.EXAMPLE/rich \
  ../zabankhan-dict-src/frwiktionary-fr.jsonl.gz \
  content-tools/out/family-two-hop-review.json
```

A path starts with reciprocal membership already present in the baseline pack.
The second edge must have a staging citation or a direct French Wiktionary
derived-term citation for an existing reciprocal edge. The report preserves
the provenance of each leg and marks missing first-leg citations. It rejects
excluded pairs across either leg or the resulting pair, skips highly
connected pivots, and proposes only a POS absent from the source family.
Candidates with two citations sort first, then by corpus frequency. Review both legs for meaning
and homographs before accepting a link. The audit never writes either database.

## Test a staged pack on Android

For a preview APK, supply a local Gradle asset root containing the staged
bilingual pack at `dictionary-preview/<language>/v2/`. For example, from
the repository root with JDK 17:

```bash
preview_root=$(mktemp -d)
mkdir -p "$preview_root/dictionary-preview/fr"
cp -R content-tools/out/family-two-hop-sample-review-2026-12-18/pilot/pack \
  "$preview_root/dictionary-preview/fr/v2"
./gradlew :composeApp:assemblePlayDebug \
  "-PzabankhanDictionaryPreviewAssets=$preview_root"
```

Install the Play Debug APK (`com.ziaee.zabankhan.debug`) on `fr_test`.
Look up `simplifier` or `moisi` and check for `simplement` or `moisissure`
in Word Family. The app reads the preview through the ordinary bilingual
dictionary cache. Release builds do not package or read these preview assets.
For a release integration after approval, use the reviewed two-hop pairs and
their evidence in `data/fr-two-hop-debug-pilot.json` as the data input, keeping the preview APK
separate from the production dictionary publication.

## Stage the approved preview for the next release

The Android debug test approved the 29 individually reviewed pairs in
`data/fr-two-hop-debug-pilot.json`. Build the release candidate with the same
rich enrichment, followed by that manifest:

```bash
python3 content-tools/complete_word_families.py \
  ../zabankhan-dict/fr/v2 ../zabankhan-dict/dist/fr-v2.sqlite \
  ../zabankhan-dict-src/frwiktionary-fr.jsonl.gz content-tools/out/family-next-release \
  --english-dump ../zabankhan-dict-src/kaikki.org-dictionary-French.jsonl.gz \
  --rich-families --approved-two-hop content-tools/data/fr-two-hop-debug-pilot.json
```

Staging stops if an approved route is missing, loses a reciprocal leg, or
conflicts with an exclusion or the per-POS budget. The report retains the
pivot and both citations under `reviewed-two-hop`. Publish the staged
`pack/` and matching SQLite together in the next dictionary release.
