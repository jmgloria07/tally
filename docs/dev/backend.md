# Backend guide

How backend code is laid out and the rules it follows. Read it before changing anything under `backend/`; [CLAUDE.md](../../CLAUDE.md) points here.

## Layout (`backend/src/main/java/app/tally/`)

Package per feature: `meal`, `weighin`, `workout`, `settings`, `dashboard`, `coach`, `ingest` (+ `ingest/discord`), `auth`, `cli`, `common`. A CRUD feature follows the `weighin` shape:

- **Entity** + Spring Data **Repository**.
- **`XDto`**: a final holder class with `Request`/`Response` records. `Request` validates in its compact constructor via `common.Checks`, throwing `ValidationException`; `ApiErrorHandler` unwraps it from Jackson's exception so the field message reaches the client. `Response.from(entity)` formats dates with `IsoFormats`.
- **Service** owns the transactions and logic; throws `NotFoundException`.
- **Controller** is thin. Every mutating endpoint declares `consumes = APPLICATION_JSON_VALUE`: that is half the CSRF defence (README "Why there is no CSRF token").
- Errors are always `{"error": "..."}` from `ApiErrorHandler`. Unexpected errors return a generic message; details go to the server log only.

## Cross-cutting rules

- **Time:** inject `java.time.Clock` and use `ClockConfig.today(clock)` / `ClockConfig.now(clock)` (truncated to seconds). "Today" is the server's local date.
- **Schema:** `schema.sql` is `CREATE TABLE IF NOT EXISTS` only, applied every startup; Hibernate `ddl-auto=none`. Dates are ISO text. Adding a column needs a hand-written `ALTER TABLE` for existing DBs (README "Changing the schema"), then `start.bat --create-sample-db`; `SampleDbTests` fails if `data/tally.db.example` drifts. Add new tables to the cleanup list in `IntegrationTest.resetState()`.
- **Coach:** the app computes every number; the model only reads labeled plain text built by `CoachContextBuilder` (format pinned by `CoachContextBuilderTest`, spec §8.4). `ModelPicker` uses whatever LM Studio has loaded; the app never loads a model.
- **Discord:** `DiscordPort` is the only boundary; Reactor/Discord4J types stay inside `ingest/discord` (`Discord4jPort`). Tests use `FakeDiscordPort`. The `reactor-extra` 3.6.0 pin in `pom.xml` is load-bearing (see its comment); verify Discord changes and Discord4J/Reactor/Netty/Boot version bumps with the `tally-sandbox` skill.
- **CLI:** `--create-user` and `--create-sample-db` run as `CliCommand` beans with no web server (`TallyApplication`).

## Tests

- `*Tests` classes extend `IntegrationTest`: full Spring context, own temp SQLite file under `target/test-data`, `MutableClock` pinned to `DEFAULT_NOW`, Discord token forced blank, `signIn()` returns the auth cookie. `*Test` classes are plain unit tests.
- Pass test-only settings via `@DynamicPropertySource` or command-line args. A Spring "default property" ranks below `application.properties` and once made tests write into `backend/data/`.
- Fixtures use synthetic data only.
