# Tally (formerly FitLocal)

Self-hosted, single-user fitness tracker with a local-LLM coach. Spring Boot 4 / JDK 21 / SQLite backend, React + Vite frontend, packaged as one jar bound to `127.0.0.1:8765` and reached over Tailscale. Runs on Windows. [README.md](README.md) is the user-facing reference (setup, security model, Discord format, operations, LLM notes); read the relevant section there before changing behaviour it describes, and update it when that behaviour changes.

**Before changing code, read its guide:** [docs/dev/backend.md](docs/dev/backend.md) for anything under `backend/` (package layout, the CRUD shape, time, schema, coach, Discord and CLI rules, test conventions); [docs/dev/frontend.md](docs/dev/frontend.md) for anything under `frontend/`.

## Commands

```
cd backend && ./mvnw test                     # all backend tests; no Node needed
cd backend && ./mvnw spring-boot:run          # API on 127.0.0.1:8765 (set TALLY_SECRETS_FILE=../secrets.properties to load secrets)
cd frontend && npm install && npm run dev     # UI on localhost:5173, proxies /api
start.bat --rebuild                           # full build (npm ci + vite build + mvnw package -DskipTests) and run
start.bat --coach                             # also start LM Studio + model (plain start.bat skips it; lean-start L1)
start.bat --create-sample-db                  # regenerate data/tally.db.example after any schema.sql change
```

`start.bat` refuses to build while the app is running: the running process locks `backend/target/tally.jar`, and so does a running sandbox.

## Spec-driven workflow

Every feature starts as documents, before code, in `docs/spec/YYYYMMDD-<feature>/`:

- `intent.md` (why/what) → `spec.md` (normative, decisions with IDs and reasons) → `plan.md` (milestones, each with a checkable **Done when** gate) → `post-build.md` (differences from spec, additions, verification, incidents).
- `spec.md` wins any conflict. A feature spec lists what it **Amends** in an earlier spec; `docs/spec/.initial/` is the phase 1 baseline (decision IDs like `C1`, `D6`, sections like `§8.4`).
- Each feature has its own decision prefix (`R` rest-client, `E` discord-ingest, `S` tally-sandbox), stated in its spec as "Decisions use the prefix **X**". Code comments cite them: `// see E4`, `(spec §7.3)`. Keep citing them in new code.
- A new prefix is 1–3 uppercase letters and must not be in use already. Taken ones: `grep -rh "Decisions use the prefix" docs/spec`, plus `C`, `D`, `I` from phase 1. Use a free single letter when one fits the feature; otherwise use two or three letters that hint at it (`WK` for a workout feature). Never use bare `M`, which would read as a milestone (`M1`). IDs are the prefix plus a number (`WK3`), so a two-letter prefix never collides with a one-letter one.
- Once a spec is **Approved**, record build-time differences in `post-build.md` and ask the user before editing the spec itself.
- One milestone = one branch (`feature/<feature>`, or `feature/<feature>-m<N>-<slug>` for multi-milestone features) = one PR. Commit prefixes: `feature:`, `housekeeping:`, `chore:`. Push only after the user has reviewed and accepted.

## Data and secrets guardrails

- `data/tally.db` is the user's real health data. Never open, write or reset it while developing; use the `tally-sandbox` skill (`data/sandbox`, port 8766, `http://localhost:8766`). Only `data/tally.db.example` is committed.
- Secrets live only in the gitignored root `secrets.properties` (template: `secrets.properties.example`). Check its keys by length, never print values. Never log tokens or Discord message text.
- Env vars differ per shell: `set X=...` (cmd) does nothing in PowerShell (`$env:X = "..."`). A wrong form once made `--create-user` write to the real DB, so give per-shell commands when it matters.
