# Coach tuning: Intent

Asked to plan a pull session, gpt-oss-20B filled a "recent max / last load" table with weights for exercises that were never logged (cable curl 25 kg, face pull 15 kg, "Pallof press last session"). It also gave a bench-press load to a squat. Its reasoning was one line, and LM Studio was running it at **low** reasoning effort. At **High** effort the same tracker data produced plans whose loads all matched real sets. So the context was fine; low effort skimmed it.

High effort exposed smaller problems:

- **Too many questions.** The *Plan a workout* chip ends with "Ask for any missing details before making assumptions". At High effort the model obeys that literally: 5 questions, then 4 more, before any plan. The system prompt already says "ask one focused follow-up", but the instruction in the user message wins.
- **Equipment is unknown in every chat.** Dumbbell range, cable increments and gym type aren't anywhere in what the model reads, so every new chat has to ask.
- **Small load slips.** One exercise's load was reused for another (rear-delt fly got the lateral-raise weight), and a weight was guessed for an exercise never done.
- **High effort isn't Tally's choice.** It's a per-model default in LM Studio's UI. `start.bat` can't set it (`lms load` takes load options only), and Tally doesn't send it, so a reinstall or another machine silently goes back to low effort.

[spec.md](spec.md) is the normative design and [plan.md](plan.md) the build plan. Where they disagree, spec.md wins. Phase 1 documents in [`../.initial/`](../.initial/) still apply, except where spec.md explicitly amends them.

**Guiding rule (unchanged): don't over-engineer.**

## Goals

- **Plans grounded in recorded loads, with the user's equipment.**
- **At most one question before a plan**, when something essential is missing.
- **Reasoning effort set by Tally**, not by whatever LM Studio happens to have saved.

## Constraints

- **No schema change.** Settings are key/value rows, so a new field is a new key.
- **Context stays small.** 14B/20B models get worse as the context grows; add one profile line, not a new section. A restructure of the workout context (per-exercise load table) was considered and dropped for this reason, and because High effort already finds the loads.
- **No new dependency.**

## Explicitly not in this change

Restructuring the tracker block, checking the model's answer for made-up numbers after the fact, matching exercise synonyms, a structured equipment list (free text is enough). Changing the other chips' wording was later brought in (spec T6): Meal idea and Weekly review were simplified, and the today meals line was qualified (T7).
