# Daily macros: Requirements & Design Spec

| | |
|---|---|
| **Status** | Approved |
| **Source** | [intent.md](intent.md) |
| **Plan** | [plan.md](plan.md) |
| **Amends** | [`../.initial/spec.md`](../.initial/spec.md) §7.2 (new endpoint), §9.5 (Nutrition stat cards show today); [table pagination](../20261209-table-pagination/spec.md) P4 (Nutrition's cards use `todayTotals`) |
| **Date** | 2026-12-21 |

This is the normative design for showing any day's macro totals on the Nutrition tab. **Where this spec and intent.md disagree, this spec wins.** Where it disagrees with an earlier spec, this spec wins only on the points listed under **Amends**.

Decisions use the prefix **N** (for "nutrition"). Code comments cite them as in earlier specs, e.g. `// see N1`.

---

## Contents

1. [Design decisions](#1-design-decisions)
2. [Scope](#2-scope)
3. [Testing](#3-testing)
4. [Decision index](#4-decision-index)
5. [Acceptance checklist](#5-acceptance-checklist)

---

## 1. Design decisions

### API

**N1. `GET /api/meals/daily-totals?date=YYYY-MM-DD` returns one day's totals.**
```json
{ "date": "2026-12-17", "calories": 2140.0, "proteinG": 151.5, "carbsG": 210.0, "fatG": 72.3 }
```
- The sums of every meal whose `mealDate` is `date`, each rounded to one decimal place as `todayTotals` is. A day with no meals returns zeros, not `404`.
- `date` is required, but the controller declares it `@RequestParam(required = false) String date` and checks it with `Checks.date(value, "Date")`. Spring's own required-parameter check would throw `MissingServletRequestParameterException`, which `ApiErrorHandler` doesn't map, so it would come back as a 500. With the check in `Checks.date`, a missing or blank value → `400` `{"error": "Date is required"}`, and an unparsable one → `400` `{"error": "Date must be a valid date (YYYY-MM-DD)"}`. Those are the same messages a meal's own date gets.
- Any date is accepted, including future ones. Future-dated rows are left out of the dashboard's weekly figures (phase 1 I3), but here the caller asked for that exact day, so they're included.
- It lives in the `meal` package (`MealController` → `MealService`) and reuses `MealRepository.findByMealDateBetweenOrderByMealDateDescIdDesc(date, date)`, so no new query.
- **Why a new endpoint and not `?date=` on `/api/dashboard`:** the dashboard also returns weekly averages, the weight chart and recent activity, none of which depend on the chosen day. Recomputing them on every arrow click is waste, and it would blur what the dashboard is for (the Overview). **Why required, with no default to today:** the only caller always sends a date, so a default would only hide a frontend bug.

**N2. One place sums a day's meals.**
- The summing and rounding that `DashboardService.totals` does privately today moves into the `meal` package. Both `DashboardService` (for `todayTotals`) and N1 use it.
- `DashboardDto` and the `/api/dashboard` response don't change.
- **Why:** the same day must show the same numbers on Overview and on Nutrition. Two copies of the sum would drift (CLAUDE.md: avoid duplicated business logic).

### Frontend

**N3. The form's date is the day the cards show.**
- The four stat cards show N1's totals for the "Log food" form's `mealDate`. Targets still come from `/api/dashboard` (P4). Only today's targets exist, so a past day is compared against them, with no note on the cards (intent, Constraints).
- The form's date starts as the browser's local date (`todayLocal()`), as it already does. **Behaviour change:** under P4 the cards used the server's "today". The browser and the server only disagree when the phone and the PC are in different time zones, and the form already used the browser's date.
- **Shown day:** `shownDate = form.mealDate || todayLocal()`. While the date field is empty (cleared on desktop), the shown day is today. The cards (N3), the stepper and the Today button (N5), the card text (N6), the form heading (N7) and the fetch (N8) all work from `shownDate`, never from `form.mealDate` directly. So ‹ on an empty field steps back from today, and Today stays hidden. The form's `required` attribute still blocks saving with an empty date.
- **Why the form's date and not a separate picker:** when backfilling a day, the day you're adding meals to is the day you want to see, and it needs no second date control. The risk is logging a meal to a day you were only looking at. N5 and N7 address it.

**N4. The date stays put; Edit and Cancel save and restore it.**
- **After a save** (create or edit), the form clears every field **except** the date. Backfilling three meals for one day means choosing that day once. This replaces resetting to today.
- **Edit** sets the date to the meal's date (as it does now), so the cards show that meal's day. The date shown before Edit is remembered **only when Edit starts from new-entry mode**. Clicking Edit on another meal while already editing keeps the date remembered the first time, so Cancel still goes back to where you were before any editing.
- **Cancel**, and deleting the meal being edited, restore the remembered date. **Saving** an edit keeps the edited meal's date, so the cards show the day that just changed.
- The date resets to today whenever the tab mounts. Tabs unmount when you leave them (phase 1 §9.2), so switching tabs or reloading starts on today. Nothing goes in `localStorage`.
- **Why not remember the day:** coming back days later still set to an old date makes logging to the wrong day more likely.

**N5. A day stepper in the section heading.**
- On the right of the "Nutrition" `section-intro`, above the cards:
  ```
  ‹   Thu 17 Dec   ›   Today
  ```
- ‹ and › move the form's date back or forward one day. › is disabled when the date is today or later. A future date can still be typed into the date field (N1), but the arrows are for looking back.
- **Today** sets the date to today. It's shown only when the date isn't today.
- **While editing a meal, the stepper is disabled.** Stepping would change the edited meal's date without the user meaning to. The date field in the form still works, as it does now.
- At phone width (≤560 px, phase 1 §9.9) the stepper wraps onto its own line under the heading. Buttons keep the ≥44 px tap targets (§9.4).
- **Why in the heading row:** it changes what the cards show, so it sits with them, not inside the form.

**N6. Card wording names the day.**
- The text under each card's number reads `kcal today` / `g today`, `kcal yesterday` / `g yesterday`, or `kcal on Thu 17 Dec` / `g on Thu 17 Dec` for any other day, future days included.
- One short-date format is used across the tab (N5, N6, N7): weekday, day, month, e.g. `Thu 17 Dec`. The year is added only when it isn't the current year: `Wed 17 Dec 2025`. It's always in English, matching the rest of the UI. A single helper in `format.js` produces it.
- "Today" and "yesterday" are relative to the browser's local date (N3).

**N7. The form heading says which day a new meal goes to.**
- New entry: `Log food` when the date is today, `Log food · Thu 17 Dec` otherwise.
- Edit: `Editing Thu 17 Dec`, replacing `Editing 2026-12-17`.
- **Why:** the date can now stay on a past day (N4), so the heading points it out before you save. This makes logging to the wrong day less likely, but it doesn't make it impossible. The meals table keeps its ISO dates.

**N8. Loading, errors and refresh.**
- The cards fetch N1 whenever the shown date changes, on mount, and after sign-in (`authEpoch`).
- **Stale responses:** only the response for the latest date is applied. Typing a year digit by digit (0002 → 2026) or clicking ‹ quickly sends several requests, and earlier answers that arrive late are dropped.
- **Loading:** the previous numbers stay on screen, dimmed with the existing `refreshing` style, until the new ones arrive. The first load shows `0` as the cards do now.
- **Errors:** a failed request shows `—` on the cards and the message in a `form-message error` line under them. A 401 is left to the login overlay (phase 1 §9.3).
- **After a change:** every successful create, edit or delete refetches the shown day's totals, as well as the dashboard (P7), even if the meal belongs to another day. That's one small request, and it's simpler than working out which day was affected.
- **How:** `useLoad` gets an optional third argument, a key. When the key changes, it loads again. Its existing cancel-on-rerun guard already drops stale responses. Nutrition passes the shown date as the key. Existing callers don't pass a key, so they're unaffected.
- **Why extend `useLoad` and not write a new hook:** it already handles reload, 401s, keeping data while reloading, and stale responses. A key is the one missing piece.

---

## 2. Scope

### In scope
The N1 endpoint in `MealController` and `MealService`, and the N2 shared sum used by `DashboardService`. In the frontend: `useLoad.js` (N8), `format.js` (the N6 helper), `Nutrition.jsx` (N3–N8) and `style.css` (N5). Tests (§3).

### Out of scope (do not build)
Everything under "not in this change" in [intent.md](intent.md). The README doesn't describe the Nutrition cards, so it doesn't change. The earlier specs stay as dated snapshots; the **Amends** row records the change.

### Non-functional requirements

| Area | Requirement |
|---|---|
| Footprint | No schema change, no sample-DB change, no new dependency. |
| Queries | One query per N1 request, using `idx_meals_date`. It's the same query the dashboard already runs over a 7-day range. |
| Compatibility | Additive: one new `GET` endpoint. `/api/dashboard` is unchanged. |
| Storage | Nothing new in `localStorage` (N4). |

---

## 3. Testing

**Backend.** A new `MealDailyTotalsTests` (extends `IntegrationTest`):
- Several meals on one day → the four sums, and `date` echoed back.
- Meals on the days before and after → left out.
- A day with no meals → `200` with all four values `0`.
- Sums are rounded to one decimal place (e.g. 10.04 + 10.04 g protein → `20.1`).
- A future date with a meal → that meal is counted.
- No `date` → `400` `Date is required`. `date=2026-13-40` → `400` `Date must be a valid date (YYYY-MM-DD)`.

`DashboardApiTests` must still pass unchanged after `DashboardService` switches to the shared sum (N2).

**Frontend.** No test runner (phase 1 §12; none is added). Checked by hand in the `tally-sandbox` with synthetic demo data, using the checklist in §5. Results go in `post-build.md`.

---

## 4. Decision index

| # | Topic | Decision | Date |
|---|---|---|---|
| N1 | Endpoint | `GET /api/meals/daily-totals?date=`; `date` required; zeros for an empty day; future dates allowed | 2026-12-21 |
| N2 | Shared sum | One summing and rounding routine in `meal`, used by N1 and the dashboard's `todayTotals` | 2026-12-21 |
| N3 | Shown day | `shownDate = form.mealDate \|\| today`, used by N5–N8; compared against today's targets | 2026-12-21 |
| N4 | Date persistence | Kept after a save; the first Edit remembers it and Cancel restores it; today on every mount; no `localStorage` | 2026-12-21 |
| N5 | Day stepper | `‹ date › Today` in the section heading; › stops at today; disabled while editing | 2026-12-21 |
| N6 | Card wording | today / yesterday / `on Thu 17 Dec`; one short-date helper | 2026-12-21 |
| N7 | Form heading | `Log food · <day>` when not today; `Editing <day>` | 2026-12-21 |
| N8 | Loading and refresh | Refetch on date change, sign-in and after each change; stale responses dropped; old values dimmed; `—` on error; `useLoad` key | 2026-12-21 |

---

## 5. Acceptance checklist

- [x] `GET /api/meals/daily-totals?date=` returns a day's totals per N1, with `400`s for a missing or invalid date.
- [x] `mvnw test` passes, including `MealDailyTotalsTests` and the unchanged `DashboardApiTests`; `npm run build` succeeds.
- [x] In the sandbox: on opening Nutrition, the cards show today and match Overview.
- [x] ‹ steps back a day at a time and the cards match that day's meals in the table. › is disabled on today. **Today** appears only off today, and returns to it.
- [x] Typing a date into the form changes the cards. A future date with no meals shows zeros and `on <day>`.
- [x] The card text reads `today`, `yesterday` and `on <day>` correctly. A date in an earlier year shows the year.
- [x] Logging two meals for a past day: the date stays on that day after the first save, and the cards add each meal.
- [x] Edit on a meal from another day: the cards switch to it, and the stepper is disabled. Cancel restores the earlier date. Saving the edit keeps the meal's date and updates the cards. Deleting the meal being edited restores the earlier date.
- [x] Edit on a meal from one day, then Edit on a meal from another day, then Cancel: the date goes back to the day shown before the first Edit.
- [x] With the date field cleared (desktop): the cards and the heading show today, Today is hidden, and ‹ steps to yesterday.
- [x] The form heading reads `Log food` on today, `Log food · <day>` on another day, and `Editing <day>` in edit mode.
- [x] Deleting a meal on another day than the one shown leaves the cards correct.
- [x] Clicking ‹ quickly several times ends on the last day clicked, with its totals.
- [x] With the server stopped, changing the date shows `—` and an error. After restarting, changing the date again recovers.
- [x] Switching tabs and back shows today.
- [x] The stepper wraps cleanly at phone width.
