# Resume: adaptive practice (WIP, stopped on purpose)

Standard: `docs/ADAPTIVE-PRACTICE-STANDARD.md`. Branch: `feat/adaptive-practice` (not merged).

Done:
- Content for `fr.a1.meeting`: 3 grammar questions (q5-q7) with `noteId:"interrogation"` in `composeApp/src/commonMain/composeResources/files/learning/a1/fr.a1.u1.json`.
- `tools/learning/validate_dialogues.py` checks questions that have `noteId`; validator passes.

Not done (Kotlin, nothing written yet):
- Add `val noteId: String? = null` to `DialogueQuestion` in `DialoguePreview.kt`. Until then the app JSON parser may reject the new field, so the gate is unverified on this branch.
- Track wrong grammar answers per `noteId`, weak-topic cards on the Summary step, Practice set (standard sections 2-3), unit tests.
- Then run the full gate, check on emulator `fr_test` with the `.debug` package, then ask the owner before merging.

English A2 text pack is already in `zabankhan-learn`; audio and covers: see its `tools/RESUME-EN-A2-ASSETS.md`.
