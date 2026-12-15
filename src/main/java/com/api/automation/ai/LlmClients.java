package com.api.automation.ai;

import com.api.automation.config.ConfigManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Picks the {@link LlmClient} from configuration ({@code ai.provider}):
 * <ul>
 *   <li>{@code auto} (default): Claude when Anthropic credentials are present, otherwise offline</li>
 *   <li>{@code anthropic}: always Claude (fails at call time if no credentials)</li>
 *   <li>{@code none}: never call an LLM</li>
 *   <li>a fully qualified class name: your own {@link LlmClient} with a no-arg constructor</li>
 * </ul>
 */
public final class LlmClients {
    private static final Logger logger = LoggerFactory.getLogger(LlmClients.class);

    private LlmClients() {
    }

    public static LlmClient fromConfig() {
        return fromConfig(ConfigManager.getInstance(), System.getenv());
    }

    static LlmClient fromConfig(ConfigManager config, Map<String, String> env) {
        String provider = config.getProperty("ai.provider", "auto").trim();
        String model = config.getProperty("ai.model", AnthropicLlmClient.DEFAULT_MODEL);
        String effort = config.getProperty("ai.effort", "high");
        long maxTokens = config.getIntProperty("ai.max.tokens", 16000);

        switch (provider.toLowerCase(Locale.ROOT)) {
            case "none", "off", "false", "disabled":
                return new NoOpLlmClient("ai.provider=none");
            case "anthropic", "claude":
                return new AnthropicLlmClient(model, effort, maxTokens);
            case "auto", "":
                if (hasAnthropicCredentials(env)) {
                    LlmClient client = new AnthropicLlmClient(model, effort, maxTokens);
                    logger.info("AI features enabled: {}", client.describe());
                    return client;
                }
                return new NoOpLlmClient("no ANTHROPIC_API_KEY / ANTHROPIC_AUTH_TOKEN / ant profile found");
            default:
                return instantiate(provider);
        }
    }

    /** True when the Anthropic SDK can find credentials without any config file. */
    static boolean hasAnthropicCredentials(Map<String, String> env) {
        if (notBlank(env.get("ANTHROPIC_API_KEY")) || notBlank(env.get("ANTHROPIC_AUTH_TOKEN"))
                || notBlank(env.get("ANTHROPIC_PROFILE")) || notBlank(env.get("ANTHROPIC_IDENTITY_TOKEN_FILE"))) {
            return true;
        }
        // Profile written by `ant auth login`
        String configHome = env.getOrDefault("XDG_CONFIG_HOME", System.getProperty("user.home") + "/.config");
        return Files.isDirectory(Path.of(configHome, "anthropic"));
    }

    private static LlmClient instantiate(String className) {
        try {
            Class<?> type = Class.forName(className);
            if (!LlmClient.class.isAssignableFrom(type)) {
                throw new IllegalStateException(className + " does not implement " + LlmClient.class.getName());
            }
            return (LlmClient) type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot create LLM client '" + className + "' from ai.provider", e);
        }
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
