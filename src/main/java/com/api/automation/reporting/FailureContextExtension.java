package com.api.automation.reporting;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JUnit extension that saves the HTTP exchanges of a failing test to
 * {@code target/ai-triage/context/<Class>#<method>.json}.
 *
 * <p>It is registered automatically for every test through JUnit's extension auto-detection
 * ({@code META-INF/services}), so tests do not need to extend any base class. The AI failure
 * analyzer ({@code mvn exec:java -Dexec.args="triage"}) reads these files.
 */
public class FailureContextExtension implements BeforeEachCallback, TestWatcher {
    private static final Logger logger = LoggerFactory.getLogger(FailureContextExtension.class);
    public static final Path CONTEXT_DIR = Path.of("target", "ai-triage", "context");
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @Override
    public void beforeEach(ExtensionContext context) {
        HttpExchangeRecorder.clear();
    }

    @Override
    public void testFailed(ExtensionContext context, Throwable cause) {
        String className = context.getRequiredTestClass().getName();
        String method = context.getTestMethod().map(m -> m.getName()).orElse(context.getDisplayName());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("testClass", className);
        data.put("testMethod", method);
        data.put("displayName", context.getDisplayName());
        data.put("exception", cause.getClass().getName());
        data.put("message", cause.getMessage());
        data.put("stackTrace", shortStackTrace(cause));
        data.put("httpExchanges", HttpExchangeRecorder.recent());

        try {
            Files.createDirectories(CONTEXT_DIR);
            String fileName = (className + "#" + method).replaceAll("[^A-Za-z0-9._#-]", "_") + ".json";
            MAPPER.writeValue(CONTEXT_DIR.resolve(fileName).toFile(), data);
        } catch (IOException e) {
            logger.warn("Could not write failure context for {}#{}: {}", className, method, e.getMessage());
        }
    }

    private static String shortStackTrace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        String[] lines = sw.toString().split("\\R");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(lines.length, 25); i++) {
            sb.append(lines[i]).append('\n');
        }
        return sb.toString();
    }
}
