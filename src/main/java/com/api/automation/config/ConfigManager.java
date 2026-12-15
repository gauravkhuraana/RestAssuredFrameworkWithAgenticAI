package com.api.automation.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Layered, thread-safe configuration.
 *
 * <p>A key such as {@code base.url} is resolved from the first source that defines it:
 * <ol>
 *   <li>JVM system property: {@code -Dbase.url=...}</li>
 *   <li>Environment variable: dots and dashes become underscores, upper-cased ({@code BASE_URL})</li>
 *   <li>An external file given with {@code -Dconfig.file=/path/to/file.properties} or {@code CONFIG_FILE}</li>
 *   <li>{@code config/local.properties} on the classpath (git-ignored; for your machine only)</li>
 *   <li>{@code config/<env>.properties} on the classpath, where env comes from {@code -Denv} / {@code ENV} (default {@code dev})</li>
 *   <li>{@code config/default.properties} on the classpath (shared defaults)</li>
 * </ol>
 *
 * <p>Values may reference other keys or environment variables with {@code ${NAME}} or
 * {@code ${NAME:default}}. Secrets should never be committed: put {@code ${MY_SECRET}} in the file
 * and supply {@code MY_SECRET} as an environment variable or CI secret.
 *
 * <p>Projects that use this framework as a dependency can ship their own {@code config/*.properties}
 * in {@code src/test/resources}; those come first on the test classpath and win.
 */
public final class ConfigManager {
    private static final Logger logger = LoggerFactory.getLogger(ConfigManager.class);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}:]+)(?::([^}]*))?}");
    private static final int MAX_PLACEHOLDER_DEPTH = 10;

    private final String environment;
    private final Properties fileProperties;
    private final Map<String, String> systemProperties;
    private final Map<String, String> environmentVariables;

    private static final class Holder {
        private static final ConfigManager INSTANCE = new ConfigManager();
    }

    private ConfigManager() {
        this(null, systemPropertiesAsMap(), System.getenv());
    }

    /**
     * Creates an isolated configuration. Mainly for unit tests and for tools that need to read
     * another environment's settings without touching the shared instance.
     *
     * @param environment          environment name, or null to resolve it from the given sources
     * @param systemProperties     values that take precedence over everything else
     * @param environmentVariables environment variables (e.g. {@code System.getenv()})
     */
    public ConfigManager(String environment, Map<String, String> systemProperties, Map<String, String> environmentVariables) {
        this.systemProperties = systemProperties == null ? Map.of() : Map.copyOf(systemProperties);
        this.environmentVariables = environmentVariables == null ? Map.of() : Map.copyOf(environmentVariables);
        this.environment = environment != null ? environment : firstNonBlank(
                this.systemProperties.get("env"), this.environmentVariables.get("ENV"), "dev");
        this.fileProperties = loadFiles();
    }

    public static ConfigManager getInstance() {
        return Holder.INSTANCE;
    }

    // ------------------------------------------------------------------ loading

    private Properties loadFiles() {
        Properties merged = new Properties();
        boolean found = loadClasspath(merged, "config/default.properties");
        found |= loadClasspath(merged, "config/" + environment + ".properties");
        if (!found) {
            logger.warn("No config/default.properties or config/{}.properties on the classpath; "
                    + "relying on system properties and environment variables only", environment);
        }
        loadClasspath(merged, "config/local.properties");

        String externalFile = firstNonBlank(systemProperties.get("config.file"), environmentVariables.get("CONFIG_FILE"), null);
        if (externalFile != null) {
            Path path = Path.of(externalFile);
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                merged.load(reader);
                logger.info("Loaded external configuration file: {}", path.toAbsolutePath());
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read config file " + path.toAbsolutePath(), e);
            }
        }
        logger.info("Configuration loaded for environment '{}'", environment);
        return merged;
    }

    private static boolean loadClasspath(Properties target, String resource) {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = ConfigManager.class.getClassLoader();
        }
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                return false;
            }
            Properties props = new Properties();
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            target.putAll(props);
            logger.debug("Loaded {}", resource);
            return true;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + resource, e);
        }
    }

    // ------------------------------------------------------------------ lookup

    /** Returns the resolved value, or null when no source defines the key. */
    public String getProperty(String key) {
        String raw = rawValue(key);
        return raw == null ? null : resolvePlaceholders(raw, 0);
    }

    /** Returns the resolved value, or {@code defaultValue} when it is missing or blank. */
    public String getProperty(String key, String defaultValue) {
        String value = getProperty(key);
        return (value == null || value.isBlank()) ? defaultValue : value;
    }

    /** Returns the value or throws an error that says exactly how to supply it. */
    public String getRequiredProperty(String key) {
        String value = getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(String.format(
                    "Missing configuration '%s' for environment '%s'. Set it in config/%s.properties, "
                            + "as environment variable %s, or with -D%s=...",
                    key, environment, environment, toEnvVarName(key), key));
        }
        return value;
    }

    public int getIntProperty(String key) {
        return Integer.parseInt(getRequiredProperty(key).trim());
    }

    public int getIntProperty(String key, int defaultValue) {
        String value = getProperty(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            logger.warn("Invalid integer for '{}': '{}', using default {}", key, value, defaultValue);
            return defaultValue;
        }
    }

    public boolean getBooleanProperty(String key) {
        return Boolean.parseBoolean(getProperty(key));
    }

    public boolean getBooleanProperty(String key, boolean defaultValue) {
        String value = getProperty(key);
        return (value == null || value.isBlank()) ? defaultValue : Boolean.parseBoolean(value.trim());
    }

    public String getEnvironment() {
        return environment;
    }

    /** All keys defined in the loaded files, resolved, with secrets masked. Handy for debugging. */
    public Map<String, String> describe() {
        Map<String, String> out = new HashMap<>();
        for (String key : fileProperties.stringPropertyNames()) {
            String value = getProperty(key);
            out.put(key, isSecretKey(key) ? mask(value) : value);
        }
        return Collections.unmodifiableMap(out);
    }

    private String rawValue(String key) {
        String value = systemProperties.get(key);
        if (value != null) {
            return value;
        }
        value = environmentVariables.get(toEnvVarName(key));
        if (value != null && !value.isBlank()) { // blank = unset (e.g. a CI secret that is not defined)
            return value;
        }
        return fileProperties.getProperty(key);
    }

    private String resolvePlaceholders(String value, int depth) {
        if (depth > MAX_PLACEHOLDER_DEPTH || !value.contains("${")) {
            return value;
        }
        Matcher matcher = PLACEHOLDER.matcher(value);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1).trim();
            String fallback = matcher.group(2);
            String replacement = environmentVariables.get(name);
            if (replacement != null && replacement.isBlank()) {
                replacement = null; // blank env var = unset, so the ${NAME:default} default applies
            }
            if (replacement == null) {
                replacement = systemProperties.get(name);
            }
            if (replacement == null) {
                String nested = rawValue(name);
                replacement = nested == null ? null : resolvePlaceholders(nested, depth + 1);
            }
            if (replacement == null) {
                replacement = fallback != null ? fallback : "";
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /** {@code auth.api.key} becomes {@code AUTH_API_KEY}. */
    public static String toEnvVarName(String key) {
        return key.replace('.', '_').replace('-', '_').toUpperCase(Locale.ROOT);
    }

    public static boolean isSecretKey(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        return k.contains("password") || k.contains("secret") || k.contains("token")
                || k.endsWith(".key") || k.contains("session");
    }

    public static String mask(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return value.length() <= 4 ? "****" : value.substring(0, 2) + "****" + value.substring(value.length() - 2);
    }

    private static Map<String, String> systemPropertiesAsMap() {
        Map<String, String> map = new HashMap<>();
        System.getProperties().forEach((k, v) -> map.put(String.valueOf(k), String.valueOf(v)));
        return map;
    }

    private static String firstNonBlank(String a, String b, String fallback) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        if (b != null && !b.isBlank()) {
            return b.trim();
        }
        return fallback;
    }

    // ------------------------------------------------------------------ typed accessors

    public String getBaseUrl() {
        return getRequiredProperty("base.url");
    }

    public int getApiTimeout() {
        return getIntProperty("api.timeout", 30000);
    }

    public int getRetryAttempts() {
        return getIntProperty("retry.attempts", 1);
    }

    public int getRetryDelay() {
        return getIntProperty("retry.delay", 1000);
    }

    /** Full request/response logging for every call (noisy; failures are always logged). */
    public boolean isHttpLoggingEnabled() {
        return getBooleanProperty("http.log.all", false);
    }

    public String getAuthType() {
        return getProperty("auth.type", "none");
    }

    public String getAuthToken() {
        return getProperty("auth.token", "");
    }

    public String getAuthUsername() {
        return getProperty("auth.username", "");
    }

    public String getAuthPassword() {
        return getProperty("auth.password", "");
    }

    public String getApiKey() {
        return getProperty("auth.api.key", "");
    }

    public String getApiKeyHeader() {
        return getProperty("auth.api.key.header", "X-API-Key");
    }

    public String getSessionId() {
        return getProperty("auth.session.id", "");
    }

    public String getOAuth2ClientId() {
        return getProperty("auth.oauth2.client.id", "");
    }

    public String getOAuth2ClientSecret() {
        return getProperty("auth.oauth2.client.secret", "");
    }

    public String getOAuth2TokenUrl() {
        return getProperty("auth.oauth2.token.url", "/oauth/token");
    }

    public String getOAuth2Scope() {
        return getProperty("auth.oauth2.scope", "");
    }
}
