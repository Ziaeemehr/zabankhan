
## Pass 1 — focus: French correctness, naturalness, A1 level (vocabulary, grammar, sentence length) of every added turn, fill-in and reorder sentence.

FINDINGS: 5
- Meeting fill-in used `Lyon` as an option ID; changed it to lowercase `lyon` while preserving the correct French city name.
- Family reorder sentence did not appear in its dialogue; replaced it with the exact turn “Oui, nous habitons avec nos parents.”
- The café fill-in was reset to `s’il vous plaît`; kept the existing accurate A1 target and distractor.
- Meubles q2 repeated the same detail as q1 while asking for it in different words; aligned its Persian prompt with q1 to remove the duplicated question.
- Déménager fill-in began with lowercase `j’habite` and could not validate as a completed dialogue quote; capitalized it and made it a complete quoted line with options that contrast apartment and house.
- Météo reorder used a sentence fragment that was not an exact dialogue turn; changed it to the complete spoken line “Non, demain il y a des nuages, mais il ne pleut pas.”

## Pass 2 — focus: Persian (Iranian, natural, meaning-only) of all added turns/vocab/prompts/feedback, and that every question's accepted answer is truly correct, distractors truly wrong, fill-in has exactly one valid option, reorder has no second natural ordering.

FINDINGS: 5
- The new home dialogue rendered *jardin* as «حیاط» in Persian, while the vocabulary correctly used «باغچه»; changed both relevant turns to «باغچه» for consistent meaning.
- Directions q3's wrong option, *gare*, made “La gare est près de la gare” a valid completion despite being illogical; restored the blank to the quoted dialogue and kept the contextually correct bank option, with feedback explaining the distinction.
- Several old fill-ins had context-free alternatives that could also complete grammatically (including *Paris*, *euro*, *samedi*, and *froid*); checked completed options against dialogue meaning and adjusted q3 contexts/options where needed so distractors are clearly wrong.
- Déménager q3 was a statement rather than a fill-in, and its alternatives mismatched the article; changed it to “j’habite dans un ___” with *appartement/maison* options, so only the dialogue-supported option fits both grammar and meaning.
- Fill-in evidence must be contained in the stimulus under the validator schema; restored the `___` evidence marker for fill-in questions and retained quoted stimulus wording. Corrected Persian bedroom/home meanings where they did not match the French.

## Pass 3 — focus: schema, pedagogy and consistency: ids unique, unit/lesson order, grammarNoteId exists in composeApp/src/commonMain/composeResources/files/fr/grammar/notes.json and fits, no duplicate content across lessons, question variety, consistency with older lessons, no French-only hardcoding.

FINDINGS: 5
- The “Ma maison” dialogue duplicated its final turn and the reorder exercise used a lowercase fragment absent from the dialogue; removed the duplicate confirmation, made the response a natural complete sentence, and matched its reorder sentence and tokens to that turn.
- “Les meubles” q2 repeated q1’s lamp location with another prompt; replaced it with a question about the bed and wardrobe from a separate dialogue turn and updated evidence, options, and feedback.
- “Mon nouveau logement” q3 began with lowercase `j’habite`, so it was not an exact completed dialogue quote; capitalized the dialogue sentence and fill-in consistently.
- Checked the new unit’s four sequential lesson orders, globally unique lesson/question IDs, and grammar note references; `prepositions-de-lieu` supports the location lessons and `articles` fits the dwelling/article lesson.
- The ten older lessons’ new q3/q4 items use the existing French target-language convention, quoted dialogue evidence, and varied comprehension, fill-in, and reorder forms; no French-only hardcoding or cross-lesson duplicate content was found.
