# Coach Bench: Implementation Plan

| | |
|---|---|
| **Source** | [spec.md](spec.md) (normative), [intent.md](intent.md) (goals) |
| **Date** | 2026-12-14 |
| **Rule** | Where this plan and spec.md differ, spec.md wins. Section refs (§) and decision IDs (B) point to spec.md. |

## Working rules

**One milestone, one branch, one pull request.**
- Branches: `feature/coach-bench-m1-app-hooks` and `feature/coach-bench-m2-skill`. M2 builds on M1, because the skill needs the B2 clock and the B6 log line.
- Each milestone ends with a **Done when** gate that can be checked.
- Nothing is committed or pushed by the agent. The user reviews the working tree and commits.
- The PR description lists the decisions (B#) it implements.
- Manual checks run on the bench or sandbox data folders, never against `data/tally.db`.

---

## Milestone overview

| # | Milestone | Main output | Tests added | Review closely |
|---|---|---|---|---|
| M0 | Spec | `docs/spec/20261214-coach-bench/` | — | All of it |
| M1 | App hooks | Fixed clock (B2), token-count log line (B6) | Clock config, log line content and absence of text | B2 (can't leak into normal use), B6 (no message text) |
| M2 | Skill | `.claude/skills/coach-bench/`, seed date argument, HTML report | Trigger eval + neighbour check (B10) | B5 (restores LM Studio state), B7 rubric ground truth, B8 escaping, B9 guards, B10 request set |

---

## M0 — Spec

- [x] `intent.md`, `spec.md`, `plan.md` in `docs/spec/20261214-coach-bench/`.

**Done when:** the spec is reviewed and its status is set to Approved by the user.

---

## M1 — App hooks (B2, B6)

- [x] `ClockConfig.clock()`: reads `tally.clock.fixed`. If it is blank, the system clock as before. Otherwise `Clock.fixed` in the system zone, with one startup WARN. An unparseable value fails startup and names the key (B2).
- [x] `application.properties`: `tally.clock.fixed=`, with a comment that it is for sandbox and benchmark runs and has no environment variable (B2).
- [x] `LmStudioClient.chat`: time the chat request; after a successful reply, log the B6 line from `usage` (and `completion_tokens_details.reasoning_tokens` when present), or `usage not reported`.
- [x] Tests, following spec §7:
  - clock from the property, blank gives the system clock, an invalid value fails startup;
  - in `LmStudioClientTest` against its fake LM Studio, using `OutputCaptureExtension`: the B6 line with counts, the `usage not reported` variant, and neither prompt nor answer text in the output.
- [x] README:
  - Development: one line on `--tally.clock.fixed`;
  - LLM notes: the Configuration bullet mentions the per-reply token line.

**Done when:**
- `mvnw test` passes;
- a jar started with `--tally.clock.fixed=2026-12-14T18:30` on a scratch `data/sandbox-bench` shows that "Now" in `GET /api/coach/context` twice, a minute apart, and sign-in works;
- one coach call logs the B6 line, and the log has no prompt text;
- a start without the setting shows no clock WARN;
- the changes are left uncommitted for review.

---

## M2 — Skill (B1, B3–B5, B7–B9)

- [x] `SeedDemoData.java`: optional second argument, the end date (B3). tally-sandbox `SKILL.md`: one line on it.
- [x] `profile.json` (B3).
- [x] `RunBench.java`: spec §3 steps 1–7.
  - preflight;
  - record and restore the loaded models (shutdown hook);
  - start and stop the bench Tally per effort;
  - login, seed and profile;
  - save and compare the context;
  - load each model with `lms`, then health check and warm-up;
  - the prompt loop with timings;
  - match each reply to its B6 log line;
  - write `run.json` and `answers.json`.
- [x] Chip prompts parsed from `coachPrompts.js`; stop on a format it can't read (B4).
- [x] `BenchCheck.java`: the B7 mechanical checks, writing `checks.json`.
- [x] `expected-context.txt` from the first run on the M1 jar, after it has been read and checked.
- [x] `rubric.md`: general and per-prompt criteria with IDs, with ground truth checked line by line against `expected-context.txt` (B7).
- [x] `BenchReport.java`: `report.html` (self-contained, answers HTML-escaped) and `summary.md` from `run.json`, `answers.json`, `checks.json` and `scores.json` (B8).
- [x] `prompts.example.json` (B4).
- [x] `SKILL.md`: the modes in spec §4, the steps, guardrails and gotchas.
- [x] Trigger eval (B10):
  - write `evals/trigger-eval.json`: 24 requests, 12 should and 12 shouldn't, about a third held back;
  - run skill-creator's description eval with the Windows workarounds, 3 runs per request, one worker;
  - tune the description only on the tuning requests;
  - run the neighbour check against `tally-sandbox` and `tally-screenshots`;
  - record the per-version table (tuning / held back) in post-build.md, as the sandbox did.
- [x] `post-build.md`: differences, verification results (the spec §7 checklist), and the first real comparison.

**Done when:**
- a run of two models (for example qwen4-35b-a3b and gpt-oss-20b), three chips and two runs each produces a complete results folder, `scores.json`, and a `report.html` that opens offline and shows model output as text only;
- a second run matches the context baseline and the data counts;
- `lms ps` afterwards shows what was loaded before;
- the trigger eval meets the B10 gate (no false triggers; every should-trigger request in at least 2 of 3 runs) and the neighbour check passes;
- a nonexistent model is recorded as failed while the others run;
- `data/tally.db` and `data/sandbox` are unchanged;
- every item in spec §7 is checked, or listed in post-build.md with the reason;
- the changes are left uncommitted for review.
