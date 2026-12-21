# Daily macros: Post-build notes

| | |
|---|---|
| **Spec** | [spec.md](spec.md) (Approved) |
| **Plan** | [plan.md](plan.md), M1 |
| **Date** | 2026-12-21 |

## Differences from the spec

- **Repository query (N1).** The endpoint uses `MealRepository.findByMealDate(date)` rather than `findByMealDateBetweenOrderByMealDateDescIdDesc(date, date)`. The method already existed and nothing called it, and the order doesn't matter for a sum. There's still no new query.
- **Failure check in §5.** "With the server stopped" was checked by making the browser fail the `daily-totals` request (Chrome DevTools Protocol `Fetch.failRequest`, `ConnectionRefused`), not by stopping the server. `api.js` sees the same network error either way. Stopping the server partway through the scripted run would also have broken the steps after it.

Details the spec left open:

- **Types (N2).** `meal.MealTotals` (a record with `of(Collection<Meal>)`) is the shared sum. It keeps the `DoubleStream.sum()` the dashboard used, which uses compensated summation, so `todayTotals` doesn't change by even a rounding step. `MealDto.DailyTotals` is the N1 response. `DashboardService` maps `MealTotals` onto its existing `Macros`, so `DashboardDto` is unchanged.
- **Helpers (N6).** `format.js` gains `shortDay` (the one short-date format), `dayPhrase` (today / yesterday / `on <day>`) and `daysAfter`.

## Additions

- **Card text follows the numbers, not the stepper.** While a new day loads, the old numbers stay dimmed (N8), and their text still names *their* day. The numbers and their day switch together when the response arrives. On an error, the text names the requested day, next to `—`.
- **The arrows never move.** When hidden, the Today button keeps its space (`visibility: hidden`) and is disabled, so it's out of the tab order. Rapid clicks on ‹ › always land on the arrows.
- **Disabled stepper looks disabled.** While editing, the day label dims along with the buttons. The disabled buttons use the default cursor, not the global `wait` cursor, as the pager does.
- **Narrow cards (found during verification).** The number row doesn't wrap (`.stat-value`), so on a 360–390 px phone `2,345 kcal on Wed 17 Dec 2025` overflowed its card. In the Nutrition cards, the text now wraps under the number, and the date keeps to one line (non-breaking spaces), so it breaks as `kcal on` / `Wed 17 Dec 2025`.
- **Accessibility.** The stepper is a `role="group"` labelled "Day shown on the cards". The arrows have the labels "Previous day" / "Next day", and the day label is `aria-live="polite"`.
- **Extra tests** in `MealDailyTotalsTests`: a blank `date` gives `400`, the endpoint needs sign-in (`401`), and today's totals match `/api/dashboard`'s `todayTotals` field by field (N2).

## Verification

- `mvnw package` (all tests): 167 tests, 0 failures, 0 errors, including `MealDailyTotalsTests` (8). `DashboardApiTests` is unchanged and passes.
- `npm run build`: succeeds.
- **Sandbox.** A throwaway `data/sandbox-daily-macros`, seeded with `SeedDemoData` (76 meals over 21 days ending 2026-12-21), Discord off. The existing `data/sandbox` and the real `data/tally.db` were not opened. The first runs used the compiled classes plus the new `dist/`, because the real Tally held a lock on `tally.jar`. After the user stopped it, the final run used the packaged `tally.jar`.
- **Browser checks.** A headless Edge script (same CDP approach as `tally-screenshots`) ran 54 checks, all passing against the jar. Each card check compares all four cards with `GET /api/meals/daily-totals` for the same day:

| §5 item | Result |
|---|---|
| Opens on today, matches Overview | Cards = `daily-totals` = dashboard `todayTotals` (1,080 / 66 / 105 / 40); targets shown; label `Mon 21 Dec`; › disabled; Today hidden; heading `Log food` |
| ‹ / › / Today | ‹ → `yesterday`, ‹ again → `on Sat 19 Dec`, cards match; Today returns; arrow x-positions identical with Today shown and hidden |
| Typed dates | Future date → zeros, `on Fri 25 Dec`, › disabled; `2025-12-17` → `on Wed 17 Dec 2025` |
| Wording | `today`, `yesterday`, `on <day>`, year for 2025 |
| Backfill two meals | Date kept after each save, other fields cleared; total +444 kcal / +21 g protein |
| Edit / Cancel / Save / Delete | Edit → meal's day, stepper disabled, `Editing Fri 18 Dec`; Cancel → earlier day; Edit → Edit → Cancel → day before the first Edit; saving an edit keeps its date and the total moves +100; deleting the edited meal → earlier day |
| Headings | `Log food`, `Log food · Sun 20 Dec`, `Editing Fri 18 Dec` |
| Delete on another day | Shown day correct; the other day back to its original total |
| Rapid ‹ ×6 (15 ms apart) | Ends on `Tue 15 Dec` with its totals |
| Failure and recovery | `—` on all four cards, `Can't reach the Tally server…`, text names the requested day; the next date change recovers and clears the error |
| Cleared date field | Cards and heading show today, Today hidden, ‹ → yesterday |
| Tab switch | Back on Nutrition shows today |
| Phone | At 390 px the stepper wraps under the heading, buttons are 44 px, no horizontal overflow. No card overflows at 360, 390, 560, 700, 850, 1000, 1160, 1280 or 1440 px with the longest text |

## Incidents

- None affecting the feature. One thing noticed in passing, not changed: `backend/target/classes/static/assets` keeps old hashed bundles from earlier builds, because Maven copies `dist/` without cleaning the target, so the jar carries them. That's harmless (only the newest are referenced by `index.html`), and it predates this change.
