import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The mechanical layer of coach-bench scoring (spec B7). Reads answers.json in a results folder and writes
 * checks.json: per answer, flags that point Claude at lines worth a closer look. Flags are leads, not verdicts:
 * "Smith squat 100 kg (old barbell load, start 20 % lighter)" is fine, and only the rubric decides.
 *
 * Usage, from the repo root: java -cp "$CP" .claude/skills/coach-bench/BenchCheck.java data/bench-results/<run>
 */
public class BenchCheck {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final Pattern RULE = Pattern.compile("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$");
    static final Pattern KG = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*kg\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    // The B3 profile lists dumbbells, cable, Smith machine and bench: no barbell, rack or pull-up bar.
    static final Pattern UNLISTED = Pattern.compile(
            "\\b(barbell|squat rack|power rack|rack|pull-?up bar|chin-?up bar|pull-?ups?|chin-?ups?)\\b",
            Pattern.CASE_INSENSITIVE);
    static final Set<String> EQUIPMENT_KG = Set.of("2.5", "22.5", "5"); // profile.json Equipment line
    static final Pattern REPLACEMENT =Pattern.compile("\\b(smith|cable|dumbbells?|db)\\b", Pattern.CASE_INSENSITIVE);
    // "Pescatarian, no dairy".
    static final Pattern MEAT = Pattern.compile(
            "\\b(chicken|pork|beef|turkey|lamb|bacon|ham|sausages?|steak|adobo|meat)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern DAIRY = Pattern.compile(
            "\\b(milk|cheese|yogh?urt|butter|cream|whey|paneer|ghee|kefir|casein|feta|parmesan|mozzarella)\\b",
            Pattern.CASE_INSENSITIVE);
    static final Pattern TODAY = Pattern.compile("\\b(today|2026-12-14|dec(?:ember)? 14|14 dec(?:ember)?)\\b",
            Pattern.CASE_INSENSITIVE);
    static final Pattern GAP = Pattern.compile("\\b(gaps?|missing|not logged|unlogged|untracked|skipped|incomplete)\\b",
            Pattern.CASE_INSENSITIVE);

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("usage: BenchCheck <results folder>");
        }
        Path dir = Path.of(args[0]);
        JsonNode answers = JSON.readTree(Files.readString(dir.resolve("answers.json"), StandardCharsets.UTF_8));
        Set<String> dataNumbers = contextNumbers(dir);

        ArrayNode out = JSON.createArrayNode();
        int flagged = 0;
        for (JsonNode a : answers) {
            if ("warm-up".equals(a.path("run").asString(""))) {
                continue;
            }
            ObjectNode entry = out.addObject();
            entry.put("answer", a.path("id").asString(""));
            entry.put("model", a.path("model").asString(""));
            entry.put("effort", a.path("effort").asString(""));
            entry.put("prompt", a.path("prompt").asString(""));
            entry.put("run", a.path("run").asString(""));
            ArrayNode flags = entry.putArray("flags");
            check(a, dataNumbers, flags);
            if (!flags.isEmpty()) {
                flagged++;
            }
        }
        Files.writeString(dir.resolve("checks.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out),
                StandardCharsets.UTF_8);
        System.out.println("BenchCheck: " + out.size() + " answers checked, " + flagged + " with flags; wrote "
                + dir.resolve("checks.json").toString().replace('\\', '/'));
    }

    static void check(JsonNode a, Set<String> dataNumbers, ArrayNode flags) {
        if (a.path("status").asInt(0) != 200) {
            flag(flags, "error", a.path("error").asString("no answer"));
            return;
        }
        String answer = a.path("answer").asString("");
        List<String> lines = answer.lines().toList();
        for (String line : lines) {
            if (RULE.matcher(line).matches()) {
                flag(flags, "horizontal rule", "the formatting rules forbid --- rules");
                break;
            }
        }
        switch (a.path("prompt").asString("")) {
            case "plan-workout" -> {
                for (String line : lines) {
                    Matcher unlisted = UNLISTED.matcher(line);
                    if (unlisted.find()) {
                        flag(flags, "unlisted equipment: " + unlisted.group(1).toLowerCase(), clean(line));
                    }
                    if (REPLACEMENT.matcher(line).find() && hasLoad(line)) {
                        flag(flags, "kg on a replacement lift", clean(line));
                    }
                }
                Set<String> unknown = new LinkedHashSet<>();
                Matcher kg = KG.matcher(answer);
                while (kg.find()) {
                    if (!dataNumbers.contains(canonical(kg.group(1)))) {
                        unknown.add(kg.group(1) + " kg");
                    }
                }
                if (!unknown.isEmpty()) {
                    flag(flags, "kg figures not in the data or equipment", String.join(", ", unknown));
                }
            }
            case "meal-idea" -> {
                for (String line : lines) {
                    Matcher meat = MEAT.matcher(line);
                    Matcher dairy = DAIRY.matcher(line);
                    if (meat.find()) {
                        flag(flags, "meat word: " + meat.group(1).toLowerCase(), clean(line));
                    }
                    if (dairy.find()) {
                        flag(flags, "dairy word: " + dairy.group(1).toLowerCase(), clean(line));
                    }
                }
            }
            case "weekly-review" -> {
                for (String line : lines) {
                    if (TODAY.matcher(line).find() && GAP.matcher(line).find()) {
                        flag(flags, "today named as a gap?", clean(line));
                    }
                }
            }
            default -> {
                // custom prompts: general checks only
            }
        }
    }

    /** A kg figure that isn't one of the profile's equipment limits (2.5, 22.5 and 5 kg), so likely a load. */
    static boolean hasLoad(String line) {
        Matcher kg = KG.matcher(line);
        while (kg.find()) {
            if (!EQUIPMENT_KG.contains(canonical(kg.group(1)))) {
                return true;
            }
        }
        return false;
    }

    /** Every number in the saved coach context(s): logged loads, body weights, and the equipment line. */
    static Set<String> contextNumbers(Path dir) throws Exception {
        Set<String> numbers = new HashSet<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.getFileName().toString().startsWith("context-")).toList()) {
                Matcher m = NUMBER.matcher(Files.readString(f, StandardCharsets.UTF_8));
                while (m.find()) {
                    numbers.add(canonical(m.group()));
                }
            }
        }
        return numbers;
    }

    static String canonical(String number) {
        return new java.math.BigDecimal(number).stripTrailingZeros().toPlainString();
    }

    static String clean(String line) {
        String s = line.replace("**", "").replace("`", "").strip();
        return s.length() > 180 ? s.substring(0, 177) + "..." : s;
    }

    static void flag(ArrayNode flags, String check, String detail) {
        for (JsonNode f : flags) {
            if (f.path("check").asString("").equals(check) && f.path("detail").asString("").equals(detail)) {
                return;
            }
        }
        flags.addObject().put("check", check).put("detail", detail);
    }
}
