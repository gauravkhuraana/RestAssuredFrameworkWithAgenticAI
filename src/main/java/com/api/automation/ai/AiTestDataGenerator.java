package com.api.automation.ai;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Asks an LLM for realistic or edge-case test data and maps it onto your POJOs.
 *
 * <pre>{@code
 * AiTestDataGenerator data = new AiTestDataGenerator();
 * assumeTrue(data.isAvailable(), "AI test data needs ANTHROPIC_API_KEY");
 * List<UserInput> users = data.generate(UserInput.class, 5, "valid Indian addresses, some with long names");
 * }</pre>
 *
 * Results are parsed strictly by Jackson into the target type, so malformed output fails fast.
 * For repeatable runs, save generated data with the CLI ({@code generate-data}) and commit the JSON.
 */
public class AiTestDataGenerator {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final LlmClient llm;

    public AiTestDataGenerator(LlmClient llm) {
        this.llm = llm;
    }

    public AiTestDataGenerator() {
        this(LlmClients.fromConfig());
    }

    public boolean isAvailable() {
        return llm.isAvailable();
    }

    public <T> List<T> generate(Class<T> type, int count, String guidance) {
        String raw = generateJson(type, count, guidance);
        try {
            JavaType listType = MAPPER.getTypeFactory().constructCollectionType(List.class, type);
            return MAPPER.readValue(raw, listType);
        } catch (Exception e) {
            throw new LlmClient.LlmException("Generated data does not match " + type.getSimpleName() + ": " + e.getMessage(), e);
        }
    }

    /** The generated JSON array as text (useful for saving to src/test/resources/testdata). */
    public String generateJson(Class<?> type, int count, String guidance) {
        if (count < 1 || count > 100) {
            throw new IllegalArgumentException("count must be between 1 and 100");
        }
        String user = PromptTemplates.render("test-data.user", Map.of(
                "count", count,
                "type", type.getName(),
                "fields", describeFields(type),
                "guidance", guidance == null || guidance.isBlank() ? "realistic, varied, valid values" : guidance));
        String answer = llm.complete(PromptTemplates.load("test-data.system"), user);
        List<String> blocks = PromptTemplates.codeBlocks(answer, "json");
        String json = blocks.isEmpty() ? answer.strip() : blocks.get(0).strip();
        if (!json.startsWith("[")) {
            throw new LlmClient.LlmException("Expected a JSON array but got: " + json.substring(0, Math.min(200, json.length())));
        }
        return json;
    }

    /** One line per field: {@code name: Type (enum values...)}. Inherited fields included. */
    static String describeFields(Class<?> type) {
        StringBuilder sb = new StringBuilder();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) {
                    continue;
                }
                sb.append("- ").append(jsonName(f)).append(": ").append(typeName(f.getGenericType()));
                if (f.getType().isEnum()) {
                    sb.append(" one of ").append(Arrays.stream(f.getType().getEnumConstants())
                            .map(e -> enumJsonValue((Enum<?>) e)).collect(Collectors.joining(", ", "[", "]")));
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static String jsonName(Field f) {
        com.fasterxml.jackson.annotation.JsonProperty p = f.getAnnotation(com.fasterxml.jackson.annotation.JsonProperty.class);
        return p != null && !p.value().isEmpty() ? p.value() : f.getName();
    }

    private static String typeName(Type t) {
        if (t instanceof ParameterizedType pt) {
            return ((Class<?>) pt.getRawType()).getSimpleName() + Arrays.stream(pt.getActualTypeArguments())
                    .map(AiTestDataGenerator::typeName).collect(Collectors.joining(", ", "<", ">"));
        }
        return t instanceof Class<?> c ? c.getSimpleName() : t.getTypeName();
    }

    private static String enumJsonValue(Enum<?> e) {
        try {
            return String.valueOf(MAPPER.writeValueAsString(e)).replace("\"", "");
        } catch (Exception ex) {
            return e.name();
        }
    }
}
