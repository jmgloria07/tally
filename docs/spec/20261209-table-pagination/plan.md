# Table pagination: Implementation Plan

| | |
|---|---|
| **Source** | [spec.md](spec.md) (normative), [intent.md](intent.md) (goals) |
| **Date** | 2026-12-09 |
| **Rule** | Where this plan and spec.md differ, spec.md wins. Section refs (§) and decision IDs (P) point to spec.md. |

## Working rules

**One milestone, one branch (`feature/table-pagination`), one pull request.**
- The milestone ends with a **Done when** gate that can be checked.
- Nothing is committed or pushed by the agent. The user reviews the working tree and commits.
- The PR description lists the decisions (P#) it implements, and calls out the API break (P2).

---

## Milestone overview

| # | Milestone | Main output | Tests added | Review closely |
|---|---|---|---|---|
| M0 | Spec | `docs/spec/20261209-table-pagination/` | — | All of it |
| M1 | Table pagination | Paged list endpoints, shared `Pager` + `usePagedList`, tab stats from the dashboard | `ListPagingApiTests`, `ChecksTest` | `usePagedList` (P6 edge cases), P7 refetch paths in `Workout.jsx` |

---

## M0 — Spec

- [x] `intent.md`, `spec.md`, `plan.md` in `docs/spec/20261209-table-pagination/`.

**Done when:** the spec is reviewed and the status is Approved.

---

## M1 — Table pagination (P1–P8)

Backend:
- [x] `common.PageResponse<T>` with a factory from `Page<E>` + mapper (P3).
- [x] `Checks.pageRequest(page, size)`; `clampLimit` removed; `MAX_LIST_LIMIT` → `MAX_PAGE_SIZE` (P1, P3).
- [x] `MealRepository`, `WeighInRepository`, `WorkoutRepository`: a `Page`-returning query, newest first; the dashboard's `List` queries untouched (P3).
- [x] `MealService`, `WeighInService`, `WorkoutService`: `page(Pageable)` returning `PageResponse<…Dto.Response>`, replacing `recent(int)` (P2).
- [x] The three controllers: `page`/`size` parameters instead of `limit` (P1).
- [x] `ChecksTest`, `ListPagingApiTests`; `MealAndWeighInApiTests` and `WorkoutApiTests` read `items` (§3).

Frontend:
- [x] `useLoad.js`: `reload()` (P8).
- [x] `usePagedList.js`: page, remembered size, stale-response guard, loading/error, past-the-end fallback, `refetch`, `firstPage` (P5, P6, P8).
- [x] `components/Pager.jsx` + `style.css`: position text, Prev/Next, rows-per-page select, hidden at `total ≤ 10`, wrap at ≤560 px, dimmed rows while loading (P5, P6).
- [x] `Nutrition.jsx`: paged meals, stats and targets from the dashboard, no `/api/settings` call, `sortMeals` removed (P4, P7).
- [x] `BodyMetrics.jsx`: paged weigh-ins, chart from `weightLast30`/`today`, `sortWeighIns` removed (P4, P7).
- [x] `Workout.jsx`: paged history, "of last 7" from `workoutDaysLast7`, create / edit / save-as-new / delete refetch per P7; `sortWorkouts` removed from `workoutDraft.js` (P4, P7).
- [x] Heading counts show `total` (P5).

Docs:
- ~~README: the Architecture diagram's browser `localStorage` box lists the rows-per-page choice alongside draft and chat.~~ Dropped by the user (post-build.md).
- [x] `post-build.md`: differences, additions, verification results (sandbox only, never `data/tally.db`).

**Done when:**
- `mvnw test` passes and `npm run build` succeeds;
- every item in spec §5 is checked, with manual checks run in the `tally-sandbox` with synthetic data (more rows than the old caps);
- the changes are left uncommitted for the user's review.
