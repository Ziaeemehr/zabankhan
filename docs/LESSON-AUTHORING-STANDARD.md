# Zabankhan — Lesson Authoring, Interaction & Audio Standard

Version: 1.0 | 2026-12-21 | Applies to English (en) and French (fr), A1–B2

## 0. Mission and non-negotiable principles

Create a coherent, communicative, level-appropriate language course rather than a collection of dialogues and grammar quizzes. CEFR is an outcome-based framework, **not** a prescribed vocabulary list or word-count table. Map every lesson to verifiable CEFR Companion Volume descriptors, but describe alignment as editorial rather than certification. Make learning relevant to a specified audience and scenario; do not assume everyone is a child, migrant, or professional. Use original material or properly licensed sources and record provenance. Treat AI output as unreviewed drafts until it passes the quality gates.

Core learning sequence: **notice → understand → practise → retrieve → communicate → transfer → review**. Distinguish receptive, interactive, productive, and mediation outcomes. Listening comprehension must not be confused with reading a transcript or reproducing a sentence. Make all interaction meaningful and feasible on a phone.

## 1. Mandatory inputs before content generation

- Target language: `en` or `fr`; CEFR level and position within level; audience (default: adult general-purpose), variety (English: UK or US; French: metropolitan France or specified), instructional locale (default Persian `fa`).
- Current pack/lesson IDs, latest catalog, previous lessons and their grammar/vocabulary coverage, existing grammar-note IDs, exact JSON/schema/validator, and compatible app capabilities.
- Target situation and authentic communicative purpose; one primary outcome and at most two secondary outcomes, in the learner's target language: “I can ...” / “Je peux ...”.
- Prerequisites and planned future reuse; source/reference packet, rights, reference links and verified language facts; content status.
- Audio availability, delivery mode and current published asset manifest.

If a required input is missing: inspect the repository or state an assumption in metadata. Do **not** fabricate grammar-note IDs, citations, files, licensed material, audio availability, or capabilities not implemented in the app.

## 2. Curriculum blueprint

1. Define a unit around a real-world task, not just a grammar topic. Create a dependency map across lessons; recycle target chunks and grammar across contexts. Avoid teaching a different arbitrary tense in every lesson without review.
2. Define assessment evidence for each outcome before writing the narrative. Use a small set of new forms in each lesson with cumulative reuse. Separate **introduced**, **practised**, and **mastered** concepts.
3. Vary topic, genre, age, relationship, role, place and register across a unit. Avoid a course that sounds like one repetitive sequence of two people asking factual questions.
4. Coverage matrix at unit and level scope: listening, reading, spoken interaction, spoken production, writing, vocabulary/collocations, grammar-in-context, pragmatic appropriateness, and (where suitable) mediation. A single passage cannot substitute for independent evidence of all skills.
5. Each unit contains a progression, a spaced review of earlier concepts, a transfer task with a novel scenario, and a short checkpoint. Repeated questions from the same script are not independent assessment.

## 3. Level-by-level format and flexible editorial targets

The numbers below are **product/UI heuristics**, not official CEFR rules. Pilot-test with learners; use ranges flexibly when natural expression requires it. Count words using one consistent documented tokenizer.

| Level | Main source types | Typical spoken turn | Typical lesson listening | Preferred interaction | Transfer |
|---|---|---:|---|---|---|
| A1 | brief real-purpose exchange, sign, message | 3–12 words | 30–75 s | short choice, phrase completion, simple reply, micro-dictation | introduce oneself, request/identify details |
| A2 | simple exchanges, voicemail, everyday announcement | 5–20 words | 60–120 s | short response, sequence events, choose suitable reply | change plans, explain a problem |
| B1 | conversations, interviews, voicemails, short reports | natural; often 8–30 words per audio chunk | 90–180 s | gist/detail/inference, matching viewpoints, short summary, role-play | explain decisions, narrative, problem solving |
| B2 | discussion, interview, report, argument | natural; segment by meaning rather than hard word cap | 2–5 min | compare claims/evidence, evaluate stance/register, paraphrase | argument, nuance, mediation |

B1/B2 complete text may be much longer than a displayed and assessed chunk. Do **not** truncate content merely to hit numeric thresholds. Spoken turns, sentences, pedagogical chunks, and audio files are separate concepts.

For A1/A2, prioritize concrete needs and relatively transparent forms. For B1, work with sequencing, causes, descriptions, opinions with reasons, recovery after misunderstandings, and simple mediation. For B2, add nuance, defensible positions, register, competing perspectives, synthesis and extended discourse without requiring rare idioms simply to make the level “harder.”

## 4. Authoring engaging natural scripts

- Start with **situation → need/problem → exchange/development → meaningful resolution**. Make every turn contribute new information, disagreement, clarification, emotion, or action. Characters must not ask obvious questions solely to trigger the grammar target.
- Write native-like dialogue first, then make the smallest changes needed for comprehensibility. Check idiomaticity, word order, agreement, discourse markers, politeness, regional variety, and continuity. Check pronouns and *tu/vous* in French; contractions, tense/aspect, articles, collocations, and variety in English.
- Speech should have realistic information distribution: some short acknowledgements, interruptions represented with punctuation, some longer explanations. Avoid textbook over-articulation and repeated complete-sentence answers.
- Include one manageable communicative challenge (changed date, conflicting advice, misunderstanding, problem, competing solutions). Avoid forcing contrived drama.
- Vocabulary should be taught as contextualized **chunks and collocations**, not only isolated dictionary lemmas. Supply sense-specific accurate Persian glosses. Specify register where consequential. Do not mix formal and informal pronouns without narrative reason.
- Support learner choice and personalization; every lesson ends with at least one original response task with a real audience, purpose, and success criteria.

## 5. Separate source material from exercise granularity

For each script maintain four independent representations:

1. `source_script`: natural original written dialogue/monologue; preserve long, meaningful stretches.
2. `display_segments`: sentence- or clause-aligned spans to reveal in the UI with sentence IDs and offsets; a turn may contain several segments.
3. `audio_segments`: natural breath/prosody units, optionally synthesized with neighboring context; each has a stable text hash, speaker and timeline reference. A full-conversation audio is also useful.
4. `exercise_targets`: **separately authored**, short excerpts or adaptations chosen for a specific skill. Do not turn the entire B1/B2 turn into a token-order puzzle, dictation, or literal translation choice.

A teacher-facing item contains target skill, intended evidence, stimulus reference, keyed answer/accepted alternatives, uncertainty and rationale. Exercises should normally be designed explicitly rather than automatically derived from every turn.

### B1/B2 listening sequence

- Before listening: activate context with a single prediction/goal, not a glossary revealing the answer.
- First listen to the **whole natural segment** with transcript hidden; ask one gist question.
- Second listen: ask two content questions (key details, chronology, cause, attitude or inference) tied to audio timestamps; allow replay of 10–30-second windows.
- After answer: optional transcript, key expression highlighting and explanation; replay focused excerpts with speed options.
- Speaking: learner gives a 30–90-second retelling, proposes a choice or responds in role; optionally compare with a clearly labelled sample and self-assessment checklist. Do not pretend speech recognition is a certified pronunciation score.
- Review: one novel scenario that requires transfer, not reproducing the exact listening transcript.

**Examples:**

French B1 source: « Avant le concert, j’espérais que ce serait une expérience inoubliable. J’avais écouté son album tout l’hiver, alors j’avais réservé nos places dès leur mise en vente. »

Bad interaction: rearrange all 26+ words or dictate the complete turn. Better interaction: play the whole turn; ask *Pourquoi avait-elle réservé si tôt ?*, check evidence; practise one short chunk « J’avais réservé nos places » if the target is past perfect; then ask learners to tell about an event that did not match their expectations.

English B1 source: “I have kept in touch by email with a few people. We have wanted to meet for months.” Better interaction: identify who remained in contact; ask the learner to write a short catch-up message rather than reorder every word.

## 6. Exercise design / psychometrics

- Every item has **one clearly named construct**. For multiple-choice items, one uniquely defensible answer under the provided context. Collect accepted variants for free-form exact responses. If two answers are defensible, rewrite or use a multi-answer format supported by the app.
- Distractors must be plausible, parallel in grammatical form and length, and tied to a predictable misunderstanding; never use nonsensical vocabulary just to populate options.
- Test listening with sound-first, transcript-hidden information. Never embed the exact answer in the displayed prompt or the task title. Distinguish independent text reading vs listening.
- Use item types by learning goal: meaning from context, matching speaker/stance, ordering **events** (not long word strings), choose effective response, targeted cloze, short-message composition, inference, self-explanation, paraphrase, retelling, real-life role response.
- Do not use very long sentence-building activities above A2. B1/B2 reorder only short clauses or discourse markers if order is pedagogically unambiguous.
- For writing/speaking, provide audience, scenario, required communicative functions, a sample clearly marked *one possible answer*, and a 2–4-criterion learner checklist. Never mark a plausible novel answer wrong because it differs from the model answer.
- Avoid answer leakage through identical evidence and choice strings; if using the same phrase, it must be a deliberate low-level recognition item. Randomize item order where appropriate and balance answer positions.

## 7. Grammar, vocabulary, translations and register

- Each lesson has 1–2 focal grammar/pragmatic points, with 1–3 concise, accurate notes/examples drawn from its source material. Reference **existing** grammar note IDs from the repository. Explain form, meaning, use, scope, and major exception only when relevant.
- Teach collocations and lexical chunks: in English, “make a decision”, “keep in touch”; in French, « prendre rendez-vous », « se rendre compte de ». A dictionary translation without the right sense or register is insufficient.
- Check French gender, agreement, tense, preposition, idioms, *ne* omission only when appropriate to spoken register, and formal/informal address. Check English variety consistency, subject-verb agreement, articles, phrasal verbs, and pragmatic naturalness.
- Persian translations must preserve action, tense/aspect, modality, implied subject and register. Prefer natural Persian to word-for-word calques. Keep explanation language and target language separate.
- Label *introduced* vocabulary and *reviewed* vocabulary; add spaced reuse and a post-lesson flashcard recommendation, without flooding every lesson with isolated words.

## 8. Audio specification (regenerate when pedagogically justified)

- Script and voice casting must be stable before synthesis. A character should retain identity; speakers should be audibly distinct without cartoonish effects. Adult voices for child roles should not simply be high-pitched unless a careful listening test shows they work naturally.
- Human listening QA matters: verify pronunciation, liaison/elision in French, English stress and word reductions, pauses, emotional appropriateness, dates and numbers, no clipped endings, no swapped voice, no distortion, consistent loudness and intelligibility. Automatic ASR alignment is advisory, never sufficient.
- For B1/B2, synthesize natural speech by coherent clause/sentence windows with enough neighboring context to preserve prosody; provide whole-clip play and timestamped segment replay. Prefer punctuation-derived natural boundaries over blind every-N-words splits.
- Specify `speaker_id`, `source_turn_id`, `segment_id`, `text`, `text_sha256`, `start_ms`, `end_ms` (where timed full audio exists), `asset_ref`, `voice_id`, `rate`, `locale`, `review_status`. Treat this as a **proposed sidecar schema**; adapt to the existing manifest and do not claim the app already supports all fields.
- Keep authentic normal-speed versions and optional learner-friendly playback speeds; do not uniformly slow entire B2 lectures. Introduce selected variation in speaker voices and delivery within an accepted accent policy.
- Before republishing, compare existing published asset manifests, stage a new immutable pack version, preserve stable lesson IDs, validate hash/byte size, avoid deleting referenced old audio and check that user progress remains intact.

## 9. Backward compatibility in Zabankhan

Current code has `lessonSteps()` which chunks dialogue turns in pairs and automatically attempts a meaning-choice, fill-blank, dictation or sentence-reordering exercise. It derives sentence-building from the entire `turn.french` string. `RepeatSentence` prefers only a 2–8-word turn. Therefore **merely rewriting the B1 content without updating the interaction generator will not solve the UI problem**.

Recommended implementation (feature-gated, not assumed currently supported):

- Introduce `practiceMode`: `guided_micro` (A1), `guided` (A2), `comprehension_plus_output` (B1), `discourse` (B2).
- Add `exerciseSpecs[]` with explicit `type`, `skill`, `sourceTurnIds`, `sourceSegmentIds`, `audioRefs`, `prompt`, `options` or open response, `acceptedAnswers`, `evidence`, `feedback`, `reviewOf`.
- Add `segments[]` or an external, versioned segmentation overlay per turn. Keep old turn IDs and dialogue text representation for older clients; do not silently change a published asset in place.
- In `lessonSteps`, use explicit author-authored steps when available and level-aware safe fallback otherwise; disable full-turn `BuildSentence` and dictation for long turns; do not hide important content when no exercise is generated.
- Extend validators and tests for new schema, player behavior, transcript reveal, Arabic-script UI, offline downloads, resume/progress, old-pack compatibility and Android/iOS parity.
- If old clients cannot consume the new schema, release the app support first, then publish new pack versions with compatible catalog gates.

## 10. Authoring workflow and independent quality gates

1. **Curriculum planning:** read neighboring lessons and reference descriptors; identify a communicative gap and target skills. Write learning outcomes and evidence matrix first.
2. **Draft text:** produce story/interaction, translations and reading/listening scripts with stable IDs, level notes, audio segmentation plan and metadata. No made-up citations.
3. **Task authoring:** build a few independent questions and a transfer response for the stated outcomes. Provide answer keys, accepted variants and evidence. Do not ask the generator to maximize exercise count.
4. **Blind solver:** independent context without answer keys solves every closed item and identifies uncertainty.
5. **Adversarial language review:** independent reviewer finds ambiguity, unsupported claims, unnatural phrasing, register and translation issues, alternative correct answers and level mismatches.
6. **Independent pedagogical review:** verify target outcomes, cognitive load, variety, spaced review, audio-first integrity, exercise usefulness and age/context suitability.
7. **Deterministic checks:** parse JSON, enforce exact current schema, IDs, options, evidence and audio refs; validate grammar note IDs, durations, sequence, hashes, translations, pack manifest, licensing and cross-unit duplication. Run actual repository tests.
8. **Owner/pilot review:** listen to key audio without transcript, use the lesson on a phone, test replay and accessibility, record findings and fix.
9. **Hash-based approval:** all 3 independent reviews must apply to the **final identical content hash**; material edits invalidate reviews. Store reviewer/model/version, date, decisions, issue log and owner acceptance. Publish only eligible items. No model-only review is a professional certification.

> Project decision (2026-12-21, owner): the gate in practice is two LLM review rounds plus a blind-solver pass, then the owner's phone check, instead of three separate reviews. See memory `content-review-two-rounds`.

### Suggested editorial scoring (internal heuristic)

- Target-level alignment and communicative outcome — 20
- Native-like, coherent language and accurate translation — 20
- Pedagogical progression, prior/review links — 15
- Quality of exercises and transfer — 20
- Listening/audio and interaction UX — 15
- Accessibility, provenance and metadata completeness — 10

Total 100. Hold any item with a critical factual/linguistic mistake, ambiguous keyed answer, unsupported rights, broken schema, missing independent reviews or unusable audio, **regardless of score**. Internal suggested target 90/100; this is not a validated psychometric score.

## 11. Master prompt for a content-generating AI model

```text
You are the lead instructional designer, expert applied linguist, and production editor for Zabankhan, an offline-first English/French learning app for Persian-speaking learners.

Mission: Produce a small, coherent batch of genuinely useful lessons aligned with relevant CEFR Companion Volume communicative descriptors (not just level-labelled vocabulary). Treat all material as a draft. Do not claim CEFR certification.

Inputs:
TARGET_LANGUAGE={en|fr}
LEVEL={A1|A2|B1|B2}
AUDIENCE={adult_general_default_or_given}
TARGET_VARIETY={en-GB|en-US|fr-FR|other}
UNIT_TOPIC={...}
NUMBER_OF_LESSONS={2-4}
PRIOR_LESSONS_AND_COVERAGE={...}
EXISTING_SCHEMA_AND_VALIDATOR={repository paths/files}
EXISTING_GRAMMAR_NOTE_IDS={...}
APP_CAPABILITIES={...}
SOURCE_REFERENCE_PACKET={...}

Read the current app repository and zabankhan-learn content repository before editing. Examine latest published packs, relevant drafts, existing content quality policy and validators. Preserve IDs and public pack immutability. Do not invent schemas, notes, API endpoints, files, sources or permissions. If a desired pedagogical feature is unsupported, put it in a separate implementation proposal, not fabricated production JSON.

For each lesson, first produce an editorial brief with: CEFR-relevant can-do objective, audience/context, prerequisites, 1-2 primary target forms/chunks, essential vocabulary, plot/communicative problem, assessed skills, planned review and novel transfer. Check variety across this unit and prior units.

Write an ORIGINAL natural script with a clear situation, development, and outcome; use pragmatically believable speakers. Avoid repetitive Q&A and grammar-for-grammar's-sake. Use level-appropriate language without unnatural short sentences at B1/B2. Make target collocations and grammar meaningful. Write accurate, natural Persian translations and learner-friendly notes. Only include verified source claims and attribution.

Create separate source turns, meaningful display/audio segments, and explicit short exercise targets. For A1/A2 use short guided interactions. For B1/B2 prioritize gist, evidence, cause, attitude, speaker viewpoint, summary, decision, real reply and transfer. Never turn a whole long utterance into a word-order puzzle or full-turn dictation. Keep transcript hidden during first listening and reveal after answering. Create questions whose correct choices are unique and whose plausible distractors test realistic misunderstandings. Require new-context communicative production.

Map all items to the REAL app schema; preserve existing field names even if they are legacy/misnamed (e.g. `french` may store English content). Use existing grammar note IDs. If the schema cannot represent the proposed approach, produce a backward-compatible pack plus a clearly separated development task list. No publication or repo write unless specifically requested.

Deliver:
(A) concise unit plan and coverage matrix;
(B) valid structured content conforming to the actual schema;
(C) pedagogical exercise specifications and answer/evidence table;
(D) audio script, segment/voice plan and assets needing re-synthesis;
(E) validation report with real test results only, remaining limitations, and three independent review requests;
(F) change impact on IDs, user progress and pack versions.

QUALITY RULES: do not pad lesson count, avoid repetitive dialogues, avoid too much new vocabulary, avoid ambiguously keyed options, no fake evidence/citations, no invented audio, no unsupported level claims. Never mark draft content "reviewed" solely because you wrote it. Stop and flag blockers when correctness is uncertain.
```

## 12. Repair prompt for existing lessons

```text
Audit and improve the existing Zabankhan learning pack for TARGET_LANGUAGE={...}, LEVEL={...}. Inspect the exact published pack, its catalog, source audio manifest, previous lessons, UI generator and validators first. Do not overwrite or delete old published packs.

Provide a per-lesson issue register with severity (blocker/major/minor), precise turn/exercise ID, evidence, and smallest safe fix. Evaluate: communicative goal, CEFR plausibility, naturalness, Persian accuracy, pacing, repetitive Q&A, grammar note mapping, distinct reading/listening evidence, distractor quality, long-turn mobile interactions, and production/transfer. Compare levels without mistaking word count for CEFR difficulty.

For B1/B2 preserve natural long scripts but create explicitly authored, meaningful audio/display segments and short exercise targets. Replace long word-order exercises and full-turn dictation with audio gist/detail/inference, viewpoint matching, clause-focused form practice, and user-authored responses. Recommend exact UI/schema changes when needed; do not pretend existing auto-generation supports them. State whether each audio asset can be retained, re-segmented without synthesis, or must be regenerated for prosody/text changes. Preserve stable lesson identities and user progress; stage versioned replacements.

Output: issue register, revised draft content, change diff/summary, audio changes, schema/app tasks, measurable acceptance tests, three independent review templates, and pilot validation checklist. Do not publish without approval.
```

## 13. Acceptance checklist before each publication

- [ ] Unit plan explicitly maps outcomes to skills and prior lessons.
- [ ] Every scene is cohesive and pragmatically realistic in target variety.
- [ ] The output uses current schemas and stable IDs; no invented grammar IDs.
- [ ] All target-language lines and Persian explanations have been reviewed.
- [ ] Long B1/B2 turns never drive whole-turn word-order/dictation tasks.
- [ ] Audio-first exercises conceal transcripts/answer leakage until response.
- [ ] Each closed question is unambiguous; plausible alternatives checked.
- [ ] Each lesson has contextual vocabulary, one production and one new-context transfer task.
- [ ] Segment IDs and audio hashes match assets; real listening QA is documented.
- [ ] Independent reviews on the final hash and owner review are complete.
- [ ] Schema, unit/pack, mobile UI and regression tests pass.
- [ ] New immutable version, migration, catalog and rollback strategy verified.

## References

- Council of Europe, CEFR Companion Volume (2020): https://www.coe.int/en/web/common-european-framework-reference-languages/cefr-descriptors
- Council of Europe CEFR mediation: https://www.coe.int/en/web/common-european-framework-reference-languages/mediation
- Europass CEFR self-assessment: https://europass.europa.eu/en/common-european-framework-reference-language-skills
- Zabankhan content policy: docs/LEARNING-TAB-PLAN.md
- Zabankhan step generator: composeApp/src/commonMain/kotlin/com/ziaee/zabankhan/learning/LessonSteps.kt
- French curriculum audit: docs/LEARNING-CURRICULUM-AUDIT.md
- Audio instructions: docs/learning/XTTS-VOICE-CASTING.md
