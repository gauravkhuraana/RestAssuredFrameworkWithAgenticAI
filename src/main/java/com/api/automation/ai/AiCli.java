package com.api.automation.ai;

import com.api.automation.reporting.FailureContextExtension;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Command line for the AI features. Run through Maven:
 * <pre>
 * mvn -q compile exec:java -Dexec.args="status"
 * mvn -q compile exec:java -Dexec.args="triage"
 * mvn -q compile exec:java -Dexec.args="generate-tests --spec sample-swagger.json --tag pet"
 * mvn -q compile exec:java -Dexec.args="generate-data --class com.api.automation.models.billpay.UserInput --count 5 --out src/test/resources/testdata/users-ai.json"
 * </pre>
 */
public final class AiCli {

    private AiCli() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("help") || args[0].equals("--help")) {
            printHelp();
            return;
        }
        Map<String, String> opts = parseOptions(args);
        switch (args[0]) {
            case "status" -> {
                LlmClient llm = LlmClients.fromConfig();
                System.out.println("LLM: " + llm.describe());
                System.out.println(llm.isAvailable()
                        ? "AI features are ON."
                        : "AI features are OFF (offline mode). Set ANTHROPIC_API_KEY or run `ant auth login` to enable.");
            }
            case "triage" -> {
                Path reports = Path.of(opts.getOrDefault("reports", "target/surefire-reports"));
                Path out = Path.of(opts.getOrDefault("out", "target/ai-triage"));
                FailureAnalyzer.Result result = new FailureAnalyzer()
                        .analyze(reports, FailureContextExtension.CONTEXT_DIR, out);
                System.out.printf("Analysed %d tests: %d failed, %d errors, %d groups. LLM: %s%n",
                        result.total(), result.failed(), result.errored(), result.groups().size(), result.llm());
                System.out.println("Report: " + result.markdownReport().toAbsolutePath());
                if (opts.containsKey("print")) {
                    System.out.println();
                    System.out.println(Files.readString(result.markdownReport(), StandardCharsets.UTF_8));
                }
            }
            case "generate-tests" -> {
                String spec = require(opts, "spec");
                AiTestGenerator.Options d = AiTestGenerator.Options.defaults(spec);
                AiTestGenerator.Options options = new AiTestGenerator.Options(spec,
                        Path.of(opts.getOrDefault("out", d.outputDir().toString())),
                        opts.getOrDefault("service-package", d.servicePackage()),
                        opts.getOrDefault("test-package", d.testPackage()),
                        opts.get("tag"),
                        opts.getOrDefault("auth", d.authType()).toUpperCase(),
                        Integer.parseInt(opts.getOrDefault("max-ops", String.valueOf(d.maxOperationsPerGroup()))));
                List<AiTestGenerator.GeneratedGroup> groups = new AiTestGenerator().generate(options);
                if (groups.isEmpty()) {
                    System.out.println("No matching operations found in " + spec);
                }
                for (AiTestGenerator.GeneratedGroup g : groups) {
                    System.out.println((g.usedLlm() ? "Generated " : "Wrote prompt for ") + g.group() + ":");
                    g.files().forEach(f -> System.out.println("  " + f));
                }
                if (!groups.isEmpty() && !groups.get(0).usedLlm()) {
                    System.out.println("\nNo LLM configured: paste these prompts into Claude / Claude Code / your coding agent,"
                            + " or set ANTHROPIC_API_KEY and run again.");
                } else if (!groups.isEmpty()) {
                    System.out.println("\nReview the files, then copy them into src/ and run: mvn test -Dtest=<NewTestClass>");
                }
            }
            case "generate-data" -> {
                Class<?> type = Class.forName(require(opts, "class"));
                int count = Integer.parseInt(opts.getOrDefault("count", "5"));
                AiTestDataGenerator generator = new AiTestDataGenerator();
                if (!generator.isAvailable()) {
                    System.err.println("generate-data needs an LLM. Set ANTHROPIC_API_KEY or run `ant auth login`.");
                    return;
                }
                String json = generator.generateJson(type, count, opts.get("guidance"));
                if (opts.containsKey("out")) {
                    Path out = Path.of(opts.get("out"));
                    if (out.getParent() != null) {
                        Files.createDirectories(out.getParent());
                    }
                    Files.writeString(out, json, StandardCharsets.UTF_8);
                    System.out.println("Wrote " + out.toAbsolutePath());
                } else {
                    System.out.println(json);
                }
            }
            default -> {
                System.err.println("Unknown command: " + args[0]);
                printHelp();
            }
        }
    }

    private static Map<String, String> parseOptions(String[] args) {
        Map<String, String> opts = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].startsWith("--")) {
                String key = args[i].substring(2);
                String value = (i + 1 < args.length && !args[i + 1].startsWith("--")) ? args[++i] : "true";
                opts.put(key, value);
            }
        }
        return opts;
    }

    private static String require(Map<String, String> opts, String key) {
        String v = opts.get(key);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("Missing --" + key);
        }
        return v;
    }

    private static void printHelp() {
        System.out.println("""
                AI tools for the REST Assured framework (all optional; offline fallbacks where possible)

                  status                                   Show which LLM is configured
                  triage [--reports DIR] [--out DIR] [--print]
                                                           Analyse failed tests (heuristics + AI root causes)
                  generate-tests --spec FILE_OR_URL [--tag TAG] [--out DIR] [--auth API_KEY|BEARER|...]
                                 [--service-package PKG] [--test-package PKG] [--max-ops N]
                                                           Generate service + test classes from OpenAPI
                  generate-data --class FQCN [--count N] [--guidance TEXT] [--out FILE]
                                                           Generate JSON test data for a model class

                Run with: mvn -q compile exec:java -Dexec.args="<command> [options]"
                Configure with ai.* keys (config/default.properties) and ANTHROPIC_API_KEY.
                """);
    }
}
