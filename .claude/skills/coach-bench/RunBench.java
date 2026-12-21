import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Runs the coach-bench suite (coach-bench spec §3, steps 1-7): for each reasoning effort it starts a bench Tally on
 * data/sandbox-bench (port 8767, fixed clock, Discord off), seeds the fixed dataset and profile, checks the coach
 * context against the baseline, then loads each model with lms, sends a warm-up and every prompt N times through
 * POST /api/coach, and records time, tokens and answers. Afterwards it reloads whatever LM Studio had loaded before.
 *
 * Usage, from the repo root: java -cp "$CP" .claude/skills/coach-bench/RunBench.java [options]
 *   --models a,b          LM Studio model keys (default: the model loaded now)
 *   --runs N              runs per prompt (default 3)
 *   --efforts high,medium reasoning efforts (default high)
 *   --context N           context length to load each model with (default 20480)
 *   --prompts file.json   custom prompts, added to the three chips
 *   --only-custom         run only the custom prompts
 *   --real-tally-ok       go ahead although the real Tally (8765) is running; ask the user first (B5)
 *
 * Exit codes: 0 run finished (individual models may have failed; see run.json), 2 preflight failed,
 * 3 the real Tally is running and --real-tally-ok was not given.
 * Synthetic data only. Never opens data/tally.db or data/sandbox (B9).
 */
public class RunBench {

    static final String BENCH_MOMENT = "2026-12-14T18:30"; // see B3
    static final String BENCH_DATE = BENCH_MOMENT.substring(0, 10);
    static final int BENCH_PORT = 8767;
    static final int REAL_PORT = 8765;
    static final String TALLY = "http://127.0.0.1:" + BENCH_PORT;
    static final String LM_STUDIO = "http://127.0.0.1:1234";
    static final Path DATA_DIR = Path.of("data", "sandbox-bench");
    static final Path SKILL_DIR = Path.of(".claude", "skills", "coach-bench");
    static final Path SANDBOX_SKILL = Path.of(".claude", "skills", "tally-sandbox");
    static final Path JAR = Path.of("backend", "target", "tally.jar");
    static final Path CHIPS = Path.of("frontend", "src", "coachPrompts.js");
    /** Chip constant → prompt id, in the order they run and appear in the report. */
    static final Map<String, String> CHIP_IDS = new LinkedHashMap<>();
    static {
        CHIP_IDS.put("PLAN_WORKOUT_PROMPT", "plan-workout");
        CHIP_IDS.put("WEEKLY_REVIEW_PROMPT", "weekly-review");
        CHIP_IDS.put("MEAL_IDEA_PROMPT", "meal-idea");
    }
    static final String WARM_UP = "Reply with OK.";
    static final Pattern REPLY_LINE = Pattern.compile("Coach reply: model=(\\S+) (?:prompt_tokens=(\\d+) "
            + "completion_tokens=(\\d+)(?: reasoning_tokens=(\\d+))?|usage not reported) elapsed=([\\d.]+)s");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    record Prompt(String id, String text) {}

    record Loaded(String modelKey, String identifier, int contextLength) {}

    // Options.
    private final List<String> models = new ArrayList<>();
    private int runs = 3;
    private final List<String> efforts = new ArrayList<>(List.of("high"));
    private int context = 20480;
    private Path promptsFile;
    private boolean onlyCustom;
    private boolean realTallyOk;

    // State.
    private Path out;
    private final ObjectNode run = JSON.createObjectNode();
    private final ArrayNode answers = JSON.createArrayNode();
    private List<Loaded> loadedBefore;
    private Process tally;
    private Path tallyLog;
    private String cookie;
    private boolean cleanedUp;

    public static void main(String[] args) throws Exception {
        RunBench bench = new RunBench();
        try {
            bench.parse(args);
        } catch (IllegalArgumentException e) {
            System.out.println("coach-bench: " + e.getMessage());
            System.exit(2);
        }
        System.exit(bench.execute());
    }

    private void parse(String[] args) {
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "--models" -> models.addAll(list(value(args, ++i, arg)));
                case "--runs" -> runs = positive(value(args, ++i, arg), arg);
                case "--efforts" -> {
                    efforts.clear();
                    efforts.addAll(list(value(args, ++i, arg)));
                }
                case "--context" -> context = positive(value(args, ++i, arg), arg);
                case "--prompts" -> promptsFile = Path.of(value(args, ++i, arg));
                case "--only-custom" -> onlyCustom = true;
                case "--real-tally-ok" -> realTallyOk = true;
                default -> throw new IllegalArgumentException("unknown option " + arg);
            }
        }
        if (onlyCustom && promptsFile == null) {
            throw new IllegalArgumentException("--only-custom needs --prompts <file>");
        }
        if (efforts.isEmpty()) {
            throw new IllegalArgumentException("--efforts needs at least one value");
        }
    }

    private int execute() throws Exception {
        // Step 1: preflight.
        if (!Files.isRegularFile(JAR) || !Files.isDirectory(SKILL_DIR)) {
            return fail("run from the repo root, after a build (" + JAR + " is missing)");
        }
        if (listening(BENCH_PORT)) {
            return fail("port " + BENCH_PORT + " is in use; is another bench Tally still running?");
        }
        if (listening(REAL_PORT) && !realTallyOk) {
            System.out.println("coach-bench: the real Tally is running on " + REAL_PORT + ". Its coach shares LM Studio "
                    + "and would answer with whichever model the benchmark has loaded. Ask the user, then re-run with "
                    + "--real-tally-ok to go ahead.");
            return 3;
        }
        Set<String> available;
        try {
            available = availableModels();
        } catch (IOException e) {
            return fail("LM Studio is not reachable at " + LM_STUDIO + " (" + e.getMessage() + ")");
        }
        String lmsVersion;
        try {
            lmsVersion = lmsCliCommit();
        } catch (IOException e) {
            return fail("the lms command-line tool was not found on PATH (" + e.getMessage() + ")");
        }
        List<Prompt> prompts;
        try {
            prompts = prompts();
        } catch (IllegalStateException | IOException e) {
            return fail(e.getMessage());
        }

        // Step 2: record what is loaded, and install the restore before anything changes (B5).
        loadedBefore = loadedModels();
        if (models.isEmpty()) {
            if (loadedBefore.isEmpty()) {
                return fail("no model is loaded and --models was not given");
            }
            models.add(loadedBefore.get(0).modelKey());
        }
        out = resultsDir();
        Runtime.getRuntime().addShutdownHook(new Thread(this::cleanUp));

        run.put("startedAt", now());
        run.put("benchMoment", BENCH_MOMENT);
        run.put("runsPerPrompt", runs);
        run.put("contextLength", context);
        run.set("efforts", strings(efforts));
        run.set("models", strings(models));
        run.put("appCommit", appCommit());
        run.put("lmsCliCommit", lmsVersion);
        run.set("loadedBefore", loadedJson(loadedBefore));
        ArrayNode promptsJson = run.putArray("prompts");
        prompts.forEach(p -> promptsJson.addObject().put("id", p.id()).put("text", p.text()));
        ObjectNode contexts = run.putObject("contexts");
        ObjectNode counts = run.putObject("dataCounts");
        ArrayNode results = run.putArray("modelResults");
        writeRun();
        System.out.println("coach-bench: results in " + out.toString().replace('\\', '/'));

        try {
            // Step 3-5, per effort.
            for (String effort : efforts) {
                startTally(effort);
                setUp(effort, contexts, counts);
                for (String model : models) {
                    benchModel(model, effort, available, prompts, results.addObject());
                    writeRun();
                }
                stopTally();
            }
        } finally {
            cleanUp(); // Step 6.
        }
        // Step 7.
        run.put("finishedAt", now());
        writeRun();
        System.out.println("coach-bench: done. Next: BenchCheck.java " + out.toString().replace('\\', '/'));
        return 0;
    }

    // ---- Bench Tally (B1, B2, B9) ----

    private void startTally(String effort) throws Exception {
        deleteBenchData();
        tallyLog = out.resolve("bench-tally-" + effort + ".log");
        ProcessBuilder pb = new ProcessBuilder(java(), "-jar", JAR.toString(),
                "--server.port=" + BENCH_PORT,
                "--tally.ingest.discord.token=",
                "--tally.clock.fixed=" + BENCH_MOMENT,
                "--tally.lm-studio.reasoning-effort=" + effort,
                "--tally.lm-studio.timeout=10m");
        pb.environment().put("TALLY_DATA_DIR", DATA_DIR.toString().replace('\\', '/'));
        pb.environment().remove("LM_STUDIO_MODEL"); // the model in use is whatever this run loaded
        pb.redirectErrorStream(true).redirectOutput(tallyLog.toFile());
        tally = pb.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        while (true) {
            String log = Files.readString(tallyLog, StandardCharsets.ISO_8859_1);
            if (log.contains("Started TallyApplication")) {
                if (!log.contains("Clock fixed at " + BENCH_MOMENT)) {
                    throw new IllegalStateException("rebuild needed: this tally.jar has no tally.clock.fixed (coach-bench "
                            + "M1). Run cd backend && ./mvnw -DskipTests package, then try again.");
                }
                break;
            }
            if (!tally.isAlive() || log.contains("APPLICATION FAILED") || System.nanoTime() > deadline) {
                throw new IllegalStateException("the bench Tally did not start; see " + tallyLog);
            }
            Thread.sleep(500);
        }
        System.out.println("coach-bench: bench Tally started (effort " + effort + ")");
    }

    private void stopTally() throws InterruptedException {
        if (tally != null && tally.isAlive()) {
            tally.destroy();
            if (!tally.waitFor(20, TimeUnit.SECONDS)) {
                tally.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
        }
        tally = null;
    }

    /** The only folder this skill deletes (B9). */
    private static void deleteBenchData() throws IOException {
        Path dir = DATA_DIR.toAbsolutePath().normalize();
        if (!dir.getFileName().toString().equals("sandbox-bench") || !dir.getParent().getFileName().toString().equals("data")) {
            throw new IllegalStateException("refusing to delete " + dir);
        }
        if (Files.exists(dir)) {
            try (var paths = Files.walk(dir)) {
                for (Path p : paths.sorted((a, b) -> b.getNameCount() - a.getNameCount()).toList()) {
                    Files.delete(p);
                }
            }
        }
    }

    private void setUp(String effort, ObjectNode contexts, ObjectNode counts) throws Exception {
        String db = DATA_DIR.resolve("tally.db").toString().replace('\\', '/');
        helper("CreateTestUser.java", db);
        helper("SeedDemoData.java", db, BENCH_DATE);

        HttpResponse<String> login = HTTP.send(HttpRequest.newBuilder(URI.create(TALLY + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"username\":\"tester\",\"password\":\"testtest\"}"))
                .build(), HttpResponse.BodyHandlers.ofString());
        if (login.statusCode() != 204) {
            throw new IllegalStateException("bench login failed: HTTP " + login.statusCode());
        }
        cookie = login.headers().allValues("Set-Cookie").stream().map(c -> c.split(";", 2)[0])
                .reduce((a, b) -> a + "; " + b).orElseThrow();

        HttpResponse<String> settings = HTTP.send(authed("/api/settings")
                .header("Content-Type", "application/json; charset=utf-8")
                .PUT(HttpRequest.BodyPublishers.ofString(Files.readString(SKILL_DIR.resolve("profile.json")),
                        StandardCharsets.UTF_8))
                .build(), HttpResponse.BodyHandlers.ofString());
        if (settings.statusCode() != 200) {
            throw new IllegalStateException("setting the profile failed: HTTP " + settings.statusCode() + " "
                    + settings.body());
        }

        // Context baseline (B3).
        JsonNode ctx = JSON.readTree(HTTP.send(authed("/api/coach/context").GET().build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).body());
        String text = "SYSTEM PROMPT\n" + ctx.get("systemPrompt").asString() + "\n\nTRACKER BLOCK\n"
                + ctx.get("trackerBlock").asString();
        text = normalize(text);
        Files.writeString(out.resolve("context-" + effort + ".txt"), text, StandardCharsets.UTF_8);
        Path baseline = SKILL_DIR.resolve("expected-context.txt");
        String status = !Files.exists(baseline) ? "no baseline"
                : normalize(Files.readString(baseline, StandardCharsets.UTF_8)).equals(text) ? "match" : "changed";
        contexts.putObject(effort).put("hash", sha(text)).put("baseline", status);
        System.out.println("coach-bench: context " + sha(text) + " (" + status + ")");

        try (Connection c = DriverManager.getConnection("jdbc:sqlite:file:" + db + "?mode=ro")) {
            ObjectNode n = counts.putObject(effort);
            for (String table : List.of("meals", "workouts", "workout_sets", "weigh_ins")) {
                try (ResultSet rs = c.createStatement().executeQuery("SELECT COUNT(*) FROM " + table)) {
                    n.put(table, rs.getLong(1));
                }
            }
        }
        writeRun();
    }

    // ---- Models (B5) ----

    private void benchModel(String model, String effort, Set<String> available, List<Prompt> prompts,
            ObjectNode result) throws Exception {
        result.put("model", model).put("effort", effort);
        if (!available.contains(model)) {
            result.put("status", "failed").put("error", "not found in LM Studio");
            System.out.println("coach-bench: " + model + " not found in LM Studio; skipped");
            return;
        }
        lms(Duration.ofMinutes(2), "unload", "--all");
        long loadStart = System.nanoTime();
        Cmd load = lms(Duration.ofMinutes(15), "load", model, "-c", String.valueOf(context), "--gpu", "max", "-y");
        if (load.exit() != 0) {
            result.put("status", "failed").put("error", "lms load failed: " + lastLine(load.output()));
            System.out.println("coach-bench: " + model + " failed to load; skipped");
            return;
        }
        result.put("loadSeconds", round1((System.nanoTime() - loadStart) / 1e9));
        if (!waitForHealth(model)) {
            result.put("status", "failed").put("error", "the coach did not report " + model + " as the model in use");
            return;
        }
        JsonNode info = JSON.createObjectNode();
        for (JsonNode m : JSON.readTree(get(LM_STUDIO + "/api/v0/models")).path("data")) {
            if (model.equals(m.path("id").asString(""))) {
                info = m;
            }
        }
        result.put("quantization", info.path("quantization").asString(""));
        result.put("loadedContext", info.path("loaded_context_length").asInt(0));
        result.put("arch", info.path("arch").asString(""));
        System.out.println("coach-bench: " + model + " loaded (" + result.get("quantization").asString() + ")");

        ask(model, effort, new Prompt("warm-up", WARM_UP), "warm-up");
        int failures = 0;
        for (Prompt prompt : prompts) {
            for (int r = 1; r <= runs; r++) {
                if (ask(model, effort, prompt, String.valueOf(r)) != 200) {
                    failures++;
                }
            }
        }
        result.put("status", failures == 0 ? "ok" : "ok with errors").put("failedRequests", failures);
    }

    private boolean waitForHealth(String model) throws Exception {
        for (int i = 0; i < 60; i++) {
            try {
                JsonNode health = JSON.readTree(HTTP.send(authed("/api/health").GET().build(),
                        HttpResponse.BodyHandlers.ofString()).body());
                if (model.equals(health.path("model").asString(""))) {
                    return true;
                }
            } catch (IOException e) {
                // keep waiting
            }
            Thread.sleep(1000);
        }
        return false;
    }

    private int ask(String model, String effort, Prompt prompt, String runLabel) throws Exception {
        long logStart = Files.size(tallyLog);
        ObjectNode body = JSON.createObjectNode().put("message", prompt.text());
        body.putArray("history");
        long started = System.nanoTime();
        int status;
        String responseBody;
        try {
            HttpResponse<String> r = HTTP.send(authed("/api/coach")
                    .timeout(Duration.ofMinutes(11))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            status = r.statusCode();
            responseBody = r.body();
        } catch (IOException e) {
            status = 0;
            responseBody = "{\"error\": \"" + e.getClass().getSimpleName() + "\"}";
        }
        double seconds = round1((System.nanoTime() - started) / 1e9);

        ObjectNode a = answers.addObject();
        a.put("id", String.format(Locale.ROOT, "a%03d", answers.size()));
        a.put("effort", effort).put("model", model).put("prompt", prompt.id()).put("promptText", prompt.text());
        a.put("run", runLabel).put("status", status).put("seconds", seconds);
        JsonNode parsed = parseOrNull(responseBody);
        if (status == 200 && parsed != null && parsed.hasNonNull("answer")) {
            a.put("answer", parsed.get("answer").asString());
        } else {
            a.put("error", parsed != null && parsed.hasNonNull("error") ? parsed.get("error").asString() : "HTTP " + status);
        }
        String tokens = "";
        if (status == 200) {
            Matcher m = replyLine(logStart);
            if (m != null && m.group(2) != null) {
                long completion = Long.parseLong(m.group(3));
                double elapsed = Double.parseDouble(m.group(5));
                a.put("promptTokens", Long.parseLong(m.group(2))).put("completionTokens", completion);
                if (m.group(4) != null) {
                    a.put("reasoningTokens", Long.parseLong(m.group(4)));
                }
                a.put("lmSeconds", elapsed);
                if (elapsed > 0) {
                    a.put("tokensPerSecond", round1(completion / elapsed));
                    tokens = ", " + a.get("tokensPerSecond").asDouble() + " tok/s";
                }
            } else {
                a.put("tokens", m == null ? "log line not found" : "usage not reported");
            }
        }
        writeJson(out.resolve("answers.json"), answers);
        System.out.printf(Locale.ROOT, "coach-bench: [%s, %s] %s run %s: %s in %.1f s%s%n", model, effort, prompt.id(),
                runLabel, status == 200 ? "200" : "HTTP " + status, seconds, tokens);
        return status;
    }

    /** The B6 line the bench Tally logged for this request. Requests are sequential, so it is the first new one. */
    private Matcher replyLine(long from) throws Exception {
        for (int i = 0; i < 30; i++) {
            byte[] all = Files.readAllBytes(tallyLog);
            String added = new String(all, (int) Math.min(from, all.length), (int) Math.max(0, all.length - from),
                    StandardCharsets.ISO_8859_1);
            Matcher m = REPLY_LINE.matcher(added);
            if (m.find()) {
                return m;
            }
            Thread.sleep(100);
        }
        return null;
    }

    private synchronized void cleanUp() {
        if (cleanedUp) {
            return;
        }
        cleanedUp = true;
        try {
            stopTally();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (loadedBefore == null) {
            return;
        }
        String restored;
        try {
            List<Loaded> now = loadedModels();
            if (now.equals(loadedBefore)) {
                restored = "unchanged";
            } else {
                lms(Duration.ofMinutes(2), "unload", "--all");
                List<String> failed = new ArrayList<>();
                for (Loaded l : loadedBefore) {
                    Cmd c = lms(Duration.ofMinutes(15), "load", l.modelKey(), "-c", String.valueOf(l.contextLength()),
                            "--gpu", "max", "--identifier", l.identifier(), "-y");
                    if (c.exit() != 0) {
                        failed.add(l.modelKey());
                    }
                }
                restored = failed.isEmpty() ? (loadedBefore.isEmpty() ? "nothing was loaded; left unloaded" : "reloaded")
                        : "FAILED to reload " + failed;
            }
        } catch (Exception e) {
            restored = "FAILED: " + e.getMessage();
        }
        run.put("restoredAfter", restored);
        System.out.println("coach-bench: LM Studio restored: " + restored);
        try {
            writeRun();
        } catch (UncheckedIOException e) {
            // the results folder is gone; nothing more to record
        }
    }

    // ---- Inputs ----

    /** The three chips read from coachPrompts.js (B4), then the custom prompts. Stops rather than guess. */
    private List<Prompt> prompts() throws IOException {
        List<Prompt> prompts = new ArrayList<>();
        if (!onlyCustom) {
            String js = Files.readString(CHIPS, StandardCharsets.UTF_8);
            Pattern constant = Pattern.compile("export const (\\w+)\\s*=\\s*(['\"])((?:\\\\.|(?!\\2)[^\\\\\\r\\n])*)\\2\\s*;");
            Map<String, String> found = new LinkedHashMap<>();
            Matcher m = constant.matcher(js);
            while (m.find()) {
                found.put(m.group(1), m.group(3).replaceAll("\\\\(.)", "$1"));
            }
            for (Map.Entry<String, String> chip : CHIP_IDS.entrySet()) {
                String text = found.get(chip.getKey());
                if (text == null || text.isBlank()) {
                    throw new IllegalStateException("could not read " + chip.getKey() + " from " + CHIPS + " as one "
                            + "quoted string; update RunBench.java to match the file instead of guessing (B4)");
                }
                prompts.add(new Prompt(chip.getValue(), text));
            }
        }
        if (promptsFile != null) {
            Set<String> ids = new LinkedHashSet<>(prompts.stream().map(Prompt::id).toList());
            for (JsonNode p : JSON.readTree(Files.readString(promptsFile, StandardCharsets.UTF_8))) {
                String id = p.path("id").asString("");
                String message = p.path("message").asString("");
                if (id.isBlank() || message.isBlank() || message.length() > 3000 || !ids.add(id)) {
                    throw new IllegalStateException(promptsFile + ": every prompt needs a unique id and a message of at "
                            + "most 3000 characters (problem at id \"" + id + "\")");
                }
                prompts.add(new Prompt(id, message));
            }
        }
        if (prompts.isEmpty()) {
            throw new IllegalStateException("no prompts to run");
        }
        return prompts;
    }

    private static Set<String> availableModels() throws IOException {
        Set<String> ids = new LinkedHashSet<>();
        for (JsonNode m : JSON.readTree(get(LM_STUDIO + "/api/v0/models")).path("data")) {
            ids.add(m.path("id").asString(""));
        }
        return ids;
    }

    private static List<Loaded> loadedModels() throws IOException {
        Cmd ps = lms(Duration.ofMinutes(1), "ps", "--json");
        if (ps.exit() != 0) {
            throw new IOException("lms ps failed: " + lastLine(ps.output()));
        }
        List<Loaded> loaded = new ArrayList<>();
        String json = ps.output().substring(Math.max(0, ps.output().indexOf('[')));
        for (JsonNode m : JSON.readTree(json)) {
            if ("llm".equals(m.path("type").asString(""))) {
                loaded.add(new Loaded(m.path("modelKey").asString(""), m.path("identifier").asString(""),
                        m.path("contextLength").asInt(0)));
            }
        }
        return loaded;
    }

    private static String lmsCliCommit() throws IOException {
        Cmd v = lms(Duration.ofSeconds(30), "version");
        Matcher m = Pattern.compile("CLI commit:\\s*(\\S+)").matcher(v.output().replaceAll("\u001B\\[[0-9;]*m", ""));
        return m.find() ? m.group(1) : "unknown";
    }

    private static String appCommit() {
        try {
            String head = exec(Duration.ofSeconds(20), "git", "rev-parse", "--short", "HEAD").output().strip();
            boolean dirty = !exec(Duration.ofSeconds(20), "git", "status", "--porcelain", "--", "backend", "frontend/src")
                    .output().isBlank();
            return head + (dirty ? "+uncommitted" : "");
        } catch (IOException e) {
            return "unknown";
        }
    }

    // ---- Small helpers ----

    record Cmd(int exit, String output) {}

    private static Cmd lms(Duration timeout, String... args) throws IOException {
        List<String> cmd = new ArrayList<>(List.of("lms"));
        cmd.addAll(List.of(args));
        return exec(timeout, cmd.toArray(String[]::new));
    }

    /** Runs a command with a timeout; output goes to a temp file so a silent hang can't block the read. */
    private static Cmd exec(Duration timeout, String... cmd) throws IOException {
        Path output = Files.createTempFile("coach-bench-", ".out");
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            p.getOutputStream().close();
            if (!p.waitFor(timeout.toSeconds(), TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return new Cmd(-1, "timed out after " + timeout.toSeconds() + " s");
            }
            return new Cmd(p.exitValue(), Files.readString(output, StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        } finally {
            Files.deleteIfExists(output);
        }
    }

    /** Runs a tally-sandbox helper as its own java process (JDK 21 runs one source file per program). */
    private static void helper(String file, String... args) throws IOException {
        List<String> cmd = new ArrayList<>(List.of(java(), "-cp", System.getProperty("java.class.path"),
                SANDBOX_SKILL.resolve(file).toString()));
        cmd.addAll(List.of(args));
        Cmd c = exec(Duration.ofMinutes(2), cmd.toArray(String[]::new));
        if (c.exit() != 0) {
            throw new IllegalStateException(file + " failed: " + lastLine(c.output()));
        }
    }

    private static String java() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    private HttpRequest.Builder authed(String path) {
        return HttpRequest.newBuilder(URI.create(TALLY + path)).header("Cookie", cookie == null ? "" : cookie);
    }

    private static String get(String url) throws IOException {
        try {
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                    .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() != 200) {
                throw new IOException("HTTP " + r.statusCode() + " from " + url);
            }
            return r.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        }
    }

    private static boolean listening(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static Path resultsDir() throws IOException {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"));
        Path dir = Path.of("data", "bench-results", stamp);
        for (int i = 2; Files.exists(dir); i++) {
            dir = Path.of("data", "bench-results", stamp + "-" + i);
        }
        return Files.createDirectories(dir);
    }

    private void writeRun() {
        writeJson(out.resolve("run.json"), run);
    }

    private static void writeJson(Path file, JsonNode node) {
        try {
            Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(node), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static JsonNode parseOrNull(String body) {
        try {
            return JSON.readTree(body);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static ArrayNode strings(List<String> values) {
        ArrayNode array = JSON.createArrayNode();
        values.forEach(array::add);
        return array;
    }

    private static ArrayNode loadedJson(List<Loaded> loaded) {
        ArrayNode array = JSON.createArrayNode();
        loaded.forEach(l -> array.addObject().put("modelKey", l.modelKey()).put("identifier", l.identifier())
                .put("contextLength", l.contextLength()));
        return array;
    }

    private static String normalize(String text) {
        return text.replace("\r\n", "\n").strip() + "\n";
    }

    private static String sha(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 12);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String lastLine(String output) {
        String[] lines = output.strip().split("\\R");
        return lines.length == 0 ? "" : lines[lines.length - 1].replaceAll("\u001B\\[[0-9;]*m", "");
    }

    private static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private static String now() {
        return LocalDateTime.now().withNano(0).toString();
    }

    private static List<String> list(String value) {
        return List.of(value.split(",")).stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[i];
    }

    private static int positive(String value, String option) {
        try {
            int n = Integer.parseInt(value);
            if (n > 0) {
                return n;
            }
        } catch (NumberFormatException e) {
            // fall through
        }
        throw new IllegalArgumentException(option + " needs a positive number");
    }

    private static int fail(String message) {
        System.out.println("coach-bench: " + message);
        return 2;
    }
}
