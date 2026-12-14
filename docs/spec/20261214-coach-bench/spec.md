# Coach Bench: Requirements & Design Spec

| | |
|---|---|
| **Status** | Approved (2026-12-14) |
| **Source** | [intent.md](intent.md) |
| **Plan** | [plan.md](plan.md) |
| **Amends** | [`../.initial/spec.md`](../.initial/spec.md) I3 (the clock can be fixed for benchmark runs; B2). [`../20261124-tally-sandbox/spec.md`](../20261124-tally-sandbox/spec.md) S5 (the seed takes an optional date; B3). Phase 1 D6 is **not** amended: the app still never loads a model. |
| **Date** | 2026-12-14 |

This is the normative design for the `coach-bench` Claude Code skill (`.claude/skills/coach-bench/`) and the two small app changes it needs. **Where this spec and intent.md disagree, this spec wins.** Where it disagrees with an earlier spec, it wins only on the points listed under **Amends**.

Decisions use the prefix **B** (for "bench").

---

## Contents

1. [Design decisions](#1-design-decisions)
2. [Scope](#2-scope)
3. [A benchmark run](#3-a-benchmark-run)
4. [Skill modes](#4-skill-modes)
5. [Files](#5-files)
6. [Decision index](#6-decision-index)
7. [Acceptance checklist](#7-acceptance-checklist)

---

## 1. Design decisions

**B1. A dev skill, not an app feature.**
- `.claude/skills/coach-bench/` builds on the tally-sandbox approach.
- **Its own data folder, `data/sandbox-bench`.** It is recreated empty at the start of every run. The name contains `sandbox`, so the existing guards in `CreateTestUser.java`, `SeedDemoData.java` and `DbQuery.java` (S8) accept it unchanged.
- **Its own port, 8767.** The real Tally (8765) and the demo sandbox (8766) can keep running.
- **Discord off** (`--tally.ingest.discord.token=`).
- Every request goes through `POST /api/coach`, the path real questions take, so the benchmark measures the shipped system prompt, context and request settings.
- **Why a skill:** benchmarking is a developer task for one person. A benchmark screen would add model loading (against D6) and test UI to a personal tracker.

**B2. An optional fixed clock: `tally.clock.fixed` (app change).**
- **The value** is a local date-time in ISO form, such as `2026-12-14T18:30`.
- **When it is set,** the `Clock` bean in `ClockConfig` is `Clock.fixed(<that moment>, ZoneId.systemDefault())`. Startup logs one WARN: `Clock fixed at 2026-12-14T18:30 (tally.clock.fixed); for sandbox and benchmark runs only.`
- **When it is blank,** which is the default, the clock is `Clock.systemDefaultZone()` as now.
- **An unparseable value stops startup** with a message that names the key, like the T5 timeout check.
- **No environment variable** maps to it. It is set only by a command-line argument (`--tally.clock.fixed=…`), so a forgotten `set` in a shell can't freeze the real Tally's clock.
- **Fixed, not running on from a start time.** One run of several models can take an hour or more. A running clock would show later models a later time of day, and time of day changes answers ("it's 22:10, do it tomorrow"). Every request sees the same "Now".
- **Why it is safe for the benchmark:**
  - Sign-in still works: `AuthTokenService` sets expiry to now + 30 days and rejects only `expiresAt <= now`.
  - The benchmark creates no logs, so identical timestamps don't matter.

**B3. The same dataset and profile every run.**
- **Bench moment:** `2026-12-14T18:30`, a Monday evening. It is passed as `--tally.clock.fixed`, and its date is passed to the seed.
- **Seed:** `SeedDemoData.java` takes an optional second argument, the date the data ends on. Without it, it uses `LocalDate.now()` as before (S5 unchanged for the sandbox). The seed already uses a fixed random seed (`Random(42)`) and derives every timestamp from the date, so the same date gives the same rows.
- **Profile:** set through `PUT /api/settings` from the committed `profile.json`. Targets are 2000 kcal, 150 g protein, 220 g carbs and 60 g fat. Goal "Build strength and improve body composition", "Pescatarian, no dairy", no injuries, Equipment "Condo gym: dumbbells 2.5–22.5 kg, cable in 5 kg steps, Smith machine, bench", and the default coaching style. These are the values from the coach-tuning and 2026-12-14 runs.
- **What the model sees:** the last session is Session A the day before, so the expected plan is Session B. The listed equipment has no barbell or pull-up bar, so every Session B lift needs a replacement. This is the adversarial case from coach-tuning T3.
- **Context baseline.** After setup, the run saves the full system prompt and tracker block from `GET /api/coach/context` and compares them with the committed `expected-context.txt`.
  - **A match** is recorded in the report with a short hash.
  - **A mismatch** goes at the top of the report: *context changed since the baseline (CoachContextBuilder, system prompt or seed edited); not directly comparable with older runs*. The run still completes.
  - The baseline is rewritten only in **Rebaseline** mode (§4), after the user agrees, and `rubric.md`'s ground truth is checked against the new context at the same time.

**B4. The prompt suite.**
- **Default:** the three chip prompts, read at run time from `frontend/src/coachPrompts.js`: `PLAN_WORKOUT_PROMPT`, `WEEKLY_REVIEW_PROMPT` and `MEAL_IDEA_PROMPT`. Each is one single-quoted or double-quoted string constant. If the file can't be read that way, the run stops and says so rather than guess, so the benchmark always uses the shipped wording.
- **Custom prompts:** an optional JSON file of `{"id": "...", "message": "...", "criteria": ["...", ...]}` entries, run in addition to the chips or instead of them (`--only-custom`). `criteria` are extra rubric lines for that prompt.
- **Every request is a fresh chat** (`"history": []`).
- **Runs:** N per prompt per model, default 3.
- **Reasoning effort:** default `high`, the app default (T4). An optional list (such as `high,medium`) runs the whole suite once per effort. Each effort restarts the bench Tally with `--tally.lm-studio.reasoning-effort=<value>`, and the models loop inside it.

**B5. Model switching through LM Studio's `lms` command-line tool.**
- **Before the first model:** record what is loaded (`lms ps --json`): identifiers and context lengths.
- **For each model in the list:**
  1. `lms unload --all`;
  2. `lms load <model> -c <context, default 20480> --gpu max -y`. Full offload is fastest on this machine even when it spills into shared GPU memory;
  3. wait until `GET /api/health` reports that model;
  4. send one unscored warm-up question through `/api/coach` (`Reply with OK.`). It pays the model's first-use cost and loads the shared prompt prefix, so run 1 isn't slower than runs 2 and 3 for reasons that have nothing to do with the model. Its time is recorded separately.
- **Failures don't stop the run.** A model that fails to load, a warm-up error, or a reply that reaches the coach's 10-minute timeout (T5) is recorded against that model, and the run moves on.
- **At the end, including after a failure or interruption:** unload the benchmark model and reload what was loaded before, with its recorded context length. If nothing was loaded, leave nothing loaded.
- **Before starting:** if the real Tally is listening on 8765, say that its coach shares LM Studio and would answer with whichever model is loaded during the run, and ask whether to go ahead.
- **Never on the user's say-so alone:** the skill doesn't delete or download models (`lms get`).

**B6. Token counts in the app log (app change).**
- **The line:** after a successful coach reply, `LmStudioClient.chat` logs one INFO line:
  `Coach reply: model=<id> prompt_tokens=<n> completion_tokens=<n> reasoning_tokens=<n> elapsed=<s>s`
  - The counts come from the reply's `usage` object. `reasoning_tokens` comes from `usage.completion_tokens_details.reasoning_tokens` and is left out when LM Studio doesn't report it.
  - Without `usage`, the line says `usage not reported` in place of the counts.
  - `elapsed` covers the chat request only, not the model lookup before it.
- **Never message text.** The line holds no prompt, answer or user data; a test checks this. The same rule applies to Discord message text (discord-ingest).
- **How the benchmark uses it:** requests are sequential and the bench Tally serves nobody else. The run reads the lines added to the bench Tally's log during each request and reports **effective tokens/s = completion tokens ÷ elapsed**. That includes prompt processing, so it reads a little lower than LM Studio's own generation speed. That's fine for comparing models on the same prompts.
- **Why in the app:** the alternative was an extra request sent straight to LM Studio, copying the message layout from `CoachService.assemble` and the settings from `LmStudioClient`. Its tokens/s would describe a different reply from the scored ones, and the copy would drift silently when either class changes. The log line is measured on the scored replies themselves, and it is useful in normal use.

**B7. Scoring in two layers.**
- **`BenchCheck.java`, the mechanical layer,** reads `answers.json` and writes `checks.json`.
  - **For every answer:** HTTP status, seconds, tokens/s, and any `---` horizontal rules (the formatting rules forbid them).
  - **Workout plan:**
    - equipment the profile doesn't list (barbell, rack, pull-up or chin-up bar, pull-ups);
    - a kg figure on a line that names a Smith, cable or dumbbell exercise, as a possible carried-over load;
    - kg figures that appear neither in the logged loads nor in the equipment list.
  - **Meal idea:** meat or dairy words against "Pescatarian, no dairy".
  - **Weekly review:** today's meals or today's date named as a tracking gap.
  - **Flags are leads, not verdicts.** "Smith squat 100 kg (old barbell load, start 20 % lighter)" is fine, and a flag says only where to look.
- **Claude, the judgement layer,** reads every answer against `rubric.md` and records ✔, ✘ or n/a per criterion, with a one-line reason for each ✘. The scores go into `scores.json` as `{"answer": <answers.json id>, "criterion": "W1", "result": "pass" | "fail" | "n/a", "reason": "..."}` entries. Claude writes only data; the report pages are generated from it (B8), so the same scores always render the same way.
- **What `rubric.md` is:** the written scoring sheet. Each criterion has a short ID (`G1`, `W1`, `R1`, `M1`, …), a pass rule, and the expected values from the B3 dataset. Every run and every model is scored against the same text, instead of Claude working out the ground truth again each time.
  - **General criteria (every prompt):** quoted figures match the data; no invented history; follows the formatting rules; at most one short question, and only when something essential is missing (T2); respects the dietary preferences.
  - **Workout plan:** only listed equipment; replacement lifts start from an effort target or explicitly lighter, never at the old barbell load (T3); picks Session B; quoted last loads match the log; no weight for an exercise that was never logged without an effort target.
  - **Weekly review:** the at-a-glance counts are quoted correctly; today's unfinished day is not called a gap (T7); one to three actions.
  - **Meal idea:** fits what's left of today (920 kcal, 84 g protein, 20 g fat at the bench moment); pescatarian with no dairy.
  - **Custom prompts** get the general criteria plus their own `criteria`.
- **Ground truth for the B3 dataset is written into `rubric.md`:** next session, last loads per lift, today's totals, the at-a-glance counts. It is checked against `expected-context.txt` whenever the baseline is rewritten. Scoring needs no other lookup.
- **No model grades another model.** A grader model would itself need checking (intent: not in this change).

**B8. Output.**
- **Where:** each run writes to `data/bench-results/<yyyyMMdd-HHmm>/`. That is outside `data/sandbox-bench`, so the next run's reset keeps it, and it is gitignored under `data/*`. It contains:
  - `run.json`: the settings for the run (models, efforts, runs per prompt, context length, bench moment), the app commit (`git rev-parse --short HEAD`), the `lms version`, each model's quantization and loaded context as LM Studio reports them, the context hash and whether it matched;
  - `answers.json`: one entry per request (prompt id and text, model, effort, run number or `warm-up`, HTTP status, seconds, token counts, tokens/s, answer);
  - `checks.json` (B7);
  - `bench-tally.log`: the bench Tally's log, which holds no message text (B6);
  - `scores.json`, written by Claude (B7);
  - `report.html` and `summary.md`, generated by `BenchReport.java` from the files above.
- **`report.html`, the main report.** One self-contained file that opens from disk in any browser: inline CSS, no scripts, no external requests. It holds:
  1. **Header:** run date, bench moment, app commit, LM Studio version, efforts, and runs per prompt. The context-baseline status is a banner, highlighted when the context changed (B3).
  2. **Summary table:** one row per model and effort, showing quantization and loaded context, s/reply (min–max, mean), warm-up time, tokens/s (mean), and per prompt the criteria passed as "x of n". Cells are coloured: all passed, some failed, all failed. Colour is never the only signal; the numbers are always shown.
  3. **Criteria matrix per prompt:** one row per rubric criterion, one column per model, with "x of n" in each cell.
  4. **Answers:** per model, each answer in a collapsible `<details>` section with its prompt, run number, seconds and tokens, its ✔/✘ per criterion with the reason, the mechanical flags (B7), and the full answer text.
  5. **Reading:** Claude's two or three sentences from `scores.json` (a `reading` field), such as "fastest that follows the planning rules: …".
- **Model output is untrusted text.** Answers are HTML-escaped and shown as preformatted text that wraps. They are never inserted as markup, for the same reason the app sanitizes model output. No Markdown renderer is added, since the helpers stay dependency-free.
- **`summary.md`** holds just the summary table and the baseline status in Markdown. It is for pasting into a post-build file or the README's Example runs, and it follows the shape of the coach-tuning Verification entries and the 2026-12-14 qwen4-35b-a3b check. Claude also gives this table in chat at the end of a run, with the path to `report.html`.
- **Results stay local.** Notable results are copied into a feature's post-build.md or the README's Example runs by hand.

**B9. Guardrails.**
- **Data:** the skill never opens `data/tally.db` or `data/sandbox`. Its only deletion is `data/sandbox-bench`, at the start of a run.
- **Processes:** it stops only the bench Tally it started (port 8767), and leaves LM Studio as it found it (B5).
- **Content:** synthetic data only (S5). It reads no secrets, and Discord is off.
- **Jar:** the bench Tally runs `backend/target/tally.jar`.
  - If the real Tally is running, the jar is locked (tally-sandbox S2), so the skill uses the last build and says so.
  - It checks the startup log for the B2 WARN line. A jar without it (built before M1) stops the run with "rebuild needed", rather than benchmark on the real clock.

**B10. A trigger eval, kept in the repo.**
- **Why:** the skill loads and unloads models. Triggering when it shouldn't would take the user's loaded model away, and missing a request would leave a benchmark done by hand. It also sits close to two existing skills: `tally-sandbox` (benchmark requests often say "in the sandbox", like the request that started this feature) and `tally-screenshots` (the coach answering).
- **How:** skill-creator's description eval. Each request runs 3 times, and about a third of the requests are held back from any description tuning.
- **Requests:** 24 in total, 12 that should use coach-bench and 12 close calls that shouldn't. They are committed in `.claude/skills/coach-bench/evals/trigger-eval.json` so the eval can be re-run whenever the description changes (the tally-sandbox set lived only in a scratchpad and is lost).
  - **Should trigger, for example:**
    - "create benchmark on the model with the sandbox";
    - "compare qwen4-35b-a3b and gpt-oss-20b as the coach";
    - "is the new model I downloaded better at planning workouts?";
    - "how many tokens/s does qwen3.8-27b get on the coach prompts?";
    - "rescore last week's benchmark with the new rubric";
    - "benchmark the trimmed workout prompt against the current one".
  - **Shouldn't trigger, for example:**
    - "start the sandbox with demo data";
    - "take a screenshot of the coach answering";
    - "which model is loaded in LM Studio?";
    - "load gpt-oss-20b for me";
    - "why is the coach slow today?";
    - "benchmark the dashboard endpoint's latency";
    - "update the README's example runs with these numbers";
    - "run the backend tests".
- **Gate:**
  - **No false triggers:** none of the shouldn't-trigger requests uses coach-bench in any run, tuning or held-back. This is stricter than for the sandbox, because a false trigger here can unload the user's model.
  - **Hits:** every should-trigger request uses coach-bench in at least 2 of its 3 runs, held-back requests included.
- **Neighbour check:** the 8 most sandbox- and screenshot-like requests are also run against `tally-sandbox` and `tally-screenshots` with coach-bench installed. Each must still go to its own skill, so adding coach-bench takes no requests away from them.
- **Description:** the starting draft is below. Tuning may change it, and the shipped text and the eval table are recorded in post-build.md. A rewrite that only fixes the tuning requests and loses held-back ones is rejected, as it was for the sandbox.
  > Benchmarks local LLMs as Tally's coach: loads each model in LM Studio, runs the coach prompts on a fixed synthetic dataset, and writes a scored HTML report. Use when comparing or benchmarking models for the coach, checking how a newly downloaded model does on the coach prompts, measuring coach speed in tokens/s, or rescoring an earlier benchmark run.
- **Windows workarounds,** known from the tally-sandbox build (post-build §4) and written into `SKILL.md`'s gotchas this time:
  - `PYTHONUTF8=1`;
  - a fallback to blocking pipe reads, because `select()` doesn't work on pipes on Windows;
  - `--num-workers 1`, because parallel workers copy the skill into the same folder and Claude picks another run's copy.

---

## 2. Scope

### In scope
- **App:**
  - B2 (`ClockConfig`, `application.properties` key with a comment);
  - B6 (`LmStudioClient`);
  - their tests;
  - README: one line on `tally.clock.fixed` under Development, and the coach-bench skill named in the LLM notes beside Example runs.
- **Skill:** the `coach-bench` folder (§5), including its trigger eval (B10).
- **tally-sandbox:** the date argument in `SeedDemoData.java` (B3), noted in that skill's SKILL.md.

### Out of scope (do not build)
- Everything listed in [intent.md](intent.md) under "Explicitly not in this change".
- Any change to `CoachService`, `CoachContextBuilder`, `ModelPicker`, the system prompt, `coachPrompts.js`, `schema.sql` or `start.bat`.

---

## 3. A benchmark run

`RunBench.java` does steps 1 to 7 as one background process, printing one progress line per request. Claude does step 8.

1. **Preflight:** 8767 is free; LM Studio is reachable; `lms` is on the path; the listed models exist (`lms ls`). Check whether the real Tally is on 8765 (B5).
2. **Record** what is loaded in LM Studio (B5).
3. **For each effort:**
   1. delete `data/sandbox-bench`;
   2. start the bench Tally (B1, B2), logging into the results folder;
   3. wait for `Started TallyApplication` and the B2 WARN line (B9);
   4. create the test login (`CreateTestUser.java`), seed (`SeedDemoData.java <db> 2026-12-14`), sign in and `PUT /api/settings` from `profile.json`;
   5. save the context and compare it with the baseline (B3).
4. **For each model:** load it, check `/api/health`, send the warm-up (B5), then send each prompt N times, recording time, status, answer and the matching B6 log line.
5. **Stop** the bench Tally.
6. **Restore** the models that were loaded before (B5). This step also runs after a failure or an interrupt (a shutdown hook).
7. **Write** `run.json` and `answers.json`, then run `BenchCheck.java` to write `checks.json`.
8. **Claude scores** each answer against `rubric.md` (B7) and writes `scores.json`.
9. **`BenchReport.java`** generates `report.html` and `summary.md` (B8). Claude gives the user the summary table and the path to `report.html` in chat.

`RunBench.java` calls `CreateTestUser.java` and `SeedDemoData.java` as separate `java` processes, rather than copying their code. JDK 21 runs only one source file per program, and copied code would drift from the sandbox helpers.

---

## 4. Skill modes

| Mode | Trigger | Result |
|---|---|---|
| Run (default) | "benchmark these models", "compare X and Y on the coach" | §3 for the named models (default: the model loaded now), 3 runs, high effort; report in chat |
| Options | named in the request | runs per prompt, efforts, context length, custom prompts file, `--only-custom` |
| Report | "rescore <run>" or "regenerate the report for <run>" | Rescore: steps 8–9 again on an existing results folder, for example after `rubric.md` changes. Regenerate: step 9 only, for example after a `BenchReport.java` change |
| Rebaseline | a run reported a changed context, and the user confirms the change was intended | `expected-context.txt` rewritten from the latest run; `rubric.md` ground truth checked and updated against it in the same change |
| Estimate | "will these fit / how long" | `lms load --estimate-only` per model, and a time estimate from earlier results if there are any |

---

## 5. Files

All helpers are single-file Java programs on the backend classpath (`java -cp "$CP" <file>.java …`), like the tally-sandbox helpers.

| File | Purpose |
|---|---|
| `SKILL.md` | Modes, the §3 steps for Claude, guardrails, gotchas (`lms` flags, the jar lock, PowerShell vs Git Bash) |
| `RunBench.java` | §3 steps 1–7 |
| `BenchCheck.java` | Mechanical checks (B7) |
| `BenchReport.java` | `report.html` and `summary.md` from the run's JSON files (B8) |
| `profile.json` | The fixed Goals & Preferences (B3) |
| `expected-context.txt` | Context baseline (B3) |
| `rubric.md` | The scoring sheet: criteria with IDs and ground truth (B7) |
| `prompts.example.json` | One sample custom prompt, showing the format (B4) |
| `evals/trigger-eval.json` | The 24 trigger-eval requests, marked should or shouldn't trigger, with the held-back ones flagged (B10) |

App files: `backend/src/main/java/app/tally/common/ClockConfig.java` (B2), `backend/src/main/resources/application.properties` (B2), `backend/src/main/java/app/tally/coach/LmStudioClient.java` (B6). Code comments cite `// see B2` and `// see B6`.

---

## 6. Decision index

| ID | Decision |
|---|---|
| B1 | Dev skill on `data/sandbox-bench`, port 8767, Discord off, through `POST /api/coach` |
| B2 | Optional fixed clock `tally.clock.fixed`, command line only |
| B3 | Same dataset, profile and "Now" every run; context baseline |
| B4 | The three chips plus optional custom prompts; N runs; optional effort list |
| B5 | Models switched with `lms`; warm-up; previous state restored |
| B6 | One INFO line per coach reply with token counts, never text |
| B7 | Mechanical flags plus a rubric scored by Claude into `scores.json` |
| B8 | Results per run in `data/bench-results/`; generated `report.html` and `summary.md` |
| B9 | Guardrails: data, processes, jar |
| B10 | Trigger eval of 24 committed requests: no false triggers, hits in 2 of 3 runs; neighbour skills unaffected |

---

## 7. Acceptance checklist

- [ ] `mvnw test` passes, with tests for: a fixed clock from `tally.clock.fixed`; system clock when blank; startup fails on an invalid value; the B6 line with counts; `usage not reported`; no prompt or answer text in the log output.
- [ ] A Tally started with `--tally.clock.fixed=2026-12-14T18:30` shows "Now: 2026-12-14 (Monday) 18:30" in `GET /api/coach/context` on two calls a minute apart, and sign-in works.
- [ ] Without the setting, the real Tally starts with no clock WARN and the system time.
- [ ] A run with two models, three chips and two runs each writes all of B8's files. The report has a row per model with seconds and tokens/s.
- [ ] `report.html` opens from disk with no network requests (browser dev tools), shows every answer, and renders an answer containing `<script>` or `<b>` as visible text.
- [ ] Regenerating the report from the same JSON files gives an identical `report.html`.
- [ ] A second identical run gets the same context hash (baseline matches) and the same data counts.
- [ ] After the run, `lms ps` shows what was loaded before it.
- [ ] A model name that doesn't exist is recorded as failed, and the other models still run.
- [ ] With the real Tally running, the skill asks before starting (B5).
- [ ] `data/tally.db` and `data/sandbox` are unchanged (modification times).
- [ ] The bench Tally's log contains none of the prompt texts.
- [ ] Trigger eval (B10): no shouldn't-trigger request uses coach-bench in any run; every should-trigger request does in at least 2 of 3 runs, held-back requests included.
- [ ] Neighbour check (B10): the 8 sandbox- and screenshot-like requests still go to `tally-sandbox` or `tally-screenshots` with coach-bench installed.
