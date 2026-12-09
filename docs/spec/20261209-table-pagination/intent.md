# Table pagination: Intent

The three history lists (Nutrition's *Recent meals*, Body metrics' *Weigh-ins*, Workout's *Recent sessions*) each load once with the server's default cap: 150 meals, 100 weigh-ins, 100 workouts (phase 1 §7.2, I5). Anything older is silently out of reach. It can't be seen, edited or deleted from the UI, though it's still in the database. The entry count next to each list shows how many rows were loaded, not how many exist, so a user with 400 meals reads "150 entries".

Each list is also one long page. At the cap that's 150 rows to scroll past on a phone.

[spec.md](spec.md) is the normative design and [plan.md](plan.md) the build plan. Where they disagree, spec.md wins. Phase 1 documents in [`../.initial/`](../.initial/) still apply, except where spec.md explicitly amends them.

**Guiding rule (unchanged): don't over-engineer.**

## Goals

- **The whole history is reachable** from each list, page by page, newest first.
- **The count is true**: each list shows how many entries exist in total.
- **Short pages**, with a page size the user can change and that is remembered.
- **One implementation** shared by the three lists, in the backend and the frontend.

## Constraints

- **No schema change.**
- **A deliberate API break.** The three list endpoints change shape. Their only consumer is the frontend shipped in the same jar.
- **Tab stats stay correct.** Today's macro totals, the 30-day weight chart and training days in the last 7 are computed from the loaded list today. Once a list holds one page, they need another source.

## Explicitly not in this change

Refactoring the edit/delete/form code the three tabs already duplicate. URL routing, deep links to a page, or back-button navigation. Keyset (cursor) paging. Search, filtering, sorting by other columns, or jumping to a date. The Overview's *Recent activity* feed, which is a fixed preview, not a list.
