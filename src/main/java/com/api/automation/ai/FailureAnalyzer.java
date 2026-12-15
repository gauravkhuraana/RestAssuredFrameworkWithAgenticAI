package com.api.automation.ai;

import com.api.automation.config.ConfigManager;
import com.api.automation.reporting.FailureContextExtension;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Triage of failed tests.
 *
 * <p>Reads JUnit XML reports (Surefire/Failsafe) and the HTTP context saved by
 * {@link FailureContextExtension}, groups failures with the same signature, classifies each group
 * with fast heuristics, and, when an LLM is available, asks it for root causes and fixes.
 * Writes {@code failure-analysis.md} and {@code failure-analysis.json} to the output directory.
 *
 * <p>Runs fully offline when no LLM is configured (heuristics only).
 */
public class FailureAnalyzer {
    private static final Logger logger = LoggerFactory.getLogger(FailureAnalyzer.class);
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final int MAX_GROUPS_FOR_LLM = 25;
    private static final int MAX_DETAIL_LINES = 30;

    /** One failed or errored test case. */
    public record Failure(String className, String testName, String kind, String type, String message,
                          String details, JsonNode httpContext) {
        public String id() {
            return className + "#" + testName;
        }
    }

    /** Failures sharing the same exception type and normalised message. */
    public record Group(String signature, String category, String hint, List<Failure> failures) {
    }

    /** Totals across the reports and the analysed groups. */
    public record Result(int total, int failed, int errored, int skipped, List<Group> groups,
                         String aiAnalysis, String llm, Path markdownReport) {
    }

    private final LlmClient llm;

    public FailureAnalyzer(LlmClient llm) {
        this.llm = llm;
    }

    public FailureAnalyzer() {
        this(LlmClients.fromConfig());
    }

    public Result analyze(Path reportsDir, Path contextDir, Path outputDir) throws IOException {
        int[] totals = new int[4];
        List<Failure> failures = readReports(reportsDir, contextDir, totals);
        List<Group> groups = group(failures);

        String aiAnalysis = null;
        if (!groups.isEmpty() && llm.isAvailable()) {
            try {
                aiAnalysis = llm.complete(PromptTemplates.load("triage.system"), buildPrompt(groups, failures.size()));
            } catch (LlmClient.LlmException e) {
                logger.warn("AI triage skipped: {}", e.getMessage());
                aiAnalysis = "_AI analysis failed: " + e.getMessage() + "_";
            }
        }

        Files.createDirectories(outputDir);
        Path md = outputDir.resolve("failure-analysis.md");
        Result result = new Result(totals[0], totals[1], totals[2], totals[3], groups, aiAnalysis, llm.describe(), md);
        Files.writeString(md, toMarkdown(result), StandardCharsets.UTF_8);
        MAPPER.writeValue(outputDir.resolve("failure-analysis.json").toFile(), Map.of(
                "total", result.total(), "failed", result.failed(), "errored", result.errored(),
                "skipped", result.skipped(), "groups", result.groups(), "llm", result.llm()));
        return result;
    }

    // ------------------------------------------------------------------ reading

    List<Failure> readReports(Path reportsDir, Path contextDir, int[] totals) throws IOException {
        List<Failure> failures = new ArrayList<>();
        if (!Files.isDirectory(reportsDir)) {
            logger.warn("No test reports at {}", reportsDir.toAbsolutePath());
            return failures;
        }
        DocumentBuilder builder = newDocumentBuilder();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(reportsDir, "TEST-*.xml")) {
            for (Path file : files) {
                Document doc;
                try {
                    doc = builder.parse(file.toFile());
                } catch (Exception e) {
                    logger.warn("Skipping unreadable report {}: {}", file, e.getMessage());
                    continue;
                }
                NodeList cases = doc.getElementsByTagName("testcase");
                for (int i = 0; i < cases.getLength(); i++) {
                    Element tc = (Element) cases.item(i);
                    totals[0]++;
                    Element problem = firstChild(tc, "failure");
                    String kind = "failure";
                    if (problem == null) {
                        problem = firstChild(tc, "error");
                        kind = "error";
                    }
                    if (problem == null) {
                        if (firstChild(tc, "skipped") != null) {
                            totals[3]++;
                        }
                        continue;
                    }
                    totals["failure".equals(kind) ? 1 : 2]++;
                    String className = tc.getAttribute("classname");
                    String name = tc.getAttribute("name").replaceAll("\\(.*\\)$", "");
                    failures.add(new Failure(className, name, kind, problem.getAttribute("type"),
                            problem.getAttribute("message"), firstLines(problem.getTextContent(), MAX_DETAIL_LINES),
                            readContext(contextDir, className, name)));
                }
            }
        }
        return failures;
    }

    private static JsonNode readContext(Path contextDir, String className, String method) {
        if (contextDir == null) {
            return null;
        }
        String fileName = (className + "#" + method).replaceAll("[^A-Za-z0-9._#-]", "_") + ".json";
        Path file = contextDir.resolve(fileName);
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return MAPPER.readTree(file.toFile());
        } catch (IOException e) {
            return null;
        }
    }

    private static DocumentBuilder newDocumentBuilder() {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setExpandEntityReferences(false);
            return f.newDocumentBuilder();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot create XML parser", e);
        }
    }

    private static Element firstChild(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        return list.getLength() == 0 ? null : (Element) list.item(0);
    }

    // ------------------------------------------------------------------ grouping + heuristics

    List<Group> group(List<Failure> failures) {
        Map<String, List<Failure>> bySignature = new LinkedHashMap<>();
        for (Failure f : failures) {
            bySignature.computeIfAbsent(signature(f), k -> new ArrayList<>()).add(f);
        }
        List<Group> groups = new ArrayList<>();
        bySignature.forEach((sig, list) -> {
            String[] classification = classify(list.get(0));
            groups.add(new Group(sig, classification[0], classification[1], list));
        });
        groups.sort((a, b) -> Integer.compare(b.failures().size(), a.failures().size()));
        return groups;
    }

    static String signature(Failure f) {
        String msg = f.message() == null ? "" : f.message();
        msg = msg.replaceAll("[0-9a-fA-F]{8}-[0-9a-fA-F-]{27,}", "<uuid>")
                .replaceAll("\\b\\d{4,}\\b", "<n>")
                .replaceAll("\\s+", " ");
        if (msg.length() > 160) {
            msg = msg.substring(0, 160);
        }
        return simpleName(f.type()) + ": " + msg.trim();
    }

    private static final Pattern STATUS_EXPECTED = Pattern.compile(
            "(?i)expected:?\\s*<?\\s*(\\d{3})\\s*>?\\s*but was:?\\s*<?\\s*(\\d{3})");
    private static final Pattern STATUS_MENTION = Pattern.compile("(?i)status code[^0-9]{0,20}(\\d{3})");

    /** Returns {category, short hint}. */
    static String[] classify(Failure f) {
        String text = ((f.type() == null ? "" : f.type()) + " " + (f.message() == null ? "" : f.message()) + " "
                + (f.details() == null ? "" : f.details())).toLowerCase(Locale.ROOT);

        if (containsAny(text, "unknownhostexception", "connectexception", "connection refused", "no route to host",
                "sockettimeoutexception", "httptimeoutexception", "timed out", "sslhandshake", "connection reset")) {
            return new String[]{"ENVIRONMENT", "Network/timeout problem reaching the API: check base.url, VPN/proxy and service health."};
        }
        if (containsAny(text, "missing configuration", "illegalstateexception: missing", "no llm configured")) {
            return new String[]{"AUTH_CONFIG", "Configuration value missing; see the message for the key and env var to set."};
        }

        Integer actual = actualStatus(f, text);
        if (actual != null) {
            if (actual == 401 || actual == 403) {
                return new String[]{"AUTH_CONFIG", "API returned " + actual + ": credentials/token missing, expired or lacking permission."};
            }
            if (actual == 429) {
                return new String[]{"ENVIRONMENT", "Rate limited (429): lower parallel.threads or add retry/backoff."};
            }
            if (actual == 502 || actual == 503 || actual == 504) {
                return new String[]{"ENVIRONMENT", "Gateway/service unavailable (" + actual + "): the API or its dependency was down."};
            }
            if (actual >= 500) {
                return new String[]{"PRODUCT_BUG", "Server error " + actual + ": likely an API defect; attach the request from the HTTP context."};
            }
            if (actual == 404 || actual == 409) {
                return new String[]{"TEST_DATA", "Got " + actual + ": the resource the test relies on is missing or conflicts (data setup / test order)."};
            }
            if (actual == 400 || actual == 422) {
                return new String[]{"TEST_BUG", "Validation error " + actual + ": request payload or contract changed; compare with the API spec."};
            }
        }
        if (containsAny(text, "nullpointerexception", "classcastexception", "jsonmappingexception", "unrecognizedpropertyexception",
                "mismatchedinputexception", "deserializ")) {
            return new String[]{"TEST_BUG", "Test/model code failed (null value or JSON mapping): response shape may have changed."};
        }
        if (containsAny(text, "assertionfailederror", "assertionerror", "expected")) {
            return new String[]{"TEST_BUG", "Assertion mismatch: the API response differs from the expectation; decide if test or API is wrong."};
        }
        return new String[]{"UNKNOWN", "No clear pattern; inspect the stack trace and HTTP context."};
    }

    private static Integer actualStatus(Failure f, String text) {
        Matcher m = STATUS_EXPECTED.matcher(text);
        if (m.find()) {
            return Integer.parseInt(m.group(2));
        }
        if (f.httpContext() != null) {
            JsonNode exchanges = f.httpContext().path("httpExchanges");
            if (exchanges.isArray() && !exchanges.isEmpty()) {
                int status = exchanges.get(exchanges.size() - 1).path("status").asInt(0);
                if (status >= 400) {
                    return status;
                }
            }
        }
        m = STATUS_MENTION.matcher(text);
        if (m.find()) {
            int s = Integer.parseInt(m.group(1));
            return s >= 400 ? s : null;
        }
        return null;
    }

    // ------------------------------------------------------------------ prompt + report

    String buildPrompt(List<Group> groups, int count) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Group g : groups) {
            if (++n > MAX_GROUPS_FOR_LLM) {
                sb.append("\n(").append(groups.size() - MAX_GROUPS_FOR_LLM).append(" more groups omitted)\n");
                break;
            }
            Failure first = g.failures().get(0);
            sb.append("### Group ").append(n).append(": ").append(first.id())
                    .append(g.failures().size() > 1 ? " (+" + (g.failures().size() - 1) + " similar)" : "").append('\n');
            sb.append("Heuristic: ").append(g.category()).append(" - ").append(g.hint()).append('\n');
            sb.append("Exception: ").append(first.type()).append('\n');
            sb.append("Message: ").append(first.message()).append('\n');
            sb.append("Stack (trimmed):\n```\n").append(first.details()).append("\n```\n");
            if (first.httpContext() != null && first.httpContext().has("httpExchanges")) {
                sb.append("HTTP exchanges (secrets masked, bodies truncated):\n```json\n")
                        .append(first.httpContext().get("httpExchanges").toPrettyString()).append("\n```\n");
            }
            if (g.failures().size() > 1) {
                sb.append("Also affected: ");
                g.failures().stream().skip(1).limit(10).forEach(f -> sb.append(f.id()).append("; "));
                sb.append('\n');
            }
            sb.append('\n');
        }
        return PromptTemplates.render("triage.user", Map.of(
                "count", count,
                "environment", ConfigManager.getInstance().getEnvironment(),
                "failures", sb.toString()));
    }

    static String toMarkdown(Result r) {
        StringBuilder sb = new StringBuilder("# Test failure analysis\n\n");
        sb.append(String.format("Tests: **%d**, failed: **%d**, errors: **%d**, skipped: **%d**. LLM: %s%n%n",
                r.total(), r.failed(), r.errored(), r.skipped(), r.llm()));
        if (r.groups().isEmpty()) {
            sb.append(r.total() == 0 ? "No test reports found.\n" : "No failures. :tada:\n");
            return sb.toString();
        }
        sb.append("## Heuristic triage\n\n| # | Category | Tests | Signature | Hint |\n|---|---|---|---|---|\n");
        int i = 0;
        for (Group g : r.groups()) {
            sb.append("| ").append(++i).append(" | ").append(g.category()).append(" | ").append(g.failures().size())
                    .append(" | `").append(escape(g.signature())).append("` | ").append(escape(g.hint())).append(" |\n");
        }
        sb.append("\n<details><summary>Affected tests</summary>\n\n");
        i = 0;
        for (Group g : r.groups()) {
            sb.append("**").append(++i).append(".** ");
            g.failures().forEach(f -> sb.append('`').append(f.id()).append("` "));
            sb.append("\n\n");
        }
        sb.append("</details>\n\n");
        if (r.aiAnalysis() != null) {
            sb.append("## AI analysis\n\n").append(r.aiAnalysis().strip()).append('\n');
        } else {
            sb.append("_AI analysis not run (no LLM configured). Set ANTHROPIC_API_KEY to add root-cause suggestions._\n");
        }
        return sb.toString();
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("|", "\\|").replace("`", "'").replace("\n", " ");
    }

    private static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static String simpleName(String type) {
        if (type == null || type.isBlank()) {
            return "Failure";
        }
        int i = type.lastIndexOf('.');
        return i < 0 ? type : type.substring(i + 1);
    }

    private static String firstLines(String text, int max) {
        if (text == null) {
            return "";
        }
        String[] lines = text.strip().split("\\R");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(max, lines.length); i++) {
            sb.append(lines[i]).append('\n');
        }
        if (lines.length > max) {
            sb.append("... (").append(lines.length - max).append(" more lines)\n");
        }
        return sb.toString();
    }
}
