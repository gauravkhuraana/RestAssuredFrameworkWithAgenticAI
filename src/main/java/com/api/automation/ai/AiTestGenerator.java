package com.api.automation.ai;

import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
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

/**
 * Generates a service class and a JUnit test class per API area (OpenAPI tag) from an OpenAPI 3 or
 * Swagger 2 spec, using an LLM and the framework conventions in {@code ai/prompts/}.
 *
 * <p>Output goes to a review folder (default {@code target/ai/generated}) laid out like a Maven
 * project, so you can inspect, compile and copy what you want into {@code src/}. Nothing is
 * written into your sources unless you ask for it.
 *
 * <p>Without an LLM it writes the ready-made prompts ({@code *.prompt.md}) instead, which you can
 * paste into Claude, Claude Code or any coding agent. For deterministic, non-AI generation of
 * models and services, see {@code SwaggerImporter}.
 */
public class AiTestGenerator {
    private static final Logger logger = LoggerFactory.getLogger(AiTestGenerator.class);
    private static final int MAX_SCHEMA_CHARS = 3000;

    /** Options for one generation run. */
    public record Options(String specLocation, Path outputDir, String servicePackage, String testPackage,
                          String onlyGroup, String authType, int maxOperationsPerGroup) {
        public static Options defaults(String specLocation) {
            return new Options(specLocation, Path.of("target", "ai", "generated"),
                    "com.api.automation.services.generated", "com.api.automation.tests.generated",
                    null, "API_KEY", 25);
        }
    }

    /** What was produced for one API area. */
    public record GeneratedGroup(String group, List<Path> files, boolean usedLlm) {
    }

    private final LlmClient llm;

    public AiTestGenerator(LlmClient llm) {
        this.llm = llm;
    }

    public AiTestGenerator() {
        this(LlmClients.fromConfig());
    }

    public List<GeneratedGroup> generate(Options options) throws IOException {
        OpenAPI api = parse(options.specLocation());
        Map<String, List<String>> groups = describeOperations(api, options.maxOperationsPerGroup());
        String title = api.getInfo() != null && api.getInfo().getTitle() != null ? api.getInfo().getTitle() : "API";

        List<GeneratedGroup> results = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : groups.entrySet()) {
            String group = entry.getKey();
            if (options.onlyGroup() != null && !group.equalsIgnoreCase(options.onlyGroup())) {
                continue;
            }
            String base = toPascalCase(group);
            Map<String, Object> vars = new LinkedHashMap<>();
            vars.put("group", group);
            vars.put("specTitle", title);
            vars.put("servicePackage", options.servicePackage());
            vars.put("serviceClass", base + "Service");
            vars.put("testPackage", options.testPackage());
            vars.put("testClass", base + "ApiTest");
            vars.put("authType", options.authType());
            vars.put("operations", String.join("\n", entry.getValue()));

            String system = PromptTemplates.render("generate-tests.system",
                    Map.of("conventions", PromptTemplates.load("framework-conventions")));
            String user = PromptTemplates.render("generate-tests.user", vars);

            if (!llm.isAvailable()) {
                Path prompt = options.outputDir().resolve("prompts").resolve(base + ".prompt.md");
                write(prompt, "<!-- System prompt -->\n" + system + "\n\n<!-- User prompt -->\n" + user);
                results.add(new GeneratedGroup(group, List.of(prompt), false));
                continue;
            }

            logger.info("Generating tests for '{}' with {}", group, llm.describe());
            String answer = llm.complete(system, user);
            List<String> blocks = PromptTemplates.codeBlocks(answer, "java");
            List<Path> files = new ArrayList<>();
            if (blocks.isEmpty()) {
                Path raw = options.outputDir().resolve("raw").resolve(base + ".md");
                write(raw, answer);
                files.add(raw);
                logger.warn("No ```java blocks in the answer for '{}'; saved raw answer to {}", group, raw);
            }
            for (String code : blocks) {
                files.add(write(options.outputDir().resolve(sourcePath(code)), code));
            }
            results.add(new GeneratedGroup(group, files, true));
        }
        return results;
    }

    // ------------------------------------------------------------------ spec handling

    static OpenAPI parse(String location) {
        ParseOptions parseOptions = new ParseOptions();
        parseOptions.setResolve(true);
        parseOptions.setResolveFully(true);
        SwaggerParseResult result = new OpenAPIParser().readLocation(location, null, parseOptions);
        if (result == null || result.getOpenAPI() == null) {
            throw new IllegalArgumentException("Cannot read OpenAPI spec '" + location + "': "
                    + (result == null ? "no result" : result.getMessages()));
        }
        return result.getOpenAPI();
    }

    /** Operation summaries grouped by first tag (or first path segment), in spec order. */
    static Map<String, List<String>> describeOperations(OpenAPI api, int maxPerGroup) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        if (api.getPaths() == null) {
            return groups;
        }
        for (Map.Entry<String, PathItem> pathEntry : api.getPaths().entrySet()) {
            String path = pathEntry.getKey();
            for (Map.Entry<PathItem.HttpMethod, Operation> opEntry : pathEntry.getValue().readOperationsMap().entrySet()) {
                Operation op = opEntry.getValue();
                String group = op.getTags() != null && !op.getTags().isEmpty() ? op.getTags().get(0) : firstSegment(path);
                List<String> list = groups.computeIfAbsent(group, k -> new ArrayList<>());
                if (list.size() < maxPerGroup) {
                    list.add(describe(opEntry.getKey().name(), path, op, pathEntry.getValue()));
                }
            }
        }
        return groups;
    }

    private static String describe(String method, String path, Operation op, PathItem item) {
        StringBuilder sb = new StringBuilder("#### ").append(method).append(' ').append(path).append('\n');
        if (op.getOperationId() != null) {
            sb.append("operationId: ").append(op.getOperationId()).append('\n');
        }
        if (op.getSummary() != null) {
            sb.append("summary: ").append(op.getSummary()).append('\n');
        }
        if (op.getDescription() != null) {
            sb.append("description: ").append(truncate(op.getDescription(), 500)).append('\n');
        }
        if (op.getSecurity() != null && !op.getSecurity().isEmpty()) {
            sb.append("security: ").append(op.getSecurity()).append('\n');
        }
        List<Parameter> params = new ArrayList<>();
        if (item.getParameters() != null) {
            params.addAll(item.getParameters());
        }
        if (op.getParameters() != null) {
            params.addAll(op.getParameters());
        }
        for (Parameter p : params) {
            sb.append("param: ").append(p.getName()).append(" in ").append(p.getIn())
                    .append(Boolean.TRUE.equals(p.getRequired()) ? " (required)" : "")
                    .append(p.getSchema() != null && p.getSchema().getType() != null ? " type " + p.getSchema().getType() : "")
                    .append(p.getSchema() != null && p.getSchema().getEnum() != null ? " enum " + p.getSchema().getEnum() : "")
                    .append('\n');
        }
        if (op.getRequestBody() != null && op.getRequestBody().getContent() != null) {
            op.getRequestBody().getContent().forEach((type, media) ->
                    sb.append("requestBody (").append(type).append("):\n```json\n").append(schemaJson(media)).append("\n```\n"));
        }
        if (op.getResponses() != null) {
            for (Map.Entry<String, ApiResponse> r : op.getResponses().entrySet()) {
                sb.append("response ").append(r.getKey()).append(": ")
                        .append(r.getValue().getDescription() == null ? "" : r.getValue().getDescription()).append('\n');
                if (r.getKey().startsWith("2") && r.getValue().getContent() != null) {
                    r.getValue().getContent().entrySet().stream().findFirst().ifPresent(c ->
                            sb.append("```json\n").append(schemaJson(c.getValue())).append("\n```\n"));
                }
            }
        }
        return sb.toString();
    }

    private static String schemaJson(MediaType media) {
        if (media == null || media.getSchema() == null) {
            return "{}";
        }
        return truncate(Json.pretty(media.getSchema()), MAX_SCHEMA_CHARS);
    }

    // ------------------------------------------------------------------ helpers

    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern TYPE = Pattern.compile("public\\s+(?:final\\s+|abstract\\s+)?(?:class|interface|enum|record)\\s+(\\w+)");

    /** {@code src/test/java/...} for test classes, {@code src/main/java/...} otherwise. */
    static Path sourcePath(String code) {
        Matcher pkg = PACKAGE.matcher(code);
        Matcher type = TYPE.matcher(code);
        String packageName = pkg.find() ? pkg.group(1) : "generated";
        String className = type.find() ? type.group(1) : "Generated" + Math.abs(code.hashCode());
        boolean isTest = code.contains("@Test") || className.endsWith("Test") || className.endsWith("Tests");
        return Path.of(isTest ? "src/test/java" : "src/main/java")
                .resolve(packageName.replace('.', '/'))
                .resolve(className + ".java");
    }

    static String toPascalCase(String s) {
        StringBuilder sb = new StringBuilder();
        for (String part : s.split("[^A-Za-z0-9]+")) {
            if (!part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        String result = sb.length() == 0 ? "Api" : sb.toString();
        return Character.isDigit(result.charAt(0)) ? "Api" + result : result;
    }

    private static String firstSegment(String path) {
        for (String part : path.split("/")) {
            if (!part.isBlank() && !part.startsWith("{") && !part.matches("v\\d+")) {
                return part.toLowerCase(Locale.ROOT);
            }
        }
        return "root";
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "\n... (truncated)";
    }

    private static Path write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }
}
