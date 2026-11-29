# Coach tuning: Requirements & Design Spec

| | |
|---|---|
| **Status** | Approved |
| **Source** | [intent.md](intent.md) |
| **Plan** | [plan.md](plan.md) |
| **Amends** | [`../.initial/spec.md`](../.initial/spec.md) §4.3 (settings keys), §7.3 (validation table), §7.4 (Settings shape), §8.3 (request body, chat timeout), §8.7 (timeout message), §8.4 (system prompt sections: new PLANNING A WORKOUT section; TODAY SO FAR meals line; user profile; *Weekly review*, *Plan a workout* and *Meal idea* chips and the Overview "Plan my next workout" chip), §9.6 (Goals: 5 free-text fields) |
| **Date** | 2026-11-28 |

This is the normative design for tuning the coach after the gpt-oss made-up-loads report. **Where this spec and intent.md disagree, this spec wins.** Where it disagrees with the phase 1 spec, this spec wins only on the points listed under **Amends**.

Decisions use the prefix **T** (for "tuning"). Code comments cite them as in phase 1, e.g. `// see T1`.

---

## Contents

1. [Design decisions](#1-design-decisions)
2. [Scope](#2-scope)
3. [Testing](#3-testing)
4. [Decision index](#4-decision-index)
5. [Acceptance checklist](#5-acceptance-checklist)

---

## 1. Design decisions

**T1. An `equipment` setting, shown in the user profile.**
- New settings key `equipment`, default `""` (§4.3). API field `equipment` in the Settings shape (§7.4), optional, trimmed, ≤1000 characters (§7.3). A `PUT` without it stores `""`, so an older client doesn't fail.
- The USER PROFILE block gets one line after `Injuries / limitations`, with the same formatting rules (multi-line values indented two spaces, empty → `(not provided)`):
  ```
  Injuries / limitations: (not provided)
  Equipment: Condo gym: dumbbells 2.5–22.5 kg, cable in 5 kg steps, Smith machine, bench
  Coaching style: ...
  ```
- Goals & Preferences gets a textarea "Equipment you train with" in the *Preferences & limitations* panel (§9.6 now lists 5 free-text fields).
- **Why:** equipment rarely changes, and without it the model has to ask every chat. **Why free text:** the model reads text anyway, and a structured list would be more UI for no better answer. **Why no schema change:** `settings` is key/value (§4.2), and defaults live in code.

**T2. One shared, leaner workout-planning prompt.**
- The *Plan a workout* chip (Coach tab), the Workout tab's "Review with AI coach" button and the Overview "Plan my next workout" chip all send:
  > Help me plan my next workout based on my recent sessions and my equipment. If something essential is missing, ask one short question; otherwise give the plan.
- The text lives once, in `frontend/src/coachPrompts.js` (`PLAN_WORKOUT_PROMPT`); the three call sites import it. Chip labels are unchanged.
- **Why:** "Ask for any missing details before making assumptions" overrode the system rule "ask one focused follow-up"; at High effort it produced two rounds of 4–5 questions. "ask one short question" now matches `COACH_RULES`. **Why the Overview chip too:** its wording ("If the data is incomplete, ask me what you need") invites the same pattern, and three spellings of one request had already drifted. **Why no "Base loads on what I actually lifted":** phase 1's sentence, kept in the first T2 draft, is a user-message instruction that overrode the T3 planning rules: gpt-oss-20b gave Smith and cable replacements the old barbell loads. Without it, replacements started lighter or by effort in 2 of 3 runs (1 of 3 with it) and got reps-in-reserve targets in 3 of 3 (1 of 3). With equipment that matches the history, loads stayed grounded in the log, because `COACH_RULES` already says "Recommend loads based on the user's recorded performance" (post-build.md).

**T3. A `PLANNING A WORKOUT` section in the system prompt.** New constant `CoachPrompts.PLANNING_RULES`, placed between `COACH_RULES` and READING THE TRACKER DATA. `COACH_RULES` itself is unchanged.
```
PLANNING A WORKOUT

- When equipment is listed in the profile, plan only with that equipment. It overrides any equipment implied by past exercises: replace those with the closest exercise the listed equipment allows.
- Never carry a load over from an unrelated exercise. For a replacement of a logged exercise, use the old load only as a reference: start lighter and give an effort target (for example, 2–3 reps in reserve).
- For an exercise with no recorded sets, give an effort target (for example, 2–3 reps in reserve) and a light first set instead of a weight.
```
- **Why:** these are the two load slips seen at High effort (the rear-delt fly got the lateral-raise weight; a Smith row with no history got 30–35 kg), and T1 is only useful if the model is told to respect it.
- **Why "overrides … implied by past exercises":** in the end-to-end run the history held barbell lifts while Equipment listed none; the model followed the history and planned barbell work. History and equipment really do disagree after a gym change.
- **Why a section of its own:** as extra sentences at the end of the `COACH_RULES` paragraph, gpt-oss-20b followed the equipment rule in 6 of 9 runs; as bullets in their own section, in 6 of 6 (post-build.md).
- **Why "use the old load only as a reference":** stricter wording ("a replacement is a different exercise: … not the old load") didn't stop the model from giving a Smith squat the barbell load, and it dropped effort targets. The softer wording still doesn't make it start lighter, but it added a reps-in-reserve target in 2 of 3 runs. **Known limitation:** with gpt-oss-20b, a close replacement usually keeps the old load.

**T4. Tally sends `reasoning_effort` with every chat request.**
- New property `tally.lm-studio.reasoning-effort`, default `high`, overridable with the environment variable `LM_STUDIO_REASONING_EFFORT`. The chat request body (§8.3) carries `"reasoning_effort": "<value>"`, unless the value is `off` (any case) or blank, in which case the field is left out.
  ```json
  { "model": "<resolved>", "messages": [...], "temperature": 0.55, "stream": false, "reasoning_effort": "high" }
  ```
- The value is passed through as is (LM Studio accepts `low`, `medium`, `high`); Tally doesn't validate it.
- `start.bat` is unchanged.
- **Why:** LM Studio 0.4.8+ accepts `reasoning_effort` on `/v1/chat/completions`. Sending it makes the coach's quality Tally's choice instead of an LM Studio UI default that a reinstall resets. **Why High:** at low effort gpt-oss skimmed the tracker data and made up loads; High read it correctly. **Why an escape hatch:** older LM Studio versions, or a model that rejects the field. **Why `off` and not just blank:** on Windows, `set X=` (cmd) and `$env:X = ""` (PowerShell) delete the variable instead of setting it empty, so the `high` default would come back. **Cost:** replies take longer, so the chat timeout is raised and made configurable (T5).
- Only the coach calls `LmStudioClient.chat()`, so Discord ingest isn't affected.

**T5. The chat timeout is configurable, default 10 minutes.**
- `tally.lm-studio.timeout=${LM_STUDIO_TIMEOUT:10m}` (was a fixed `180s`, §8.3). It takes a Spring duration (`300s`, `10m`). A zero or negative value stops startup with a message naming `LM_STUDIO_TIMEOUT`. The model-list (5 s), health (2 s) and connect (5 s) timeouts are unchanged.
- The 504 message (§8.7) becomes "The model took longer than <timeout>. Try a shorter question, or raise LM_STUDIO_TIMEOUT for a slower model."
- **Why:** at high reasoning effort (T4), qwen3.8-27b missed 180 s on all three runs of the shared plan prompt, with no answer at all. **Why 10 minutes:** the user's choice. Tally is single-user and a coach request blocks only its own thread, so a long wait costs nothing but the wait. **Why an env var:** like `LM_STUDIO_REASONING_EFFORT`, so it can change per model without editing files.

**T6. Simple chip prompts: Meal idea and Weekly review.**
- The *Meal idea* chip (Coach tab) and the Nutrition tab's **Ask for a meal idea** button send: "Suggest a meal that fits what's left of today's targets and my dietary preferences." The phase 1 sentence "Ask about missing constraints rather than guessing." is dropped. The text lives once, as `MEAL_IDEA_PROMPT` in `frontend/src/coachPrompts.js`, imported by both, as in T2.
- The *Weekly review* chip sends: "Write my weekly review: what the logs show, wins, gaps in tracking, and one to three actions for next week." It lives in `coachPrompts.js` as `WEEKLY_REVIEW_PROMPT`, so every canned coach prompt is in one file.
- **Why Meal idea:** the same over-asking pattern as T2. With the sentence, gpt-oss-20b asked three questions in every run, and one run gave no meal at all. Without it, no run asked more than one question. Both versions gave a meal in 2 of 3 runs. The system rule "ask one focused follow-up" still applies.
- **Why Weekly review:** the user wants simple chips, and the rest of phase 1's text repeats the system prompt or the data. "Start from the 'at a glance' summary…", "Include any training logged today" and the targets sentence are system rules. For fewer than two weigh-ins the data says "no trend can be computed"; with the weight and targets sentences removed, no run invented a trend or changed a target, even with one weigh-in. **Cost:** the simple text slipped on today more often: today's meals called a gap, or today's training left out. That happened in 3 of 6 runs with the old today line and 1 of 6 with T7, against 0 of 6 for the long text. Both slips are minor, and the user accepted that trade. Wording the chip around the slips didn't work: "of the last 7 completed days" dropped today's training in 3 of 3 runs (post-build.md).

**T7. Today's meals line says the day is in progress.**
- In TODAY SO FAR, when training is logged today but no meals, the line reads `Meals today: none logged yet (the day is in progress).` It used to be `Meals today: none logged yet.` (§8.4). The empty-day line already had the qualifier; the training line is unchanged.
- **Why:** the weekly-review slips that the simple chip (T6) showed happened on this line. With the qualifier, today's meals were called a gap in 1 of 6 runs instead of 2 of 3. It also covers questions the user types without a chip, which never had the chip's extra rules.

---

## 2. Scope

### In scope
`settings` (T1), `CoachContextBuilder.systemPrompt` (T1), `CoachPrompts.PLANNING_RULES` (T3), `LmStudioClient` and `application.properties` (T4, T5), `Goals.jsx` (T1), `coachPrompts.js`, `Coach.jsx`, `Workout.jsx`, `Overview.jsx` (T2), `coachPrompts.js`, `Coach.jsx` and `Nutrition.jsx` chip prompts (T6), `CoachContextBuilder` today meals line (T7), README sections that describe the coach and settings.

### Out of scope (do not build)
Everything under "not in this change" in [intent.md](intent.md). Also the phase 1 spec text itself: it stays a dated snapshot, and the **Amends** row records the change.

### Non-functional requirements

| Area | Requirement |
|---|---|
| Footprint | No new dependency, no schema change, no sample-DB change. |
| Context size | The system prompt grows by one profile line and one short section; the tracker block is unchanged. |
| Compatibility | A settings `PUT` without `equipment` still succeeds. `LM_STUDIO_REASONING_EFFORT=off` restores the old request body; `LM_STUDIO_TIMEOUT=180s` restores the old timeout. |

---

## 3. Testing

- `SettingsApiTests`: defaults include `"equipment": ""`; a `PUT` stores and returns `equipment`; a `PUT` without it stores `""`; more than 1000 characters → 400 naming "Equipment".
- `CoachContextBuilderTest`: the profile block shows a multi-line `Equipment` value indented, in order after Injuries / limitations; the system prompt contains the T3 section, between the coach rules and READING THE TRACKER DATA; with training and no meals today, TODAY SO FAR shows the T7 line.
- `LmStudioClientTest`: the request body carries `"reasoning_effort": "high"` when configured, and has no `reasoning_effort` field when `off` or blank; a slow reply fails with 504 and the T5 message; a zero or negative timeout is rejected at construction.
- Manual, in the sandbox (never `data/tally.db`): save Equipment in Goals and see it in Coach → View context; all three workout prompts fill the new text; with the LM Studio UI default set to low, confirm the request makes gpt-oss reason at length; with Qwen3 14B, confirm the field causes no error. Results go in `post-build.md`.

---

## 4. Decision index

| # | Topic | Decision | Date |
|---|---|---|---|
| T1 | Equipment | Free-text `equipment` setting, shown in USER PROFILE after Injuries / limitations | 2026-11-28 |
| T2 | Plan prompt | One shared prompt for the three workout-planning entry points; ask at most one short question | 2026-11-28 |
| T3 | Planning rules | Own system-prompt section: listed equipment wins over what history implies; old load only a reference for a replacement; effort target for unrecorded exercises | 2026-11-28 |
| T4 | Reasoning effort | `reasoning_effort` sent per request, default `high`; `off` or blank omits it | 2026-11-28 |
| T5 | Chat timeout | `LM_STUDIO_TIMEOUT`, default 10 minutes; non-positive rejected at startup | 2026-11-29 |
| T6 | Other chips | Simple Meal idea and Weekly review prompts; Weekly review keeps only its sections | 2026-11-29 |
| T7 | Today's meals line | `Meals today: none logged yet (the day is in progress).` | 2026-11-29 |

---

## 5. Acceptance checklist

- [x] Goals & Preferences saves and reloads an Equipment value (verified through the API; the textarea by build only); a fresh DB still has an empty `settings` table.
- [x] Coach → View context shows `Equipment:` in USER PROFILE and the T3 PLANNING A WORKOUT section after the coach rules.
- [x] The Coach chip, the Workout button and the Overview chip all fill the T2 prompt (by code and build; not clicked).
- [x] The chat request carries `reasoning_effort: high` by default and omits it when `LM_STUDIO_REASONING_EFFORT` is `off`.
- [x] `mvnw test` passes; `npm run build` succeeds.
- [x] README describes the Equipment field and the reasoning-effort setting.
- [x] README describes the `LM_STUDIO_TIMEOUT` setting and its 10-minute default.
- [x] The Meal idea chip, the Nutrition tab's meal-idea button and the Weekly review chip send the T6 text.
- [x] With training and no meals today, TODAY SO FAR shows the T7 line.
