import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds report.html and summary.md for a coach-bench results folder (spec B8) from run.json, answers.json,
 * checks.json and scores.json, with criterion names from rubric.md. Deterministic: the same files give the same
 * pages. Model output is untrusted text: every value from the JSON files is HTML-escaped and answers are shown as
 * preformatted text, never as markup. The page is self-contained (inline CSS, no scripts, no external requests).
 *
 * Usage, from the repo root:
 *   java -cp "$CP" .claude/skills/coach-bench/BenchReport.java data/bench-results/<run> .claude/skills/coach-bench/rubric.md
 */
public class BenchReport {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final Pattern RUBRIC_ROW = Pattern.compile("^\\|\\s*([A-Z]\\d+)\\s*\\|\\s*([^|]+?)\\s*\\|", Pattern.MULTILINE);

    record Tally(int pass, int total) {
        Tally add(String result) {
            return switch (result) {
                case "pass" -> new Tally(pass + 1, total + 1);
                case "fail" -> new Tally(pass, total + 1);
                default -> this;
            };
        }

        String text() {
            return total == 0 ? "–" : pass + " of " + total;
        }

        String css() {
            return total == 0 ? "na" : pass == total ? "pass" : pass == 0 ? "fail" : "mixed";
        }

        /** Status as shape + words, so it never rests on colour alone (colour-blind readers, print). */
        String icon() {
            return switch (css()) {
                case "pass" -> "✔";
                case "mixed" -> "◐";
                case "fail" -> "✘";
                default -> "–";
            };
        }

        String label() {
            return switch (css()) {
                case "pass" -> "all passed";
                case "mixed" -> "some failed";
                case "fail" -> "all failed";
                default -> "not scored";
            };
        }
    }

    /** A status table cell: icon + "x of n" in text ink, colour only on the icon, the left bar and a faint tint. */
    static String statusCell(Tally t) {
        return "<td class=\"num st-" + t.css() + "\" title=\"" + t.label() + "\"><span class=\"mark\" aria-hidden=\"true\">"
                + t.icon() + "</span> " + esc(t.text()) + "<span class=\"sr\"> (" + t.label() + ")</span></td>";
    }

    record Score(String criterion, String result, String reason) {}

    final Path dir;
    final JsonNode run;
    final List<JsonNode> answers = new ArrayList<>();
    final Map<String, List<JsonNode>> flags = new LinkedHashMap<>();
    final Map<String, List<Score>> scores = new LinkedHashMap<>();
    final Map<String, String> labels = new LinkedHashMap<>();
    final String reading;
    final boolean scored;

    BenchReport(Path dir, Path rubric) throws Exception {
        this.dir = dir;
        run = read(dir.resolve("run.json"));
        for (JsonNode a : read(dir.resolve("answers.json"))) {
            answers.add(a);
        }
        if (Files.exists(dir.resolve("checks.json"))) {
            for (JsonNode c : read(dir.resolve("checks.json"))) {
                List<JsonNode> list = new ArrayList<>();
                c.path("flags").forEach(list::add);
                flags.put(c.path("answer").asString(""), list);
            }
        }
        Matcher m = RUBRIC_ROW.matcher(Files.readString(rubric, StandardCharsets.UTF_8));
        while (m.find()) {
            labels.put(m.group(1), m.group(2));
        }
        Path scoresFile = dir.resolve("scores.json");
        scored = Files.exists(scoresFile);
        if (scored) {
            JsonNode s = read(scoresFile);
            s.path("labels").properties().forEach(e -> labels.putIfAbsent(e.getKey(), e.getValue().asString("")));
            for (JsonNode e : s.path("scores")) {
                scores.computeIfAbsent(e.path("answer").asString(""), k -> new ArrayList<>())
                        .add(new Score(e.path("criterion").asString(""), e.path("result").asString(""),
                                e.path("reason").asString("")));
            }
            reading = s.path("reading").asString("");
        } else {
            reading = "";
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("usage: BenchReport <results folder> <rubric.md>");
        }
        BenchReport report = new BenchReport(Path.of(args[0]), Path.of(args[1]));
        Files.writeString(report.dir.resolve("report.html"), report.html(), StandardCharsets.UTF_8);
        Files.writeString(report.dir.resolve("summary.md"), report.markdown(), StandardCharsets.UTF_8);
        System.out.println("BenchReport: wrote " + report.dir.resolve("report.html").toString().replace('\\', '/')
                + " and summary.md" + (report.scored ? "" : " (not scored yet: no scores.json)"));
        if (report.scored) {
            List<String> gaps = report.coverageGaps();
            System.out.println(gaps.isEmpty() ? "BenchReport: every answer is scored on every criterion it needs."
                    : "BenchReport: " + gaps.size() + " answer(s) missing criteria: " + String.join("; ", gaps));
        }
    }

    /** Rubric prefix per chip prompt; custom prompts need the G criteria (their C criteria vary per prompt). */
    static final Map<String, String> PROMPT_PREFIX = Map.of("plan-workout", "W", "weekly-review", "R", "meal-idea", "M");

    /** Answers that lack a result for a criterion the rubric gives their prompt, or a reason for a fail. */
    List<String> coverageGaps() {
        List<String> gaps = new ArrayList<>();
        for (JsonNode a : answers) {
            if ("warm-up".equals(a.path("run").asString(""))) {
                continue;
            }
            String id = a.path("id").asString("");
            String prefix = PROMPT_PREFIX.get(a.path("prompt").asString(""));
            List<Score> s = scores.getOrDefault(id, List.of());
            List<String> missing = new ArrayList<>();
            for (String c : labels.keySet()) {
                if ((c.startsWith("G") || (prefix != null && c.startsWith(prefix)))
                        && s.stream().noneMatch(x -> x.criterion().equals(c))) {
                    missing.add(c);
                }
            }
            s.stream().filter(x -> x.result().equals("fail") && x.reason().isBlank())
                    .forEach(x -> missing.add(x.criterion() + " fail without reason"));
            s.stream().filter(x -> !List.of("pass", "fail", "n/a").contains(x.result()))
                    .forEach(x -> missing.add(x.criterion() + " result \"" + x.result() + "\""));
            if (!missing.isEmpty()) {
                gaps.add(id + " (" + String.join(", ", missing) + ")");
            }
        }
        return gaps;
    }

    // ---- Data views ----

    List<JsonNode> models() {
        List<JsonNode> list = new ArrayList<>();
        run.path("modelResults").forEach(list::add);
        return list;
    }

    List<String> promptIds() {
        List<String> ids = new ArrayList<>();
        run.path("prompts").forEach(p -> ids.add(p.path("id").asString("")));
        return ids;
    }

    List<JsonNode> scoredAnswers(JsonNode model) {
        return answers.stream()
                .filter(a -> a.path("model").asString("").equals(model.path("model").asString(""))
                        && a.path("effort").asString("").equals(model.path("effort").asString(""))
                        && !"warm-up".equals(a.path("run").asString("")))
                .toList();
    }

    JsonNode warmUp(JsonNode model) {
        return answers.stream()
                .filter(a -> a.path("model").asString("").equals(model.path("model").asString(""))
                        && a.path("effort").asString("").equals(model.path("effort").asString(""))
                        && "warm-up".equals(a.path("run").asString("")))
                .findFirst().orElse(null);
    }

    Tally tally(List<JsonNode> list, String prompt, String criterion) {
        Tally t = new Tally(0, 0);
        for (JsonNode a : list) {
            if (prompt != null && !prompt.equals(a.path("prompt").asString(""))) {
                continue;
            }
            for (Score s : scores.getOrDefault(a.path("id").asString(""), List.of())) {
                if (criterion == null || criterion.equals(s.criterion())) {
                    t = t.add(s.result());
                }
            }
        }
        return t;
    }

    /** Criteria used for a prompt, in rubric order, then any others in the order they were scored. */
    List<String> criteria(String prompt) {
        List<String> used = new ArrayList<>();
        for (JsonNode a : answers) {
            if (prompt.equals(a.path("prompt").asString(""))) {
                for (Score s : scores.getOrDefault(a.path("id").asString(""), List.of())) {
                    if (!used.contains(s.criterion())) {
                        used.add(s.criterion());
                    }
                }
            }
        }
        List<String> ordered = new ArrayList<>();
        labels.keySet().stream().filter(used::contains).forEach(ordered::add);
        used.stream().filter(c -> !ordered.contains(c)).forEach(ordered::add);
        return ordered;
    }

    String timeSummary(List<JsonNode> list) {
        List<Double> secs = list.stream().filter(a -> a.path("status").asInt(0) == 200)
                .map(a -> a.path("seconds").asDouble(0)).toList();
        if (secs.isEmpty()) {
            return "–";
        }
        double min = secs.stream().mapToDouble(d -> d).min().orElse(0);
        double max = secs.stream().mapToDouble(d -> d).max().orElse(0);
        double mean = secs.stream().mapToDouble(d -> d).average().orElse(0);
        return String.format(Locale.ROOT, "%.0f–%.0f (mean %.0f)", min, max, mean);
    }

    String tokensPerSecond(List<JsonNode> list) {
        List<Double> tps = list.stream().filter(a -> a.has("tokensPerSecond"))
                .map(a -> a.path("tokensPerSecond").asDouble(0)).toList();
        return tps.isEmpty() ? "–" : String.format(Locale.ROOT, "%.1f", tps.stream().mapToDouble(d -> d).average().orElse(0));
    }

    String modelLabel(JsonNode m) {
        return m.path("model").asString("") + (run.path("efforts").size() > 1 ? " · " + m.path("effort").asString("") : "");
    }

    List<String[]> contextStatus() {
        List<String[]> rows = new ArrayList<>();
        run.path("contexts").properties().forEach(e -> rows.add(new String[] {
                e.getKey(), e.getValue().path("hash").asString(""), e.getValue().path("baseline").asString("")}));
        return rows;
    }

    // ---- HTML ----

    String html() {
        StringBuilder h = new StringBuilder();
        h.append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
                .append("<title>Coach bench ").append(esc(run.path("startedAt").asString(""))).append("</title>\n")
                .append("<style>\n").append(CSS).append("</style>\n</head>\n<body>\n<main>\n");
        h.append("<h1>Coach bench</h1>\n<p class=\"sub\">Run started ").append(esc(run.path("startedAt").asString("")))
                .append(". The coach saw ").append(esc(run.path("benchMoment").asString("")).replace("T", " "))
                .append(" on the fixed synthetic dataset.</p>\n");

        for (String[] c : contextStatus()) {
            String css = switch (c[2]) {
                case "match" -> "st-pass";
                case "changed" -> "st-fail strong";
                default -> "st-na";
            };
            String icon = switch (c[2]) {
                case "match" -> "✔";
                case "changed" -> "⚠";
                default -> "ℹ";
            };
            String text = switch (c[2]) {
                case "match" -> "Coach context matches the baseline";
                case "changed" -> "Coach context changed since the baseline (CoachContextBuilder, system prompt or seed "
                        + "edited): not directly comparable with older runs";
                default -> "No context baseline yet";
            };
            h.append("<p class=\"banner ").append(css).append("\"><span class=\"mark\" aria-hidden=\"true\">").append(icon)
                    .append("</span> ").append(esc(text)).append(" · effort ")
                    .append(esc(c[0])).append(" · <code>").append(esc(c[1])).append("</code></p>\n");
        }
        if (!scored) {
            h.append("<p class=\"banner st-na\"><span class=\"mark\" aria-hidden=\"true\">ℹ</span> Not scored yet: no "
                    + "scores.json. Criteria columns are empty.</p>\n");
        }

        h.append("<dl class=\"meta\">\n");
        meta(h, "App commit", run.path("appCommit").asString(""));
        meta(h, "lms CLI commit", run.path("lmsCliCommit").asString(""));
        meta(h, "Runs per prompt", run.path("runsPerPrompt").asString(""));
        meta(h, "Context loaded", run.path("contextLength").asString("") + " tokens");
        meta(h, "Finished", run.path("finishedAt").asString("not finished"));
        meta(h, "LM Studio afterwards", run.path("restoredAfter").asString("unknown"));
        h.append("</dl>\n");

        if (!reading.isBlank()) {
            h.append("<h2>Reading</h2>\n<p class=\"reading\">").append(esc(reading)).append("</p>\n");
        }

        // Summary table.
        List<String> prompts = promptIds();
        h.append("<h2>Summary</h2>\n<div class=\"scroll\"><table>\n<thead><tr><th>Model</th><th>Quant · context</th>")
                .append("<th>Load s</th><th>Warm-up s</th><th>s / reply</th><th>tok/s</th>");
        for (String p : prompts) {
            h.append("<th>").append(esc(p)).append("</th>");
        }
        h.append("<th>Errors</th></tr></thead>\n<tbody>\n");
        for (JsonNode m : models()) {
            h.append("<tr><th scope=\"row\">").append(esc(modelLabel(m))).append("</th>");
            if (!m.path("status").asString("").startsWith("ok")) {
                h.append("<td colspan=\"").append(5 + prompts.size()).append("\" class=\"st-fail\">")
                        .append("<span class=\"mark\" aria-hidden=\"true\">✘</span> failed: ")
                        .append(esc(m.path("error").asString(""))).append("</td></tr>\n");
                continue;
            }
            List<JsonNode> list = scoredAnswers(m);
            JsonNode warm = warmUp(m);
            h.append("<td>").append(esc(m.path("quantization").asString(""))).append(" · ")
                    .append(esc(m.path("loadedContext").asString(""))).append("</td>")
                    .append("<td class=\"num\">").append(esc(m.path("loadSeconds").asString("–"))).append("</td>")
                    .append("<td class=\"num\">").append(warm == null ? "–" : esc(warm.path("seconds").asString("")))
                    .append("</td><td class=\"num\">").append(esc(timeSummary(list))).append("</td>")
                    .append("<td class=\"num\">").append(esc(tokensPerSecond(list))).append("</td>");
            for (String p : prompts) {
                h.append(statusCell(tally(list, p, null)));
            }
            h.append("<td class=\"num\">").append(esc(m.path("failedRequests").asString("0"))).append("</td></tr>\n");
        }
        h.append("</tbody></table></div>\n").append(LEGEND)
                .append("<p class=\"hint\">Prompt columns: rubric criteria passed, counted over every run (n/a not "
                        + "counted). tok/s: completion tokens ÷ LM Studio request time, so it includes prompt "
                        + "processing.</p>\n");

        // Criteria per prompt.
        List<JsonNode> okModels = models().stream().filter(m -> m.path("status").asString("").startsWith("ok")).toList();
        for (String p : prompts) {
            List<String> crit = criteria(p);
            if (crit.isEmpty()) {
                continue;
            }
            h.append("<h2>Criteria: ").append(esc(p)).append("</h2>\n<div class=\"scroll\"><table>\n<thead><tr>")
                    .append("<th>Criterion</th>");
            okModels.forEach(m -> h.append("<th>").append(esc(modelLabel(m))).append("</th>"));
            h.append("</tr></thead>\n<tbody>\n");
            for (String c : crit) {
                h.append("<tr><th scope=\"row\"><code>").append(esc(c)).append("</code> ")
                        .append(esc(labels.getOrDefault(c, ""))).append("</th>");
                for (JsonNode m : okModels) {
                    h.append(statusCell(tally(scoredAnswers(m), p, c)));
                }
                h.append("</tr>\n");
            }
            h.append("</tbody></table></div>\n");
        }

        // Answers.
        h.append("<h2>Answers</h2>\n");
        for (JsonNode m : okModels) {
            h.append("<h3>").append(esc(modelLabel(m))).append("</h3>\n");
            for (JsonNode a : scoredAnswers(m)) {
                String id = a.path("id").asString("");
                List<Score> s = scores.getOrDefault(id, List.of());
                long fails = s.stream().filter(x -> x.result().equals("fail")).count();
                long passes = s.stream().filter(x -> x.result().equals("pass")).count();
                h.append("<details><summary><span class=\"tag st-").append(s.isEmpty() ? "na" : fails == 0 ? "pass" : "fail")
                        .append("\">").append(s.isEmpty() ? "– not scored"
                                : "<span class=\"mark good\" aria-hidden=\"true\">✔</span> " + passes
                                        + " <span class=\"mark bad\" aria-hidden=\"true\">✘</span> " + fails
                                        + "<span class=\"sr\"> (" + passes + " passed, " + fails + " failed)</span>")
                        .append("</span> ")
                        .append(esc(a.path("prompt").asString(""))).append(" · run ").append(esc(a.path("run").asString("")))
                        .append(" · ").append(esc(a.path("seconds").asString(""))).append(" s");
                if (a.has("tokensPerSecond")) {
                    h.append(" · ").append(esc(a.path("tokensPerSecond").asString(""))).append(" tok/s");
                }
                h.append(" · <code>").append(esc(id)).append("</code></summary>\n<div class=\"answer\">\n");
                h.append("<p class=\"prompt\"><b>Prompt:</b> ").append(esc(a.path("promptText").asString(""))).append("</p>\n");
                if (a.has("completionTokens")) {
                    h.append("<p class=\"hint\">Tokens: prompt ").append(esc(a.path("promptTokens").asString("")))
                            .append(", completion ").append(esc(a.path("completionTokens").asString("")));
                    if (a.has("reasoningTokens")) {
                        h.append(" (reasoning ").append(esc(a.path("reasoningTokens").asString(""))).append(")");
                    }
                    h.append("</p>\n");
                }
                if (!s.isEmpty()) {
                    h.append("<ul class=\"scores\">\n");
                    for (Score x : s) {
                        String mark = switch (x.result()) {
                            case "pass" -> "✔";
                            case "fail" -> "✘";
                            default -> "n/a";
                        };
                        h.append("<li class=\"st-").append(x.result().equals("pass") ? "pass" : x.result().equals("fail")
                                ? "fail" : "na").append("\"><b class=\"mark\">").append(mark).append("</b> <code>")
                                .append(esc(x.criterion())).append("</code> ").append(esc(labels.getOrDefault(x.criterion(), "")));
                        if (!x.reason().isBlank()) {
                            h.append(" — ").append(esc(x.reason()));
                        }
                        h.append("</li>\n");
                    }
                    h.append("</ul>\n");
                }
                List<JsonNode> f = flags.getOrDefault(id, List.of());
                if (!f.isEmpty()) {
                    h.append("<p class=\"hint\">Mechanical flags (leads, not verdicts):</p>\n<ul class=\"flags\">\n");
                    for (JsonNode x : f) {
                        h.append("<li><b>").append(esc(x.path("check").asString(""))).append("</b>: ")
                                .append(esc(x.path("detail").asString(""))).append("</li>\n");
                    }
                    h.append("</ul>\n");
                }
                String text = a.has("answer") ? a.path("answer").asString("") : "Error: " + a.path("error").asString("");
                h.append("<pre>").append(esc(text)).append("</pre>\n</div></details>\n");
            }
        }
        h.append("</main>\n</body>\n</html>\n");
        return h.toString();
    }

    static void meta(StringBuilder h, String key, String value) {
        h.append("<dt>").append(esc(key)).append("</dt><dd>").append(esc(value)).append("</dd>\n");
    }

    // ---- Markdown ----

    String markdown() {
        StringBuilder md = new StringBuilder();
        md.append("Coach bench, run started ").append(run.path("startedAt").asString("")).append(" (app ")
                .append(run.path("appCommit").asString("")).append(", bench moment ")
                .append(run.path("benchMoment").asString("")).append(", ").append(run.path("runsPerPrompt").asString(""))
                .append(" runs per prompt).\n");
        for (String[] c : contextStatus()) {
            md.append("Context (").append(c[0]).append("): ").append(c[2]).append(", `").append(c[1]).append("`.\n");
        }
        md.append("\n| Model | Quant · context | s / reply | tok/s |");
        List<String> prompts = promptIds();
        prompts.forEach(p -> md.append(' ').append(p).append(" |"));
        md.append("\n|---|---|---|---|");
        prompts.forEach(p -> md.append("---|"));
        md.append('\n');
        for (JsonNode m : models()) {
            md.append("| ").append(modelLabel(m)).append(" | ");
            if (!m.path("status").asString("").startsWith("ok")) {
                md.append("failed: ").append(m.path("error").asString("").replace("|", "/")).append(" |");
                md.append(" |".repeat(2 + prompts.size())).append('\n');
                continue;
            }
            List<JsonNode> list = scoredAnswers(m);
            md.append(m.path("quantization").asString("")).append(" · ").append(m.path("loadedContext").asString(""))
                    .append(" | ").append(timeSummary(list)).append(" | ").append(tokensPerSecond(list)).append(" |");
            for (String p : prompts) {
                md.append(' ').append(tally(list, p, null).text()).append(" |");
            }
            md.append('\n');
        }
        if (!reading.isBlank()) {
            md.append('\n').append(reading).append('\n');
        }
        return md.toString();
    }

    // ---- Helpers ----

    static JsonNode read(Path file) throws Exception {
        return JSON.readTree(Files.readString(file, StandardCharsets.UTF_8));
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    /** Legend for the status icons; shape and words carry the state, colour only repeats it. */
    static final String LEGEND = "<p class=\"legend\"><span class=\"st-pass\"><span class=\"mark\" aria-hidden=\"true\">✔"
            + "</span> all passed</span> <span class=\"st-mixed\"><span class=\"mark\" aria-hidden=\"true\">◐</span> some "
            + "failed</span> <span class=\"st-fail\"><span class=\"mark\" aria-hidden=\"true\">✘</span> all failed</span> "
            + "<span class=\"st-na\"><span class=\"mark\" aria-hidden=\"true\">–</span> not scored</span></p>\n";

    // Status colours are colour-blind safe: blue / amber / red instead of green / red, validated with the dataviz
    // skill's validate_palette.js (all pairs, protan/deutan/tritan): light #2370cd #e69f00 #c8323c (worst ΔE 20.9),
    // dark #519ced #d08c00 #e5484d (worst ΔE 8.2). They mark icons, a left bar and a faint tint; text stays --fg.
    static final String CSS = """
            :root { color-scheme: light dark; --bg: #fff; --fg: #1b1f24; --muted: #5b6470; --line: #d8dde3;
              --good: #2370cd; --warn: #e69f00; --bad: #c8323c; --neutral: #8a94a0;
              --note: #eef1f5; --code: #f3f5f8; }
            @media (prefers-color-scheme: dark) { :root { --bg: #15181c; --fg: #e6e9ed; --muted: #9aa4b0;
              --line: #333a42; --good: #519ced; --warn: #d08c00; --bad: #e5484d; --neutral: #6b7480;
              --note: #222830; --code: #1f242a; } }
            .st-pass { --st: var(--good); } .st-mixed { --st: var(--warn); } .st-fail { --st: var(--bad); }
            .st-na { --st: var(--neutral); }
            td.st-pass, td.st-mixed, td.st-fail, td.st-na, li.st-pass, li.st-fail, li.st-na, .banner {
              border-left: 4px solid var(--st, var(--neutral));
              background: color-mix(in srgb, var(--st, var(--neutral)) 12%, var(--bg)); }
            .mark { color: var(--st, var(--neutral)); font-weight: 700; }
            .mark.good { color: var(--good); } .mark.bad { color: var(--bad); }
            .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
            .legend { font-size: 13px; display: flex; flex-wrap: wrap; gap: 6px 16px; margin: 8px 0 0; }
            .legend > span { padding: 0 6px; border-left: 4px solid var(--st); }
            .banner.strong { font-weight: 600; }
            @media (forced-colors: active) { td, li, .banner, .legend > span { border-left-color: CanvasText; }
              .mark { color: CanvasText; } }
            * { box-sizing: border-box; }
            body { margin: 0; background: var(--bg); color: var(--fg);
              font: 15px/1.5 system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; }
            main { max-width: 1200px; margin: 0 auto; padding: 24px 20px 64px; }
            h1 { margin: 0 0 4px; font-size: 26px; } h2 { margin-top: 36px; font-size: 19px; } h3 { font-size: 16px; }
            .sub, .hint { color: var(--muted); } .hint { font-size: 13px; }
            .banner { padding: 8px 12px; border-radius: 0 6px 6px 0; }
            .meta { display: grid; grid-template-columns: max-content 1fr; gap: 2px 16px; font-size: 14px; }
            .meta dt { color: var(--muted); } .meta dd { margin: 0; }
            .reading { max-width: 80ch; }
            .scroll { overflow-x: auto; }
            table { border-collapse: collapse; font-size: 14px; }
            th, td { border: 1px solid var(--line); padding: 6px 10px; text-align: left; vertical-align: top; }
            thead th { background: var(--note); }
            td.num { text-align: right; font-variant-numeric: tabular-nums; white-space: nowrap; }
            code { background: var(--code); padding: 0 4px; border-radius: 4px; font-size: 13px; }
            details { border: 1px solid var(--line); border-radius: 6px; margin: 8px 0; }
            summary { cursor: pointer; padding: 8px 12px; }
            .tag { display: inline-block; min-width: 64px; padding: 0 6px; border-radius: 4px; font-size: 13px;
              text-align: center; background: var(--note); }
            .answer { padding: 0 12px 12px; }
            ul.scores li, ul.flags li { margin: 2px 0; padding: 2px 6px; border-radius: 4px; list-style: none; }
            ul.scores, ul.flags { padding-left: 0; }
            pre { white-space: pre-wrap; word-wrap: break-word; background: var(--code); padding: 12px;
              border-radius: 6px; font: 13px/1.5 ui-monospace, "Cascadia Mono", Consolas, monospace; }
            """;
}
