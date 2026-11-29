# Coach tuning: Implementation Plan

| | |
|---|---|
| **Source** | [spec.md](spec.md) (normative), [intent.md](intent.md) (goals) |
| **Date** | 2026-11-28 |
| **Rule** | Where this plan and spec.md differ, spec.md wins. Section refs (§) and decision IDs (T) point to spec.md. |

## Working rules

**One milestone, one branch (`feature/coach-tuning`), one pull request.**
- The milestone ends with a **Done when** gate that can be checked.
- Nothing is committed or pushed by the agent. The user reviews the working tree and commits.
- The PR description lists the decisions (T#) it implements.

---

## Milestone overview

| # | Milestone | Main output | Tests added | Review closely |
|---|---|---|---|---|
| M0 | Spec | `docs/spec/20261128-coach-tuning/` | — | All of it |
| M1 | Coach tuning | Equipment setting, shared plan prompt, load rule, `reasoning_effort` | Settings API, profile/rule text, request body | Prompt wording (T2, T3) |

---

## M0 — Spec

- [x] `intent.md`, `spec.md`, `plan.md` in `docs/spec/20261128-coach-tuning/`.

**Done when:** the spec is reviewed and the status is Approved.

---

## M1 — Coach tuning (T1–T4)

- [x] `Settings`, `SettingsService`, `SettingsDto`: `equipment` key, default, validation (T1).
- [x] `CoachContextBuilder.systemPrompt`: `Equipment` profile line (T1).
- [x] `CoachPrompts.PLANNING_RULES`: T3 section (first built as sentences in `COACH_RULES`; see post-build.md).
- [x] `application.properties`, `LmStudioClient`: `LM_STUDIO_TIMEOUT`, default 10 minutes, non-positive rejected (T5, added after review).
- [x] `coachPrompts.js` `MEAL_IDEA_PROMPT`, used by `Coach.jsx` and `Nutrition.jsx`; `WEEKLY_REVIEW_PROMPT` simplified (T6, added after review).
- [x] `CoachContextBuilder`: today's meals line says the day is in progress (T7, added after review).
- [x] `LmStudioClient` + `application.properties`: `reasoning_effort` (T4).
- [x] `Goals.jsx`: Equipment textarea (T1).
- [x] `coachPrompts.js`; `Coach.jsx`, `Workout.jsx`, `Overview.jsx` import it (T2).
- [x] Tests from spec §3; existing callers of `new Settings(...)` and `new LmStudioClient(...)` updated.
- [x] README: Goals/coach description, LLM notes (T1, T4).
- [x] `post-build.md`: differences, verification results.

**Done when:**
- `mvnw test` passes and `npm run build` succeeds;
- every item in spec §5 is checked, with manual checks run in the sandbox (never against `data/tally.db`);
- the changes are left uncommitted for the user's review.
