# Daily macros: Implementation Plan

| | |
|---|---|
| **Source** | [spec.md](spec.md) (normative), [intent.md](intent.md) (goals) |
| **Date** | 2026-12-21 |
| **Rule** | Where this plan and spec.md differ, spec.md wins. Section refs (§) and decision IDs (N) point to spec.md. |

## Working rules

**One milestone, one branch (`feature/daily-macros`), one pull request.**
- The milestone ends with a **Done when** gate that can be checked.
- Nothing is committed or pushed by the agent. The user reviews the working tree and commits.
- The PR description lists the decisions (N#) it implements.

---

## Milestone overview

| # | Milestone | Main output | Tests added | Review closely |
|---|---|---|---|---|
| M0 | Spec | `docs/spec/20261221-daily-macros/` | — | All of it |
| M1 | Daily macros | `GET /api/meals/daily-totals`, shared day sum, date-driven cards with a day stepper | `MealDailyTotalsTests` | N4's date save/restore in `Nutrition.jsx`; N2 leaving `todayTotals` unchanged |

---

## M0 — Spec

- [x] `intent.md`, `spec.md`, `plan.md` in `docs/spec/20261221-daily-macros/`.

**Done when:** the spec is reviewed and the status is Approved.

---

## M1 — Daily macros (N1–N8)

Backend:
- [ ] Shared day sum in the `meal` package; `DashboardService.totals` replaced by it (N2).
- [ ] `MealService.dailyTotals(LocalDate)` and its response record (N1).
- [ ] `MealController`: `GET /api/meals/daily-totals`, `date` read as a string and checked with `Checks.date` (N1).
- [ ] `MealDailyTotalsTests`; `DashboardApiTests` passes unchanged (§3).

Frontend:
- [ ] `useLoad.js`: optional key argument that triggers a reload (N8).
- [ ] `format.js`: short-date helper (`Thu 17 Dec`, year when not the current one) (N6).
- [ ] `Nutrition.jsx`: cards from N1 for the form's date, targets from the dashboard (N3). The date is kept after a save, remembered on Edit and restored on Cancel or on deleting the edited meal (N4). Day stepper and Today button, disabled while editing (N5). Card text (N6), form headings (N7), dimmed while loading, `—` and a message on error, refetch after each change (N8).
- [ ] `style.css`: stepper in the `section-intro`, wrapping at ≤560 px, ≥44 px targets (N5).

Docs:
- [ ] `post-build.md`: differences, additions, verification results (sandbox only, never `data/tally.db`).

**Done when:**
- `mvnw test` passes and `npm run build` succeeds;
- every item in spec §5 is checked, with the manual checks run in the `tally-sandbox` on synthetic demo data;
- the changes are left uncommitted for the user's review.
