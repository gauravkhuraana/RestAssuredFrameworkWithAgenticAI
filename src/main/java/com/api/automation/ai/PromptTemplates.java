package com.api.automation.ai;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads prompt templates from {@code ai/prompts/<name>.md} on the classpath and fills
 * {@code {{placeholders}}}. Put a file with the same name in your project's
 * {@code src/test/resources/ai/prompts/} to override a prompt without changing framework code.
 */
public final class PromptTemplates {
    private static final Pattern VAR = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.-]+)\\s*}}");

    private PromptTemplates() {
    }

    public static String render(String name, Map<String, ?> variables) {
        return fill(load(name), variables);
    }

    public static String load(String name) {
        String resource = "ai/prompts/" + name + ".md";
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = PromptTemplates.class.getClassLoader();
        }
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Prompt template not found on classpath: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read prompt template " + resource, e);
        }
    }

    /** Replaces {@code {{key}}} with values; unknown keys are left as they are. */
    public static String fill(String template, Map<String, ?> variables) {
        Matcher m = VAR.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            Object value = variables.get(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(value == null ? m.group() : String.valueOf(value)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Returns the contents of every fenced code block with the given language (e.g. "java", "json"). */
    public static java.util.List<String> codeBlocks(String text, String language) {
        Pattern fence = Pattern.compile("```" + Pattern.quote(language) + "[^\\n]*\\n(.*?)```", Pattern.DOTALL);
        Matcher m = fence.matcher(text);
        java.util.List<String> blocks = new java.util.ArrayList<>();
        while (m.find()) {
            blocks.add(m.group(1).strip() + "\n");
        }
        return blocks;
    }
}
