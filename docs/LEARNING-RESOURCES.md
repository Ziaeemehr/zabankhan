# Resource discovery notes

This file contains operational details for the resource discovery tool and draft catalog only. It is not a separate product plan or roadmap. The single source of truth for Learning scope, all three paths, phase order, status and acceptance gates is the [Learning Tab plan](LEARNING-TAB-PLAN.md).

The initial implementation is an offline maintainer tool, not a runtime Telegram client.

Run `python3 tools/learning/scan_resources.py /path/to/export --output /tmp/resources-private.json`.
Keep raw exports and private discovery output outside Git. Message IDs deduplicate overlapping exports, not different posts containing the same issue. Issue normalization is a later step.

Public catalog entries require stable IDs, target language, type, series title, estimated CEFR levels, locale-keyed descriptions, provenance, an HTTPS URL and approved review status. The `rights` field is optional. Files, raw exports and covers are never hosted or bundled.

Initial candidates are draft metadata only; do not ship until source, level, localization and applicable QA reviews are complete. Runtime browser, import integration and Android/iOS verification remain pending.

## Version 1 draft catalog

The offline catalog is a JSON object with `schemaVersion: 1` and an `entries` array. Each entry carries a stable `id`, target `language`, `type`, `audience`, `illustrated` flag, `series`, estimated CEFR `levels`, locale-keyed `descriptions`, `provenance`, `rights`, `generation` and `status`. Persian descriptions are required. Optional instructional locales use the same entry ID. The runtime reads this metadata from local JSON.

Validate against the draft fixtures with:

```sh
python3 -m unittest discover -s tools/learning -v
python3 tools/learning/validate_catalog.py tools/learning/fixtures/resource-catalog.draft.json
```

Use `--release` on a proposed public catalog. Every entry must be approved and carry an official HTTPS URL and owner approval for its current content hash. LLM-assisted descriptions also need passing blind, adversarial and pedagogical review records from three distinct reviewers. Compute the digest with `content_hash(entry)` from the validator. It hashes sorted, compact UTF-8 JSON of all entry fields except the status and review records.

The fixtures contain draft candidates for illustrated children's and teen magazines. Rights, Persian descriptions and CEFR estimates still need review. The fixtures live under `tools/learning` and stay outside application resources. Three additional source records were checked on 2026-11-27:

- [Je lis déjà !](https://www.fleuruspresse.com/titre/je-lis-deja): the Fleurus Presse page heading gives ages 6–10 and lists novels, comics and word games.
- [Mille et une histoires](https://www.fleuruspresse.com/titre/mille-et-une-histoires): the main heading gives ages 3–8 and lists illustrated traditional tales, comics, art and an audio app. The page SEO says 3–5 and image alt text says 1–5; the main heading is preferred and the conflict is retained in the fixture.
- [Science & Vie Découvertes](https://www.kiosquemag.com/titres/science-vie-decouvertes/offres): the official Reworld Media shop FAQ gives ages 7–10 and describes animals, space, the planet, the human body and comics. SEO says 7–12; the FAQ is preferred and the conflict is retained in the fixture.

The draft CEFR estimates are A2–B1 for the two story series and B1–B2 for the science magazine. These are unvalidated editorial estimates, not publisher claims or age conversions; the texts were not inspected. All three entries are LLM-assisted drafts dated 2026-11-27 with `link_only` rights: online links only, with no offline or redistribution permission established. No downloads, approvals or reviews are recorded. Triple independent GPT-6 Luna Low reviews and owner approval remain pending. Telegram was used only for discovery; no private message data or files are included in the catalog.

## App entry point

Open Resources from its Home tile, from Learn, or from the end of a lesson or grammar note. The page shows topics for one level, channels and sites to follow, and "All resources" with search, a level menu and type filters. The add button there imports a PDF through the existing Library flow.

Topics come from three bundled files:

- `files/learning/topics.json`: situations such as shopping (French and English). `tags` pick entries of `keep-items.json`; `units` pick lessons of the downloaded packs.
- `files/learning/keep-items.json`: curated videos, texts and sites with levels, tags and a one-line reason.
- `files/<language>/grammar/videos.json`: up to two videos per grammar note. Every note with a video becomes a topic of its level.

Finished marks stay on the device and in its backup. Lessons are finished by their questions, everything else by hand. `BundledLinksTest` checks that the files parse and that their tags and note ids exist.

## Sorbonne channel index

The owner decided to bundle a link-only index of the public Telegram channel `sorbonne_fr` in the app. It holds titles, metadata (series, category, subcategory, provisional CEFR level, audience, file type, size, date) and the `https://t.me/sorbonne_fr/<messageId>` post link. No files are hosted. The All resources screen lists it under Magazines and books, grouped by series; tapping an entry opens the post in Telegram, where the user chooses Open with Zabankhan to import the PDF or EPUB.

Update workflow (no Telegram account or API; the export is private and stays outside Git):

```sh
python3 tools/learning/build_channel_catalog.py "/path/to/ChatExport" # or individual messages*.html files
python3 -m unittest discover -s tools/learning -v
```

The script reuses `scan_resources.py`, detects the channel username from the export links (it stops if none is found), keeps only learning-suitable series by rule (children and teen magazines, illustrated science, FLE, grammar and vocabulary, graded and children's readers, TEF exam preparation; news, celebrity and lifestyle are dropped), and merges into `composeApp/src/commonMain/composeResources/files/learning/channel-sorbonne.json` by `messageId`, so newer exports only add entries. Repeated issues (same series and issue title) are deduplicated, keeping the earliest post. New series need a rule in `RULES`. Levels are provisional.

## Bundled catalog

The bundled curated catalog is empty pending review of the first entries. Release CI validates it. The draft catalog records publisher subscription listings for Pomme d’Api and Okapi and treats them as link-only candidates. Publisher age ranges are separate from the draft CEFR estimates. [Pomme d’Api](https://www.bayard-jeunesse.com/p/abonnement-pomme-d-api) · [Okapi](https://www.bayard-jeunesse.com/p/abonnement-okapi)

## Dialogue lesson preview

The opt-in three-dialogue French A1 preview and its non-production status are documented in the canonical [Learning Tab plan](LEARNING-TAB-PLAN.md#92-three-dialogue-a1-preview).
