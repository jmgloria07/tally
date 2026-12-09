# Table pagination: Requirements & Design Spec

| | |
|---|---|
| **Status** | Approved |
| **Source** | [intent.md](intent.md) |
| **Plan** | [plan.md](plan.md) |
| **Amends** | [`../.initial/spec.md`](../.initial/spec.md) I5 (workout history size), §7.2 (list endpoints and the `limit` clamp), §7.4 (list response shape), §9.2 (refetch after a mutation; data per tab), §9.4 *History* (paged), §9.5 (list updated by refetch), §9.8 (Body Metrics chart source) |
| **Date** | 2026-12-09 |

This is the normative design for paging the three history lists. **Where this spec and intent.md disagree, this spec wins.** Where it disagrees with the phase 1 spec, this spec wins only on the points listed under **Amends**.

Decisions use the prefix **P** (for "pagination"). Code comments cite them as in phase 1, e.g. `// see P1`.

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

**P1. Server-side paging with `page` and `size`.**
- `GET /api/meals`, `GET /api/weigh-ins` and `GET /api/workouts` take `?page=<n>&size=<n>`. They replace `?limit=`, which is removed. An unknown query parameter is ignored, so an old `?limit=` call gets the first page at the default size.
- `page` is **0-based**, default `0`. A negative value → `400` with `{"error": "Page must be 0 or more"}`. A non-integer → `400` `"Invalid value for page"` (the existing `MethodArgumentTypeMismatchException` mapping).
- `size` defaults to **20** and is clamped to **1..500**, as `limit` was. Clamped, not rejected: a client asking for too much still gets a valid page.
- A `page` past the end returns `200` with an empty `items` and the real `total` (P2), never `404`.
- Order is unchanged: newest first, `ORDER BY <date> DESC, id DESC` (§7.2). The `id` tie-break makes the order total, so a row never appears on two pages or on none while nothing changes.
- **Why server-side:** the defect is that rows past the cap are unreachable, and slicing the already-capped list in the browser would leave it in place. **Why `page`/`size` and not `limit`/`offset`:** it maps directly onto Spring Data's `PageRequest.of(page, size)`, whose `Page` already carries the total, and the UI only ever moves by whole pages. `limit`/`offset`'s advantage, keeping old `?limit=` calls meaningful, is moot once P2 changes the response shape. **Why not keyset (cursor) paging:** pages that stay stable under inserts and fast skipping on huge tables don't matter for one user's few thousand SQLite rows, and keyset makes "of 412" and *Prev* awkward. **Why 0-based:** it is Spring Data's convention, so no off-by-one translation in the service; the UI shows 1-based positions anyway (P5).
- **Known limitation:** offsets drift if a row is added or deleted elsewhere (another device, Discord ingest) between two page loads, so one row may be skipped or repeated until the next fetch. Acceptable for a single user.

**P2. List responses are an envelope `{items, total}`.**
```json
{ "items": [ { "id": 41, "mealDate": "2026-12-08", "food": "Rice", "...": "..." } ], "total": 412 }
```
- `items` holds the page, in the order of P1, each item in the existing Meal / WeighIn / Workout shape (§7.4). `total` is the number of rows in the whole table.
- **This is a deliberate breaking change** to the three endpoints (the bare array is gone). Approved for this feature: the only consumer is the frontend in the same jar. The coach, the dashboard and Discord ingest read repositories, not these endpoints.
- **Why an envelope and not an `X-Total-Count` header on a bare array:** `api.js` returns parsed JSON only, so a header would mean widening it for one caller, and the envelope is plainer to read and test.

**P3. One shared paging building block in the backend.**
- `common.PageResponse<T>(List<T> items, long total)` record, with a static factory taking a Spring Data `Page<E>` and a mapper `E → T`. All three services return it.
- `Checks.pageRequest(Integer page, Integer size)` validates and clamps per P1 and returns the `PageRequest`. It replaces `Checks.clampLimit`; `MAX_LIST_LIMIT` (500) remains the size ceiling, renamed `MAX_PAGE_SIZE`.
- Each repository gets a `Page<…>`-returning query ordered `<date> DESC, id DESC`. The existing `List`-returning `findAllByOrderBy…(Pageable)` queries stay, because `DashboardService`'s recent-activity feed uses them and doesn't need a count query.
- Controllers stay thin: read the two parameters, call `Checks.pageRequest`, call the service.
- **Why:** three endpoints with the same contract must not have three copies of the validation and envelope code.

### Tab statistics

**P4. Tab statistics come from `GET /api/dashboard`.**
- **Nutrition:** the four stat cards use `todayTotals` and `targets`. The tab no longer calls `GET /api/settings`; it loads its meal page and the dashboard, in parallel.
- **Body Metrics:** the trend chart uses `weightLast30` and `today`, as Overview does (§9.8).
- **Workout:** "Recent training days … of last 7" uses `workoutDaysLast7`.
- After every successful create, edit or delete in that tab, the dashboard is fetched again (P7). Until it returns, the previous numbers stay on screen.
- **Why:** once a list holds one page it can no longer be summed for today's totals or a 30-day chart. The dashboard already computes exactly these three figures (§7.4), and Overview already shows them, so the numbers now match across tabs. **Behaviour change:** "today" is now the server's local date (CLAUDE.md's rule) rather than the browser's. The two only differ when the phone and the PC are in different time zones. **Cost:** an extra request after each change, and the numbers update a moment after the save rather than instantly. A `?from=` date-range query on each list endpoint was considered and dropped: three more query modes to spec and test, and the browser/server date mismatch would stay.

### Frontend

**P5. A shared `Pager` with a rows-per-page choice.**
- One `components/Pager.jsx`, at the bottom of each list's panel, used by all three tabs:
  ```
  Rows [20 ▾]                      ‹ Prev    21–40 of 412    Next ›
  ```
- The position text is 1-based: `<first>–<last> of <total>`. *Prev* is disabled on the first page, *Next* on the last.
- **Rows per page** is a native `<select>` offering **10, 20, 50**. Defaults: **20** for meals and weigh-ins, **10** for workouts (their cards are much taller than a table row).
- The choice is remembered per list through `storage.js`, under `tally.pageSize.meals`, `tally.pageSize.weighIns` and `tally.pageSize.workouts`. A missing, unreadable or unlisted stored value means the default. Changing the size goes back to the first page.
- The whole pager row is hidden when `total ≤ 10` (the smallest size): there is nothing to page or resize.
- The panel heading's count shows `total` ("412 entries", "38 sessions") whenever it is known, fixing the undercount.
- At 560 px or below (where tables stack, §9.9) the row wraps: the size choice above, Prev / position / Next below. Buttons keep the ≥44 px targets (§9.4).
- **Why a rows-per-page choice:** the API takes any size, and the cost is one `<select>`. **Why remembered:** it is a preference, which is what `storage.js` holds; the page position is not (P6). **Why no library:** the available ones are headless table frameworks (sorting, filtering, column models, none of which is needed) or styled components that wouldn't match `style.css`. Neither does the fetching, which is the actual work here.

**P6. Paging behaviour.**
- **Start:** each list opens on its first page whenever the tab mounts. Tabs unmount when you leave them (§9.2), so switching away and back resets to page 1. Nothing about the position is stored.
- **Loading:** while a page loads, the current rows stay on screen, dimmed, and Prev, Next and the size choice are disabled. The first load of a tab shows "Loading…" in the empty list, as today.
- **Stale responses:** only the response to the latest request is applied. A slower earlier response (Next, Next quickly) is dropped.
- **Errors:** a failed fetch keeps the current rows and shows the message in the list's existing `history-message` slot. A 401 is handled by the login overlay and not shown there (§9.3). After sign-in (`authEpoch` changes), the current page is fetched again.
- **Scroll:** after the user changes page or size, the list's panel heading is scrolled into view, because the pager sits below a long list.
- **Past the end:** when a response has no items but `total > 0`, the list fetches its last page, `ceil(total / size) − 1`, instead. This covers deleting the only row on the last page and rows deleted elsewhere.

**P7. After a change, refetch instead of patching the list.**
- **Create** (meal, weigh-in, new workout, *Save as new workout*): go to the first page and fetch it.
- **Edit and delete:** fetch the current page again. A row from the next page moves up to fill a deleted row's place; an emptied last page falls back per P6.
- A delete that gets `404` (already deleted elsewhere) is treated as success, as today, and also refetches.
- Every one of these also refetches the dashboard (P4).
- The local insert-and-sort code goes: `sortMeals` (Nutrition.jsx), `sortWeighIns` (BodyMetrics.jsx) and `sortWorkouts` (workoutDraft.js) are deleted, and nothing writes into a loaded list any more.
- A created entry with an older date lands on a later page, not page 1. The toast already confirms the save.
- **Why:** with pages, a saved row may belong on another page, and a locally patched list leaves `total` and the page boundaries wrong. Phase 1's "Don't refetch" (§9.2) was right for one unpaged list, and its reason (avoid a needless round trip) no longer holds.

**P8. One shared hook for paged lists.**
- `usePagedList(path, listKey, defaultSize, authEpoch)` in `frontend/src/usePagedList.js` owns the page, the size (read from and written to `storage.js`, P5), the request for `?page=&size=`, the stale-response guard, the loading and error state, and the past-the-end fallback (P6). It returns `{ items, total, page, size, loading, error, setPage, setSize, refetch, firstPage }`. `refetch()` reloads the current page; `firstPage()` goes to page 0 and loads it.
- `useLoad` gains `reload()` so the tabs can refetch the dashboard (P4, P7). Its existing behaviour is unchanged.
- The three tabs call the hook, render `<Pager>` from its values, and call `firstPage()` / `refetch()` plus the dashboard `reload()` after a change.
- **Why:** paging logic written once. The tabs' existing edit and delete code stays as it is (intent: not in this change).

---

## 2. Scope

### In scope
`common.PageResponse`, `Checks.pageRequest` (P3); the meal, weigh-in and workout controllers, services and repositories (P1–P3); `usePagedList.js`, `useLoad.js`, `components/Pager.jsx`, `style.css` (P5, P6, P8); `Nutrition.jsx`, `BodyMetrics.jsx`, `Workout.jsx`, `workoutDraft.js` (P4, P7); tests (§3); README where it describes the browser's local storage.

### Out of scope (do not build)
Everything under "not in this change" in [intent.md](intent.md). The phase 1 spec text itself stays a dated snapshot; the **Amends** row records the change.

### Non-functional requirements

| Area | Requirement |
|---|---|
| Footprint | No schema change, no sample-DB change. No new dependency, because none is needed (P5, §3). |
| Queries | One page query plus one count query per list request. No full-table load. |
| Compatibility | The three list responses change shape (P2); nothing outside the bundled frontend calls them. A stale `?limit=` is ignored rather than rejected. |
| Storage | Three new `localStorage` keys, read and written only through `storage.js`, which never throws. |

---

## 3. Testing

**Backend.** A new `ListPagingApiTests` (extends `IntegrationTest`) runs the same cases against all three endpoints, parameterised by path and a fixture-creating function, so the cases aren't written three times:
- No parameters → `page` 0, 20 items at most, `total` equals the row count, envelope has exactly `items` and `total`.
- Newest first across a page boundary, including several rows on one date (tie broken by `id DESC`): concatenating page 0 and page 1 at `size=2` gives the full order, with no row repeated or missing.
- `page` past the end → `200`, empty `items`, correct `total`.
- `page=-1` → `400` `"Page must be 0 or more"`. `page=abc` → `400` `"Invalid value for page"`.
- `size=0` → 1 item.
- `?limit=1` is ignored: the response is the default first page.
- `total` is 0 and `items` empty on an empty table.

A new plain unit test `ChecksTest` covers `Checks.pageRequest` directly: `null`/`null` → page 0, size 20; size 0 → 1; size 501 → 500; page −1 → `ValidationException` naming "Page". The upper clamp is tested here because proving it through the API would need 500+ fixture rows.

Existing tests: `MealAndWeighInApiTests` and `WorkoutApiTests` read the list from `items`. `AuthTests` only checks status codes and is unchanged. `DashboardApiTests` is unchanged (P3 keeps its queries).

**Frontend.** No test runner (phase 1 §12; none is added). Verified by hand in the `tally-sandbox` with synthetic data large enough for several pages: the checklist in §5. Results go in `post-build.md`.

---

## 4. Decision index

| # | Topic | Decision | Date |
|---|---|---|---|
| P1 | Paging parameters | `page` (0-based) + `size` (default 20, clamped 1..500) replace `limit`; negative page → 400; past the end → empty page | 2026-12-09 |
| P2 | Response shape | `{items, total}` envelope; deliberate breaking change | 2026-12-09 |
| P3 | Backend sharing | `PageResponse<T>` + `Checks.pageRequest`; dashboard's list queries kept | 2026-12-09 |
| P4 | Tab statistics | From `/api/dashboard`, refetched after each change; Nutrition drops its settings call | 2026-12-09 |
| P5 | Pager | Shared Prev / position / Next with rows per page 10/20/50, remembered per list; hidden when total ≤ 10 | 2026-12-09 |
| P6 | Paging behaviour | Page 1 on mount; rows kept while loading; stale responses dropped; scroll to heading; past-the-end → last page | 2026-12-09 |
| P7 | After a change | Create → first page; edit/delete → current page; refetch, no local patching | 2026-12-09 |
| P8 | Frontend sharing | `usePagedList` hook; `useLoad.reload()` | 2026-12-09 |

---

## 5. Acceptance checklist

- [x] `GET /api/meals`, `/api/weigh-ins` and `/api/workouts` return `{items, total}` and honour `page` and `size` per P1.
- [x] `mvnw test` passes, including `ListPagingApiTests`; `npm run build` succeeds.
- [x] In the sandbox, with more rows than the old caps (e.g. 160+ meals): the oldest entry is reachable by paging, and the count shows the true total.
- [x] Prev / Next and the position text are right on the first, a middle and the last page; Prev and Next disable at the ends.
- [x] Changing rows per page goes to page 1, and the choice survives a reload; each list remembers its own.
- [x] Switching tabs and back opens page 1.
- [x] Creating an entry while on page 3 shows page 1; editing on page 3 stays on page 3; deleting the only row on the last page shows the new last page.
- [x] Nutrition's stat cards, the Body Metrics chart and Workout's "of last 7" match Overview, and update after a save or delete.
- [x] While a page loads the rows stay, dimmed; a failed page load (server stopped) keeps the rows and shows the error.
- [x] The pager is hidden with 10 or fewer entries, and wraps cleanly on a phone-width screen.
- [x] A workout on page 2 can be edited and saved; the "finish or discard" rule still disables Edit while a draft exists.
- ~~README updated where it lists what the browser stores.~~ Dropped by the user (post-build.md).
