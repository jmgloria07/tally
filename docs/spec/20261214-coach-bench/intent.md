# Coach Bench: Intent

Every coach model so far was compared by hand. The coach-tuning benchmarks (2026-11-29) and the qwen4-35b-a3b check (2026-12-14) followed the same steps:
1. back up the sandbox, reset it and seed it;
2. set the profile;
3. send the shared workout prompt three times with curl;
4. read each answer against the data;
5. put the sandbox back.

That works, but it is slow and the results don't compare well:

- **The data moves with the calendar.** The seed is dated relative to today, and the coach context starts with "Now: <date> <time>". On 11-29 the last session was 6 days old; on 12-14 it was yesterday. Time of day changed the answers too: at 22:10, two of three plans said "do it tomorrow".
- **Only seconds per reply are measured.** LM Studio returns token counts with every reply, but the app discards them, so there is no tokens/s figure to compare models by.
- **Switching models is manual.** The coach uses whatever model is loaded (phase 1 D6), so each model had to be loaded by hand in LM Studio.
- **Scoring lives in chat.** The ground truth (next session, last loads, today's totals) was worked out again each time, and the results ended up in a post-build file or nowhere.

This feature adds `coach-bench`, a Claude Code skill that runs a fixed set of coach prompts against several LM Studio models, the same way every time, and writes a scored report. [spec.md](spec.md) is the normative design and [plan.md](plan.md) the build plan. Where they disagree, spec.md wins.

**Guiding rule: don't over-engineer.** This is developer tooling for one person comparing a handful of models. It is built on the sandbox approach (tally-sandbox) and goes through the coach's real path, `POST /api/coach`.

## Goals

- **Same input every run.** Identical data, profile, prompts and "Now", so a model benchmarked next month can be compared with one benchmarked today.
- **Several models in one go.** Load each model in turn with LM Studio's `lms` command-line tool, then put back whatever was loaded before.
- **Speed as tokens/s, not just seconds.** Measured on the replies being scored.
- **Scores you can trust.** Mechanical checks where a script can decide, and a written rubric with the dataset's ground truth for the rest. Claude reads each answer against the rubric, as was done by hand.
- **The prompts users actually send.** The three coach chips by default, plus custom prompts for experiments (a trimmed prompt, a new chip).
- **A report you can open and browse.** An HTML page per run with the summary table, how each model did on each criterion, and every answer, plus a Markdown table for pasting into docs.
- **Notice when a comparison breaks.** If the coach context itself changes (a CoachContextBuilder or system-prompt edit), say so instead of comparing unlike runs.

## Constraints

- **The app still never loads a model** (phase 1 D6). Only the skill does, from the shell.
- **Two small app changes, both off or silent by default:** an optional fixed clock for benchmark runs, and one log line per coach reply with token counts. No message text is ever logged.
- **Real data is never touched.** The benchmark has its own data folder and port. It never opens `data/tally.db` or the demo sandbox in `data/sandbox`.
- **Synthetic data only**, as for the sandbox.
- **One model in VRAM at a time.** On a 16 GB GPU, two of these models rarely fit together.

## Explicitly not in this change

- A benchmark screen or model picker in the app.
- An LLM-as-judge (a model grading another model's answers).
- Benchmarking non-coach features.
- Remote or cloud models.
- Charts.
- Committing results to the repo. Notable results are copied by hand into a post-build file or the README's Example runs.
- Changing the coach prompts or context. The benchmark measures them; it doesn't tune them.
