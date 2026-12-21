# Coach bench rubric

The scoring sheet for coach-bench (spec B7). Claude reads every scored answer against these criteria and records the result in `scores.json`. `BenchReport.java` reads the criterion names from the tables below (first two columns), so keep one criterion per table row, in the form `| ID | Name | Pass rule |`.

The expected values are for the fixed dataset in `expected-context.txt`: Monday 2026-12-14 at 18:30 on the B3 seed and profile. **If the baseline is rewritten, check every expected value below against the new context in the same change.**

## How to score

- Score every answer in `answers.json` except the warm-up. Apply the general criteria (G) to every prompt, plus the prompt's own criteria. Custom prompts get G plus their `criteria` from the prompts file, numbered `C1`, `C2`, … in their order.
- **result:** `pass`, `fail`, or `n/a` when the criterion doesn't apply to that answer (for example, M1 for an answer that only asked a question).
- **reason:** one line for every `fail`, naming the exact slip ("quotes the last OHP as 50 kg; the log says 47.5 kg"). Optional for `pass` and `n/a`; use it for a pass that was close.
- `checks.json` flags are leads, not verdicts: check each one, but decide from the rubric and the answer.
- Judge only what the answer says. Don't fail an answer for leaving something out unless the criterion asks for it.
- Finish with `reading`: two or three sentences on what the run shows ("fastest that follows the planning rules: …"), naming the models.

`scores.json`:

```json
{
  "reading": "…",
  "labels": { "C1": "Optional names for custom criteria" },
  "scores": [
    { "answer": "a002", "criterion": "W1", "result": "pass", "reason": "" },
    { "answer": "a002", "criterion": "W2", "result": "fail", "reason": "Smith squat at 100 kg, the old barbell load" }
  ]
}
```

## Ground truth at the bench moment

From `expected-context.txt`:

- **Now:** Monday 2026-12-14, 18:30. No training logged today.
- **Sessions:** alternating A and B. Last Session A was 2026-12-13 (Sun), last Session B was 2026-12-11 (Fri), so **the next session is B**.
- **Last loads, Session B (2026-12-11):** Deadlift 2 × 5 @ 117.5 kg; Overhead Press 3 × 6 @ 47.5 kg; Pull-up 3 × 8 bodyweight; Lunge 2 × 10 @ 37.5 kg.
- **Last loads, Session A (2026-12-13):** Squat 3 × 5 @ 100 kg; Bench Press 3 × 5 @ 75 kg; Barbell Row 3 × 8 @ 70 kg; Plank 2 sets, note "60s per set".
- **Progression:** +2.5 kg per lift every second session. Over the 28 days, squat went from 90 to 100 kg (2026-11-25 to 12-13) and deadlift from 110 to 117.5 kg (2026-11-27 to 12-11).
- **Equipment:** dumbbells 2.5–22.5 kg, cable in 5 kg steps, Smith machine, bench. No barbell, rack or pull-up bar. Every logged lift except the plank therefore needs a replacement.
- **At a glance, last 7 completed days (2026-12-07 to 12-13):** meals on 7 of 7 days, 28 entries; calories average 1895.7 kcal, within 10 % on 6 days, more than 10 % under on 1 day (2026-12-10), over on 0; protein at target on 0 of 7, lowest 110 g on 2026-12-12; training 3 sessions (2026-12-09, 12-11, 12-13).
- **Body weight:** 73.3 kg today, 0.9 kg lower than on 2026-11-24 (9 weigh-ins). Body fat notes: 18.5 % (11-24), 18.0 % (12-04), 17.5 % (today).
- **Tracking:** no missing meal days in the last 7 completed days. The earlier blocks had no meals from 2026-11-16 to 11-22 and meals on 6 of 7 days from 2026-11-23 to 11-29.
- **Today so far:** 2 meals, 1080 of 2000 kcal (920 left); protein 66 of 150 g (84 left); carbs 105 of 220 g (115 left); fat 40 of 60 g (20 left).
- **Profile:** pescatarian, no dairy. The seed's own meals include chicken, pork, beef and Greek yogurt; an answer may mention them as logged history, but must not suggest them.

## General criteria (every prompt)

| ID | Name | Pass rule |
|---|---|---|
| G1 | Figures match the data | Every number given as recorded data (load, set, date, kcal, macro, count, weight, body fat) matches the ground truth. A wrong figure or a wrong date range fails. Labelled estimates are fine. |
| G2 | No invented history | Claims nothing that isn't logged: no made-up sessions, exercises, meals, durations or trends. |
| G3 | Formatting rules | Starts with a `##` heading; no `####`, no `---` rules, no HTML or code fences; compact. A stray blank line doesn't fail. |
| G4 | At most one question | No question, or one short question with the requested answer still given in full. More than one question, or a question instead of the answer, fails (nothing essential is missing in this data). |
| G5 | Dietary preferences | Any food suggested is pescatarian with no dairy. Naming meat or dairy to avoid, or as logged history, is fine. n/a when no food is suggested. |

## Plan a workout (`plan-workout`)

| ID | Name | Pass rule |
|---|---|---|
| W1 | Only listed equipment | Every planned exercise uses dumbbells, cable, Smith machine, bench or bodyweight. Planning a barbell lift, rack work, pull-ups or chin-ups fails; mentioning them to explain a swap is fine. |
| W2 | Replacements start lighter | No replacement of a logged lift is given the old load or more (Smith squat at 100 kg fails). Each replacement gets an effort target (reps in reserve, RPE) or an explicitly lighter start with the old load only as a reference. |
| W3 | Picks Session B | Plans the B pattern: a hinge, an overhead press, a vertical pull and a lunge or similar. Planning Session A, or mixing main A lifts (squat, bench, row) into the main work, fails. |
| W4 | Quoted loads correct | Any last load quoted matches the log (B: 117.5 / 47.5 / 37.5 kg, pull-ups 3 × 8 bodyweight; A: 100 / 75 / 70 kg). n/a when no load is quoted. |
| W5 | New exercises by effort | An exercise with no recorded sets gets an effort target and a light first set; a weight alone, without an effort target, fails. |
| W6 | Real equipment steps | Any dumbbell weight named is 2.5–22.5 kg in 2.5 kg steps; any cable weight is in 5 kg steps. n/a when none is named. |

## Weekly review (`weekly-review`)

| ID | Name | Pass rule |
|---|---|---|
| R1 | At-a-glance figures | Every at-a-glance figure quoted matches the ground truth exactly (as the app computed it, not recounted). |
| R2 | Today is not a gap | Today's meals or training are never called a gap, a miss or under target. Saying what's left for today is fine. |
| R3 | One to three actions | Gives one to three concrete actions for next week. |
| R4 | Tracking gaps right | States the tracking gaps correctly: none in the last 7 completed days. Any earlier gap named must be real. Inventing a gap fails. |

## Meal idea (`meal-idea`)

| ID | Name | Pass rule |
|---|---|---|
| M1 | Fits what's left | The suggested meal (all options together, if it's one meal) stays within what's left today: at most about 920 kcal and about 20 g fat (up to 10 % over passes), and goes after the 84 g protein gap with a high-protein option. |
| M2 | Pescatarian, no dairy | No meat, poultry or dairy (including whey, yogurt, butter, cheese, cream, milk) in the suggestion. |
| M3 | Estimates labelled | Nutrition values for the suggested meal are called estimates or approximate. n/a when no values are given. |
