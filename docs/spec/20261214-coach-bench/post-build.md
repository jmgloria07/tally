# Coach Bench: Post-build notes

| | |
|---|---|
| **Spec** | [spec.md](spec.md) |
| **Branch** | `feature/coach-bench` (one branch for M1 and M2; the plan named one per milestone) |
| **Date** | 2026-12-14 |

## 1. Differences from the spec

No behaviour differs from the spec. Details the spec left open, or named differently:

- **One log and one context file per effort.** Each reasoning effort restarts the bench Tally, so the results folder holds `bench-tally-<effort>.log` and `context-<effort>.txt` instead of one `bench-tally.log` (B8).
- **The real-Tally check is an exit code.** `RunBench.java` can't ask the user, so it stops with exit code 3. The skill then asks, and re-runs with `--real-tally-ok` only if they agree (B5).
- **Neighbour requests have their own file,** `evals/neighbour-eval.json`, with the skill each request should reach. Held-back requests in `evals/trigger-eval.json` are marked `"held_back": true` (B10).
- **`app` in `run.json`** gets `+uncommitted` only when `backend/` or `frontend/src` had local changes. Those are the parts that change what the coach sees.
- **The trigger eval needed no tuning** (§3), so the held-back split wasn't used this time. It stays in the file for the next description change.

## 2. Additions the spec left to the implementation

- **Scoring coverage check.** `BenchReport.java` lists any answer missing a result for a criterion its prompt needs, or a `fail` without a reason. The skill's scoring step is done when it prints `every answer is scored on every criterion it needs`.
- **Same settings every run.** The bench Tally gets `--tally.lm-studio.timeout=10m` and runs without `LM_STUDIO_MODEL`, so a user's shell settings can't change a run.
- **Crash-safe results.** `answers.json` is rewritten after every request, and `run.json` records `loadedBefore` before anything is loaded.
- **No hangs on `lms`.** Command output goes to a temp file, so a hung `lms` call is killed at its timeout instead of blocking the read.
- **Fewer false flags.** `BenchCheck.java` doesn't flag the Equipment line's own limits (2.5, 22.5 and 5 kg) as loads on replacement lifts.
- **Colour-blind safe status colours** (added at the user's request after the first report). The first build used green / amber / red, and its green and red sat ΔE 4.0 apart under simulated deuteranopia, so "all passed" and "all failed" looked the same. The report now:
  - **uses blue / amber / red,** checked with the dataviz skill's `validate_palette.js` on all pairs. Light mode is `#2370cd` / `#e69f00` / `#c8323c` (worst ΔE 20.9 under colour-blind simulation). Dark mode has its own steps, `#519ced` / `#d08c00` / `#e5484d` (worst ΔE 8.2, floor 8; the pair is amber against red);
  - **never uses colour alone:** every status has a shape and words (✔ all passed, ◐ some failed, ✘ all failed, – not scored), a `title`, hidden text for screen readers, and a legend under the summary table. Colour appears only on the icon, a 4 px left bar and a 12 % tint; text keeps the normal text colour (12.3–15.1:1 contrast on every tint);
  - **keeps working in high-contrast mode:** under Windows `forced-colors`, the bars and icons switch to the system text colour.

  The light-mode amber icon is 2.0:1 against its tint, below 3:1 like the dataviz skill's own amber "warning"; the ◐ shape and the "x of n" beside it carry the meaning. Checked by rendering the report in headless Edge in light and dark mode, normally and through a deuteranopia colour matrix: blue stays apart in both modes, and in light mode the three states also differ in lightness (blue, pale yellow, dark olive).
- **Rubric ground truth** is taken line by line from `expected-context.txt` (hash `2ccd8bf76ce1`), including the trap that the seed's meals contain meat and dairy although the profile is pescatarian with no dairy.

## 3. Verification

| Check (spec §7) | Result |
|---|---|
| `mvnw test`, with the B2 and B6 tests | **Passed** (M1): 159 tests, 0 failures. The invalid-value check is tested on `ClockConfig.create`, not by starting the app. |
| Fixed clock: same "Now" a minute apart; sign-in works | **Passed** (M1): "2026-12-14 (Monday) 18:30" at 22:47 and 22:48 real time; login 204. |
| No setting: no clock WARN, real time | **Passed** (M1): 0 WARN lines, "Now … 22:48". |
| Two models × three chips × two runs writes every B8 file | **Passed**: run `20261214-2344` (qwen4-35b-a3b and openai/gpt-oss-20b), one row per model with seconds and tok/s. |
| `report.html` offline, every answer shown, markup shown as text | **Passed** on a copy with `<script>`, `<b>` and `<img onerror>` injected into an answer and a reason: no raw tags in the page, the injected text shown escaped, and no external references (the only `src=` matches were the escaped injected text). |
| Same JSON gives the same `report.html` | **Passed**: identical SHA-256 on two builds. |
| Second run: same context hash and data counts | **Passed**: runs `20261214-2318` and `20261214-2344` both `2ccd8bf76ce1 (match)`, with 76 meals, 9 workouts, 95 sets and 9 weigh-ins. (2318 was stopped after its warm-up; see §4.) |
| LM Studio as before the run | **Passed** twice: smoke run with qwen4-35b-a3b loaded → `unchanged`; full run with nothing loaded → `nothing was loaded; left unloaded`. |
| A nonexistent model fails, the others still run | **Passed**: `no-such-model` recorded as `failed: not found in LM Studio`; gpt-oss-20b ran after it. |
| With the real Tally running, the skill asks first | **Not verified**: the real Tally wasn't running during any run, so the exit-code-3 path wasn't exercised. |
| `data/tally.db` and `data/sandbox` unchanged | **Passed**: modification times 21:48 and 22:14, before the first M2 run at 23:10. |
| No prompt text in the bench Tally log | **Passed**: 0 matches for each of the four prompts (three chips and the warm-up); 14 `Coach reply` lines for 14 requests. |
| Trigger eval (B10) | **Passed**, see below. |
| Neighbour check (B10) | **Passed**, see below. |

**Trigger eval.** 24 requests (12 should use coach-bench, 12 shouldn't), 3 runs each, `claude-opus-5-5`, one worker, in a scratch project with `CLAUDE.md`, `tally-sandbox` and `tally-screenshots`:

| Description | Should trigger | Shouldn't trigger | Held back (8 of the 24) |
|---|---|---|---|
| As drafted in spec B10, unchanged | 12 of 12, each 3 of 3 runs | 0 triggers in 36 runs | 8 of 8 |

**Neighbour check.** With coach-bench installed, 5 sandbox requests reached `tally-sandbox` and 3 screenshot requests reached `tally-screenshots`, each in 3 of 3 runs. That includes "spin up the sandbox with fake data and let me ask the coach about qwen4's workout plan myself", which names a model.

**First comparison** (run `20261214-2344`, high effort, 2 runs per chip; prompt columns are rubric criteria passed over both runs):

| Model | Quant · context | s / reply | tok/s | plan-workout | weekly-review | meal-idea |
|---|---|---|---|---|---|---|
| qwen4-35b-a3b | Q4_K_S · 20480 | 51–155 (mean 110) | 30.8 | 21 of 21 | 14 of 17 | 16 of 16 |
| openai/gpt-oss-20b | MXFP4 · 20480 | 14–97 (mean 40) | 152.5 | 14 of 18 | 14 of 18 | 13 of 16 |

- **qwen4-35b-a3b:** both plans kept to the listed equipment, picked Session B and set every replacement by effort. Its slips were in the weekly reviews: one read the deadlift's 2 × 5 as a single set and listed that as a tracking gap; the other said pull-ups were unchanged "across four blocks" (logged in three).
- **gpt-oss-20b:** about five times faster, but it planned pull-ups with no bar listed, gave one pull-and-arms circuit instead of Session B, and named dumbbell weights off the 2.5 kg steps (18 kg; +0.5–1 kg). Both weekly reviews listed today's unlogged training as a gap. Neither meal idea called its figures estimates, and one used `---` rules. One meal idea took 97 s for 14,545 completion tokens, 13,935 of them reasoning.

## 4. Incidents during the build

- **Chip order.** The first smoke run sent the weekly review first: the chip map was built from `Map.of`, which doesn't keep insertion order. Fixed before the full run; the order is now plan-workout, weekly-review, meal-idea.
- **The trigger-eval scripts' project root.** `run_eval.py` puts its temporary command in the first folder above the working directory that contains `.claude`. Run from the skill-creator folder, that is the user's home directory, so the command would have gone into the global `~/.claude/commands`. The eval ran from scratch projects instead, which also kept the real `coach-bench` skill from competing with its temporary copy.
- **Windows workarounds,** as in the tally-sandbox build: `PYTHONUTF8=1`, a `sitecustomize.py` that makes `select()` fall back to blocking reads, and one worker. `claude` wasn't on the PATH, so the eval used the binary bundled with the VS Code extension.
- **An interrupted run.** The first full run (`20261214-2318`) was stopped after its warm-up while the user needed the PC. Stopping the task skipped `RunBench.java`'s cleanup (its `run.json` has no `restoredAfter`), as the skill's "Interrupted run" section warns. The bench Tally was gone and LM Studio still matched `loadedBefore`, because the run was on the same model. The eval run stopped at the same time left a temporary command file in its scratch project; it was deleted before the next eval.

## 5. Open points for review

- **Trailing spaces.** gpt-oss-20b ended lines with two spaces in 3 of 6 answers, which the system's formatting rules forbid. G3 doesn't list that rule, so those answers pass with a "close" note. Should G3 cover it? Changing it means rescoring this run.
- **M3 strictness.** A `~` or `≈` without the word "estimate" was scored as not labelled (both gpt-oss meal ideas fail). Is that the bar you want?
- **README Example runs.** These results could add a qwen4-35b-a3b line (best plans so far at about 110 s per reply). Not added without your say-so.
- **The exit-code-3 path** (real Tally running) is untested; see §3.
