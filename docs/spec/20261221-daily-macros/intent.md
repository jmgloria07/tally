# Daily macros: Intent

The Nutrition tab's four stat cards (calories, protein, carbs, fat) only ever show **today**. To see what you ate on an earlier day, the only option is the coach's *View context* panel, which lists the last 7 completed days as plain text meant for the model. The meals table doesn't help either: it is paged 20 at a time (table-pagination P1), so you'd have to add up a day's rows by hand, and those rows might be split across two pages.

[spec.md](spec.md) is the normative design and [plan.md](plan.md) the build plan. Where they disagree, spec.md wins. The phase 1 documents in [`../.initial/`](../.initial/) and [table pagination](../20261209-table-pagination/spec.md) still apply, except where spec.md explicitly amends them.

**Guiding rule (unchanged): don't over-engineer.**

## Goals

- **Any day's totals on the cards.** The four cards show the calories and macros for a chosen day, against the targets.
- **One date.** The day on the cards is the date in the "Log food" form. When you backfill a day, you see that day's running total as you add to it.
- **Quick to step through.** ‹ › arrows and a "Today" button change that same date without opening the date picker.
- **Hard to log to the wrong day.** Once the date can be left on a past day, the form says which day a new meal will go to.

## Constraints

- **No schema change.** Totals are computed from the `meal` rows already stored.
- **Today's targets only.** Settings keep only the current targets, so a past day is compared against today's targets. Keeping a history of targets is a much bigger change and isn't needed to answer "what did I eat that day".
- **The Overview tab doesn't change.** `/api/dashboard` keeps its shape and its `todayTotals`.

## Explicitly not in this change

Filtering or highlighting the meals table by the chosen day. Week, month or range views, averages, and charts. Storing a history of targets. Remembering the chosen day across tab switches or reloads. Changes to the coach context.
