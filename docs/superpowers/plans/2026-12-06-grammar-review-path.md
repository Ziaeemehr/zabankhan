This initial implementation is superseded by 2026-12-06-grammar-index.md: the shared grammar/index.json now owns review aliases and order.

# Grammar topic review path

Approved scope: show a curated Subjonctif review route above regular search results, with a start button and numbered links to existing lessons. Keep regular search and navigation.

Use optional aliases and ordered lesson IDs on the starting note in the language pack. Packs without metadata retain existing behavior. Match normalized whole-topic queries, including the supplied typo sibjunctif. Hide incomplete paths and paths while level/favourite/recent filters are active.

Plan: extend note parsing with optional metadata; resolve and validate ordered paths; render using existing note navigation and localized strings; test matching, missing references and order; run the repository verification gate and emulator check where available. No dependencies or commits.
