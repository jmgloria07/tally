# Coach tuning: Post-build notes

| | |
|---|---|
| **Spec** | [spec.md](spec.md) |
| **Branch** | `feature/coach-tuning` |
| **Date** | 2026-11-28 |

## Differences from the spec

None in behaviour. Seven decisions changed while building, before review; spec.md was updated to match:

- **T4 `off` value.** The first draft turned `reasoning_effort` off with a blank value. On Windows, `set X=` (cmd) and `$env:X = ""` (PowerShell) delete the variable instead, so the `high` default would come back. `off` (any case) now leaves the field out; blank still works as a property or command-line argument.
- **T2 Overview chip.** The plan named two call sites (Coach chip, Workout button). A third workout-planning prompt was found in `Overview.jsx` ("If the data is incomplete, ask me what you need"), with the same over-asking pattern. It now uses the shared prompt too; its label is unchanged.
- **T2 without "Base loads on what I actually lifted."** The first T2 draft kept phase 1's sentence. It overrode the T3 planning rules (replacements got the old barbell loads), so it was removed after the experiment in Verification (approved 2026-11-29).
- **T6, other chips** (added at the user's request, after review). The intent had left the other chips out of scope. Meal idea dropped "Ask about missing constraints rather than guessing". A second copy of that prompt was found in `Nutrition.jsx` (**Ask for a meal idea**), so the text moved to `coachPrompts.js` as `MEAL_IDEA_PROMPT`, used by both; the built bundle contains it once. Weekly review was first kept long after three trimmed versions slipped on today; later, at the user's request for simple chips, it was cut to its sections, and T7 was added to make up most of the difference (see Verification).
- **T7, today's meals line.** "Meals today: none logged yet." became "Meals today: none logged yet (the day is in progress)." It is the line the simple weekly review tripped on. `CoachContextBuilderTest` pins the new line.
- **T3 equipment override.** The end-to-end run (below) planned barbell lifts from the history although Equipment listed none. T3 gained a sentence: listed equipment overrides what past exercises imply, and those are replaced with the closest exercise the listed equipment allows (raised in review, approved 2026-11-29). After the re-run below showed replacements inheriting the barbell loads, a second sentence was added: a replacement is a different exercise and gets an effort target and a light first set, not the old load (approved 2026-11-29).
- **T3 became its own section** (approved 2026-11-29, after the experiments below). The rules moved out of the `COACH_RULES` paragraph into `CoachPrompts.PLANNING_RULES`, a `PLANNING A WORKOUT` bullet section between the coach rules and READING THE TRACKER DATA. `COACH_RULES` is back to its phase 1 text. The load bullet now uses the softer wording: "Never carry a load over from an unrelated exercise. For a replacement of a logged exercise, use the old load only as a reference: start lighter and give an effort target". The system prompt is 4111 characters.

## Additions

- `frontend/src/coachPrompts.js` holds `PLAN_WORKOUT_PROMPT` (T2). The built bundle contains the text once.
- **T5, configurable chat timeout** (added 2026-11-29 at the user's request, after qwen3.8-27b timed out). `tally.lm-studio.timeout=${LM_STUDIO_TIMEOUT:10m}` instead of a fixed `180s`. A zero or negative value fails at startup, and the 504 message names `LM_STUDIO_TIMEOUT`. `LmStudioClientTest` covers both (12 tests, 0 failures). The README has a new **Timeout** bullet.
- **README model guidance** (2026-11-29, at the user's request). "Targets are gpt-oss-20B and Qwen3 14B" became "any chat model LM Studio can load; use what your machine can run". A new **Example runs** subsection under LLM notes gives one sentence per model from the results recorded here.

## Verification

- **Backend:** `mvnw test`: 130 tests, 0 failures. New: `SettingsApiTests` (round-trip with trim, missing `equipment` → `""`, >1000 chars → 400 "Equipment…"), `CoachContextBuilderTest` (multi-line Equipment profile line, T3 sentences), `LmStudioClientTest` (`reasoning_effort: high` sent; `OFF` and blank leave it out).
- **Frontend:** `npm run build` succeeds.
- **Sandbox** (`data/sandbox`, port 8766, Discord off; run from `backend/target/classes` because the real Tally on 8765 locked `tally.jar`):
  - `PUT /api/settings` with a two-line `equipment` returned 200, and `GET` returned it unchanged.
  - `GET /api/coach/context`: USER PROFILE shows `Equipment:` with both lines indented, between Injuries / limitations and Coaching style; both T3 sentences are in the system prompt. The system prompt is 3806 characters (about 290 more than before); the tracker block is unchanged.
  - Not done in a browser: the Goals textarea and the three prompt buttons were checked by build and code only.
- **LM Studio honors `reasoning_effort`** (gpt-oss-20b, direct `/v1/chat/completions`, same question): `low` → 29 reasoning tokens, `high` → 362. Both answered correctly. No error with the field present.
- **End to end, one run** (sandbox synthetic data: barbell lifts; Equipment saved as dumbbells 2.5–22.5 kg, cable, Smith machine, bench), the exact shared prompt via `POST /api/coach`, answered in 40 s:
  - **Questions:** none; it went straight to a plan (T2 ✔).
  - **Loads:** all six "last session" loads matched the data exactly (Squat 100, Bench 75, Barbell Row 70, OHP 47.5, Deadlift 117.5, Lunge 37.5 kg) (✔).
  - **Equipment:** ✘. It listed "barbell + plates" as available and planned barbell lifts. It most likely inferred the barbell from the logged exercise names, which contradict the listed equipment in this synthetic data. In real data the history and the equipment normally agree. One run only, so not conclusive.
- **Re-run after the T3 override sentence** (2026-11-29; same sandbox data and Equipment, gpt-oss-20b, `reasoning_effort` high, the shared prompt via `POST /api/coach`, 3 runs, 15–32 s each). The system prompt is now 3929 characters (+123) and contains the new sentence.
  - **Equipment:** 2 of 3 ✔ (0 of 1 before). Runs 1 and 2 had no barbell work and swapped in Smith squat, Smith bench and cable row. Run 3 ignored the rule completely: barbell squat, bench, row, deadlift and OHP.
  - **Loads on swapped exercises:** ✘ in every run that swapped. The barbell loads were carried over: Smith squat 100–105 kg, Smith bench 75–80 kg, cable row at "~70 kg equivalent" or 60 kg. The model doesn't treat a replacement as "a different exercise", so it doesn't apply the no-carry-over / effort-target rule.
  - **Minor:** run 1 planned pull-ups without a listed bar, and suggested a dumbbell row "if cable unavailable" although a cable is listed. Runs 1 and 3 gave the plan and then asked a question (T2 says one or the other).
- **Re-run after the T3 replacement sentence** (2026-11-29; same setup, 3 runs, 29–33 s each). The system prompt is now 4034 characters and contains both new sentences.
  - **Equipment:** 2 of 3 ✔ again. Run 1 planned barbell squat, bench, row, deadlift and OHP, with progressed loads.
  - **Loads on swapped exercises:** still ✘. Runs 2 and 3 kept Smith squat 100 kg, Smith bench 75 kg and cable row 70 kg. Partial effect: run 2 added a 2–3 RIR target to each lift (not seen before), and run 3 gave the replacement OHP an effort target instead of a weight.
  - **Likely cause:** the shared prompt (T2) says "Base loads on what I actually lifted". This user-message instruction points the opposite way to the system rule, and the model follows the user message. The synthetic data is also as adversarial as it gets: every logged lift is a barbell lift and the listed equipment has no barbell.
- **Experiment: T2 prompt with "…what I actually lifted on the same exercise"** (2026-11-29; same setup and both T3 sentences, sent by hand via `POST /api/coach`; the T2 text in code was not changed; 3 runs, 23–39 s each).
  - **Equipment:** 2 of 3 ✔. Run 1 kept a barbell row and a barbell deadlift.
  - **Loads on swapped exercises:** ✘ in all three, with fewer effort targets than before. Every Smith variant got the barbell load (squat 100, bench 75, deadlift 115–117.5, OHP 47.5 kg). Run 3 said why: "Use the same load as last barbell squat", and it converted the barbell OHP to 20 kg dumbbells "to replicate the barbell load". The model treats the Smith version as the same exercise, so "on the same exercise" doesn't separate them.
  - **Result:** no better than the original T2 text, so T2 stays as specified.
- **Experiment: prompt layout** (2026-11-29; same context as `/api/coach`, sent straight to LM Studio with the same model, temperature, `reasoning_effort` and message layout; only the system prompt changed; 3 runs each, 17–46 s). The question was whether the T3 rules got lost as sentences 11–15 of one paragraph, above 7117 characters of tracker data with 31 barbell workout lines.
  - **A (structure only):** the same T3 rules moved out of `COACH_RULES` into their own `PLANNING A WORKOUT` bullet section before READING THE TRACKER DATA. 3995 characters (39 fewer than now).
  - **B (A plus an example):** "even with a similar name: a Smith machine squat is not a squat, and a cable row is not a barbell row". 4097 characters.
  - **Equipment:** A 3 of 3 ✔, B 3 of 3 ✔ (6 of 6, against 6 of 9 with the paragraph). No barbell work. Swaps to Smith squat and bench, cable or dumbbell row, dumbbell lunge and OHP. A1 asked whether a barbell is available for deadlifts instead of planning one.
  - **Loads on swapped exercises:** still ✘ in all six. Smith squat at 95–100 kg and Smith bench at 70–75 kg. B1 said "≈previous barbell load". Effort targets almost gone (one RPE 7 cable row in B2). The example in B added nothing measurable.
  - **Reading:** layout fixed the equipment rule; neither layout nor an example stops the model from carrying the old load over to a close variant.
  - **C (A with a softer load bullet):** "Never carry a load over from an unrelated exercise. For a replacement of a logged exercise, use the old load only as a reference: start lighter and give an effort target (for example, 2–3 reps in reserve)." 4111 characters. Equipment 3 of 3 ✔. Loads: never lighter (C1 raised them to 102.5 / 77.5 kg; C2 and C3 kept 100 / 75 / 70 kg), but C2 and C3 gave every main lift a 2–3 RIR target. Chosen over A for the effort targets.
- **Final check, built as specified** (2026-11-29; T3 as its own section with the softer bullet; the live system prompt is byte-identical to variant C; the shared prompt via `POST /api/coach`, 3 runs, 16–41 s):
  - **Backend:** all tests pass. A full `mvnw test` after T7 ran 131 tests, 0 failures (130 before plus the T5 timeout test). Totals of 199 and 200 reported during the session double-counted stale surefire report files.
  - **Run 1:** plan within the listed equipment (Smith squat and bench, cable row) ✔. Loads carried over (100 / 75 / ~70 kg) ✘; 2–3 RIR only as a fallback "if the Smith machine cannot hold 100 kg".
  - **Run 2:** one question only ("what weight increments your Smith machine uses"), no plan. Allowed by T2.
  - **Run 3:** within the listed equipment ✔ (but pull-ups and hanging knee raises with no bar listed). Started lighter, the first run to do so: Smith squat ~90 kg (90 % of 100), Smith bench ~60 kg (80 % of 75), cable row by effort, 2–3 RIR on every lift ✔. One slip ✘: it quoted the last OHP as 65 kg (the data says 47.5 kg).
  - **Tally across the layout runs (harness and API):** equipment 11 of 11 plans. Replacements started lighter in 1 of 5 plans that had swaps; effort targets on the main lifts in 3 of 5.
- **Qwen3 14B, final build** (2026-11-29; `qwen3-14b`, loaded context 19,968 tokens; same sandbox data, the shared prompt via `POST /api/coach`, 3 runs, 41–54 s):
  - **`reasoning_effort` (T4):** no error with the field present; all three returned 200.
  - **Equipment:** 1 of 3 ✔. Runs 1 and 2 swapped the squat (and in run 2 the bench) to the Smith machine but kept "Barbell Row (Smith Machine or Barbell)"; run 1 also had "Bench Press (Barbell on Bench)". Run 3 used only the Smith machine and dumbbells.
  - **Loads:** ✘. Runs 1 and 2 raised the old barbell loads by 2.5 kg (Smith squat 102.5, bench 77.5, row 72.5 kg); run 3 kept 100 / 75 kg. Partial: run 3 gave the dumbbell row a lighter starting load ("15 kg per hand … lighter than barbell row"), and run 1 gave a reps-in-reserve target on every lift.
  - **Other:** runs 1 and 2 used `---` rules, which the formatting rules forbid. Nutrition figures quoted (1080 kcal and 66 g protein on 2026-11-24) match the data.
  - **Reading:** Qwen3 14B follows the planning rules less well than gpt-oss-20b (equipment 1 of 3 vs 11 of 11) and is slower. Not compared with the old paragraph layout on Qwen.
- **qwen3.8-27b, 180 s timeout** (2026-11-29; `qwen/qwen3.8-27b`, loaded context 20,736 tokens; the shared prompt via `POST /api/coach`): all 3 runs returned 504 at 180 s with no answer, which led to T5. A direct, uncapped request was cut off after 161 s when the model was unloaded in LM Studio ("Model unloaded by user or API request"), so its real reply time is still unknown.
- **qwen3.8-27b, 10-minute timeout (T5)** (2026-11-29; same model and data, final build, the shared prompt via `POST /api/coach`, 3 runs):
  - **Time:** 283 s, 275 s, 442 s. All past the old 180 s limit and inside 10 minutes. The slowest used 74 % of it.
  - **Equipment:** 3 of 3 ✔. Every plan used only the Smith machine, cable and dumbbells, and named what each exercise replaces (Smith RDL for the deadlift, cable row or pulldown for the pull-up).
  - **Loads on replacements:** 3 of 3 ✔, the first model to follow the T3 bullet. Each plan quoted the old load as a reference ("117.5 kg deadlift only as a reference, not as the starting Smith load"), started lighter ("10–20 % lighter"; OHP 30 kg against 47.5 kg), and gave 2–3 RIR on every lift.
  - **Data reading:** ✔. All three runs spotted the A/B split (A on 2026-11-23, B last on 2026-11-21) and planned Session B. Every quoted load matches the data (117.5, 47.5, 37.5 kg). No questions asked (T2 ✔).
  - **Minor:** run 3 gave a cable pulldown, which has no history, a starting weight (40 kg) instead of only an effort target, and suggested 18.75 kg dumbbells, which isn't in the listed 2.5 kg steps.
- **qwen3.8-27b at medium reasoning effort** (2026-11-29; sandbox started with `--tally.lm-studio.reasoning-effort=medium`, otherwise as above, 3 runs):
  - **Time:** 201 s, 239 s, 158 s (mean 199 s against 333 s at high, about 40 % faster). 2 of 3 still past the old 180 s.
  - **Equipment and loads:** 2 of 3 ✔ (3 of 3 at high). Runs 1 and 3 swapped to the Smith machine, cable and dumbbells and started lighter (Smith deadlift "10–15 % below" 117.5 kg, or 70–80 kg; OHP 35–40 kg against 47.5 kg) with 2–3 RIR. Run 2 ignored the listed equipment completely: barbell deadlift 120 kg, OHP 50 kg, pull-ups, and every load raised by 2.5 kg.
  - **Other:** quoted figures checked against the data were right (6 days since the last session, 3 logged meal days, 0.9 kg down, best protein 137 g on 2026-11-23). Run 1 wrote sets and reps as "5 × 2" for 2 sets of 5, and suggested 18.5 kg dumbbells, which isn't a 2.5 kg step. Replies were longer and chattier than at high.
  - **Result:** `high` stays the default (T4). Medium is a speed-for-reliability trade the user can already make with `LM_STUDIO_REASONING_EFFORT=medium`; no code change.
- **Experiment: T2 prompt without "Base loads on what I actually lifted."** (2026-11-29; gpt-oss-20b, high, final build; the trimmed prompt is "Help me plan my next workout based on my recent sessions and my equipment. If something essential is missing, ask one short question; otherwise give the plan."; sent by hand via `POST /api/coach`, alternating with the current prompt, 3 runs each, 17–56 s.)
  - **Conflicting equipment (the usual sandbox data):** all 6 plans stayed within the listed equipment (NEW run 2 added pull-ups with no bar listed).
    - **Current prompt:** started lighter in 1 of 3 (run 3: Smith squat ≈70 kg, bench ≈60 kg). Runs 1 and 2 kept 100 / 75 / 70 kg and run 2 suggested adding 2.5–5 kg. Effort targets in 1 of 3.
    - **Trimmed prompt:** started lighter or by effort only in 2 of 3 (run 2: Smith squat by RIR only, cable row 45–50 kg; run 3: Smith squat at "~80 % of your last barbell squat (≈100 kg)", the rest by RIR). Run 1 kept 100–105 / 75–80 kg, but with 2–3 RIR. Effort targets in 3 of 3.
  - **Matching equipment** (Equipment set for this check only to a commercial gym with barbell, rack and pull-up bar, then restored; trimmed prompt, 3 runs): no made-up loads. Run 1 progressed the last loads (squat 105, bench 80, row 72.5, deadlift 122.5 kg). Run 3 used earlier logged loads (95 / 70 / 65 / 110 kg, all from 2026-11-07 to 11-14) with a lighter start. Run 2 only asked about injuries (allowed by T2, but unhelpful). Run 1 used `---` rules.
  - **Reading:** removing the sentence helps on conflicting equipment (lighter 2 of 3 against 1 of 3, effort targets 3 of 3 against 1 of 3), and the system rule "Recommend loads based on the user's recorded performance" still keeps loads grounded when the equipment matches. Small samples.
  - **Adopted** (approved 2026-11-29): `PLAN_WORKOUT_PROMPT` and spec T2 now use the trimmed prompt. This replaces the earlier "T2 stays as specified" result from the "…on the same exercise" experiment.
- **Experiment: chip prompts (T6)** (2026-11-29; gpt-oss-20b, high; sent by hand via `POST /api/coach`; for this test only, a synthetic workout was logged today in the sandbox, Smith squat 3×5 @ 80 kg and cable row 2×10 @ 45 kg, then deleted, so the at-a-glance line read "1 session logged today"; 3 runs per version, 7–65 s).
  - **Weekly review.** Every version quoted the at-a-glance numbers correctly (3 of 7 days, 1663.3 kcal, protein at target 0 of 3), used the stated 0.9 kg change, and left the targets alone. Differences:
    - **Current (phase 1) text:** counted today's training 3 of 3, never called today a gap. One run misquoted the cable row as 10×10.
    - **Trimmed** ("Write my weekly review: what the logs show, wins, gaps in tracking, and one to three actions for next week."): counted today's training 3 of 3, but 2 of 3 listed today's not-yet-logged meals as a tracking gap.
    - **Trimmed + "of the last 7 completed days":** never called today a gap, but left today's training out in 3 of 3 ("not part of the week reviewed"). One run renamed the 23rd's squat "Smith machine squat".
    - **Trimmed + "Include any training logged today":** counted today's training 3 of 3, but 1 of 3 still called today's meals a gap, and one run invented a body-weight "target range".
    - **Result:** Weekly review first kept its phase 1 text; superseded by the simple chip plus T7 (see the experiments below).
  - **Meal idea** (nothing logged today, so the whole target was left).
    - **Current text** ("…Ask about missing constraints rather than guessing."): three questions in every run. 2 of 3 gave a meal; run 2 only asked.
    - **Trimmed text:** at most one question per run. 2 of 3 gave a meal; run 2 asked one question only. Run 3's remaining-macro arithmetic was right. Run 1 made up "350 kcal burned during today's workout".
    - **Result:** adopted (T6).
- **Experiment: weekly review without the weight-trend and targets sentences** (2026-11-29; gpt-oss-20b, high; today's synthetic workout logged again, then the sandbox DB restored from a backup; 3 runs per version).
  - **Normal data:** the current chip and the chip without "Do not infer a weight trend…" and "Do not change my calorie or macro targets…" both counted today's training 3 of 3, never called today a gap, changed no targets, and invented no weight trend. The targets sentence's only visible effect was a closing "your targets remain unchanged; let me know…" line (2 of 3).
  - **One weigh-in only** (8 of 9 deleted for this check): the data itself says "no trend can be computed (fewer than two weigh-ins in the window)". Both versions said there was no trend in 6 of 6 runs.
  - **Reading:** both sentences are redundant with the system rules and the data.
- **Experiment: today's meals line** (straight to LM Studio, same request shape; the simple chip "Write my weekly review: what the logs show, wins, gaps in tracking, and one to three actions for next week."). With training today and no meals, TODAY SO FAR says "Meals today: none logged yet." without the "(the day is in progress)" that the empty-day line has.
  - **Line as built:** 1 of 3 left today's training out of the week; none called today a gap. Earlier, via the API, the same chip called today a gap in 2 of 3.
  - **"Meals today: none logged yet (the day is in progress).":** today's training counted in 6 of 6; 1 of 6 still listed "no meals logged today" as a gap. One run also misread the 23rd's lifts as Smith squat and cable row.
  - **Reading:** the qualifier roughly halves the "today" slips for the simple chip, but the long chip still had none.
- **Not run:** several gpt-oss runs on the user's real-style question.

## Incidents

None.

## Open points for review

- ~~If history and listed equipment disagree, the model followed the history in the one run.~~ Done: T3 override sentence (see Differences). Re-run: it helps (2 of 3), but isn't reliable with gpt-oss-20b, and the swapped exercises inherit the barbell loads (see Verification). The replacement sentence didn't stop that either; prompt wording alone looks exhausted for this case with gpt-oss-20b. Changing the T2 prompt to "…on the same exercise" didn't help (see Verification); removing "Base loads on what I actually lifted" did, and was adopted (T2). Resolved: T3 is now its own section with a softer load bullet (see Differences). Known limitation: with gpt-oss-20b, a close replacement (Smith for barbell) usually keeps the old load.
