# Frontend guide

How the frontend (`frontend/src/`) is built. Read it before changing anything under `frontend/`; [CLAUDE.md](../../CLAUDE.md) points here.

Plain React; the only runtime dependencies so far are `marked` + `DOMPurify`, with no router, state or chart library. Adding a dependency is fine when it's necessary or clearly the better fit: say why in the feature's spec (what it does that a few lines of our own code wouldn't).

- `App.jsx` switches between `tabs/`.
- All calls go through `api.js` (JSON bodies, 401 → login overlay without discarding local state).
- `localStorage` goes through `storage.js`, which never throws.
- The in-progress workout (`workoutDraft.js`) and coach chat live in the browser; a draft is cleared only after the server confirms, and its `submissionId` makes retries idempotent.
- Model output is rendered via `markdown.js` (sanitized).
