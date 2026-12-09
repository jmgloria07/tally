# Table pagination: Post-build notes

| | |
|---|---|
| **Spec** | [spec.md](spec.md) (Approved) |
| **Plan** | [plan.md](plan.md), M1 |
| **Date** | 2026-12-09 |

## Differences from the spec

- **README not changed (spec §5, plan "Docs"); dropped by the user.** The only place the README lists what the browser stores is the Architecture diagram's `localStorage` box, and the iPhone note about Safari clearing site storage. Adding the rows-per-page choice to either is detail the README doesn't need: losing it only resets a list to its default size.

Details the spec left open:

- **Repository method names.** The page queries are `findPageByOrderBy<Date>DescIdDesc(Pageable)` returning `Page<…>`, next to the existing `findAllBy…` `List` queries the dashboard uses (P3).
- **Services.** `recent(int)` became `page(Pageable)`; nothing else called `recent`.
- **`Checks.DEFAULT_PAGE_SIZE`** (20) is a named constant next to `MAX_PAGE_SIZE`.

## Additions

- `usePagedList` also returns `refreshing` (loading while items are already on screen), which the tabs use to dim the list (P6). Not in P8's list of returned values.
- `select` joins `button`, `input` and `textarea` in the global `font: inherit` and `:focus-visible` rules, for the rows-per-page choice.
- Disabled pager controls use the default cursor: the global `button:disabled` rule shows `wait`, which is wrong for Prev on the first page.

## Verification

- `mvnw test`: 152 tests, 0 failures, 0 errors, including `ListPagingApiTests` (6 cases × 3 endpoints) and `ChecksTest` (3). `MealAndWeighInApiTests` and `WorkoutApiTests` updated to the envelope.
- `npm run build`: succeeds.
- **Sandbox, API.** `tally.jar` from this branch, on a throwaway `data/sandbox-paging` (the existing `data/sandbox` and the real `data/tally.db` were not opened), Discord off. 170 synthetic meals, 110 weigh-ins and 110 workouts created through the API, all above the old caps:

| Request | Result |
|---|---|
| `GET /api/meals` | `total` 170, 20 items, newest first; keys exactly `items`, `total` |
| `GET /api/meals?page=8&size=20` | 10 items, ending with the oldest meal |
| `GET /api/meals?page=99&size=20` | 0 items, `total` 170 |
| `GET /api/weigh-ins?page=5&size=20`, `GET /api/workouts?page=10&size=10` | last pages, reaching the oldest rows |
| `GET /api/workouts?size=600` | clamped: all 110 |
| `page=-1` / `page=abc` | `400` `Page must be 0 or more` / `Invalid value for page` |
| `?limit=5` | ignored: default first page |
| `GET /api/dashboard` | `todayTotals`, `workoutDaysLast7` and 30 weight points present for the tabs |

- **Sandbox, UI.** No browser could be driven in this session. The user reviewed the UI in the same sandbox at `http://localhost:8766` and accepted the build; the UI items of spec §5 are ticked on that acceptance, not on item-by-item results.

## Incidents

None.
