package com.api.automation.auth;

import com.api.automation.config.ConfigManager;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Applies authentication to a request specification.
 *
 * <p>Supported: Bearer token, Basic, API key (header or query), cookie session and OAuth2 client
 * credentials. Credentials come from configuration ({@code auth.*} keys, typically
 * {@code ${ENV_VAR}} references) or are passed in explicitly.
 *
 * <p>OAuth2 tokens are fetched from {@code auth.oauth2.token.url} once and cached until shortly
 * before they expire, so parallel tests share one token instead of each requesting their own.
 */
public final class AuthHandler {
    private static final Logger logger = LoggerFactory.getLogger(AuthHandler.class);
    private static final ConfigManager config = ConfigManager.getInstance();
    private static final Map<String, CachedToken> TOKEN_CACHE = new ConcurrentHashMap<>();

    private AuthHandler() {
    }

    public enum AuthType {
        BEARER,
        BASIC,
        API_KEY,
        API_KEY_QUERY,
        COOKIE_SESSION,
        OAUTH2,
        NONE;

        /** Maps {@code auth.type} values such as {@code bearer}, {@code api_key}, {@code apikey}, {@code oauth2}. */
        public static AuthType fromConfig(String value) {
            if (value == null || value.isBlank()) {
                return NONE;
            }
            String v = value.trim().toUpperCase(Locale.ROOT).replace('-', '_');
            if (v.equals("APIKEY")) {
                return API_KEY;
            }
            if (v.equals("COOKIE") || v.equals("SESSION")) {
                return COOKIE_SESSION;
            }
            try {
                return AuthType.valueOf(v);
            } catch (IllegalArgumentException e) {
                logger.warn("Unknown auth.type '{}', no authentication will be applied", value);
                return NONE;
            }
        }
    }

    private record CachedToken(String value, Instant expiresAt) {
        boolean valid() {
            return Instant.now().isBefore(expiresAt);
        }
    }

    public static RequestSpecification applyAuth(RequestSpecification requestSpec, AuthType authType) {
        return switch (authType == null ? AuthType.NONE : authType) {
            case BEARER -> applyBearerToken(requestSpec);
            case BASIC -> applyBasicAuth(requestSpec);
            case API_KEY -> applyApiKey(requestSpec);
            case API_KEY_QUERY -> applyApiKeyAsQueryParam(requestSpec);
            case COOKIE_SESSION -> applyCookieSession(requestSpec);
            case OAUTH2 -> applyOAuth2(requestSpec);
            case NONE -> requestSpec;
        };
    }

    // ------------------------------------------------------------------ bearer / basic

    public static RequestSpecification applyBearerToken(RequestSpecification requestSpec) {
        return applyBearerToken(requestSpec, config.getAuthToken());
    }

    public static RequestSpecification applyBearerToken(RequestSpecification requestSpec, String token) {
        if (isBlank(token)) {
            logger.warn("Bearer token is empty: set auth.token (e.g. AUTH_TOKEN env var)");
            return requestSpec;
        }
        return requestSpec.header("Authorization", "Bearer " + token);
    }

    public static RequestSpecification applyBasicAuth(RequestSpecification requestSpec) {
        return applyBasicAuth(requestSpec, config.getAuthUsername(), config.getAuthPassword());
    }

    public static RequestSpecification applyBasicAuth(RequestSpecification requestSpec, String username, String password) {
        if (isBlank(username) || password == null) {
            logger.warn("Basic auth username/password not configured (auth.username / auth.password)");
            return requestSpec;
        }
        return requestSpec.header("Authorization", "Basic " + basic(username, password));
    }

    // ------------------------------------------------------------------ API key

    public static RequestSpecification applyApiKey(RequestSpecification requestSpec) {
        return applyApiKey(requestSpec, config.getApiKeyHeader());
    }

    public static RequestSpecification applyApiKey(RequestSpecification requestSpec, String headerName) {
        return applyApiKey(requestSpec, headerName, config.getApiKey());
    }

    public static RequestSpecification applyApiKey(RequestSpecification requestSpec, String headerName, String apiKey) {
        if (isBlank(apiKey)) {
            logger.warn("API key is empty: set auth.api.key (e.g. AUTH_API_KEY env var)");
            return requestSpec;
        }
        return requestSpec.header(headerName, apiKey);
    }

    public static RequestSpecification applyApiKeyAsQueryParam(RequestSpecification requestSpec) {
        return applyApiKeyAsQueryParam(requestSpec, config.getApiKey());
    }

    public static RequestSpecification applyApiKeyAsQueryParam(RequestSpecification requestSpec, String apiKey) {
        if (isBlank(apiKey)) {
            logger.warn("API key is empty for query param authentication");
            return requestSpec;
        }
        return requestSpec.queryParam(config.getProperty("auth.api.key.query.param", "api_key"), apiKey);
    }

    // ------------------------------------------------------------------ cookie session

    public static RequestSpecification applyCookieSession(RequestSpecification requestSpec) {
        return applyCookieSession(requestSpec, config.getSessionId());
    }

    public static RequestSpecification applyCookieSession(RequestSpecification requestSpec, String sessionId) {
        if (isBlank(sessionId)) {
            logger.warn("Session id is empty: set auth.session.id");
            return requestSpec;
        }
        return requestSpec.cookie(config.getProperty("auth.session.cookie", "session_id"), sessionId);
    }

    // ------------------------------------------------------------------ OAuth2 client credentials

    /**
     * OAuth2 client credentials with the configured client id/secret. If they are not set, falls back
     * to a static {@code auth.token} so demo environments keep working.
     */
    public static RequestSpecification applyOAuth2(RequestSpecification requestSpec) {
        String clientId = config.getOAuth2ClientId();
        String clientSecret = config.getOAuth2ClientSecret();
        if (isBlank(clientId) || isBlank(clientSecret)) {
            logger.debug("OAuth2 client credentials not configured, using auth.token");
            return applyBearerToken(requestSpec);
        }
        return applyOAuth2(requestSpec, clientId, clientSecret);
    }

    /** Fetches (or reuses a cached) client-credentials token and applies it as a Bearer header. */
    public static RequestSpecification applyOAuth2(RequestSpecification requestSpec, String clientId, String clientSecret) {
        return applyBearerToken(requestSpec, getOAuth2Token(clientId, clientSecret));
    }

    /** Returns a valid access token for the client, requesting a new one when needed. */
    public static String getOAuth2Token(String clientId, String clientSecret) {
        String tokenUrl = config.getOAuth2TokenUrl();
        String cacheKey = tokenUrl + "|" + clientId;
        CachedToken cached = TOKEN_CACHE.get(cacheKey);
        if (cached != null && cached.valid()) {
            return cached.value();
        }
        synchronized (TOKEN_CACHE) {
            cached = TOKEN_CACHE.get(cacheKey);
            if (cached != null && cached.valid()) {
                return cached.value();
            }
            CachedToken fresh = requestToken(tokenUrl, clientId, clientSecret);
            TOKEN_CACHE.put(cacheKey, fresh);
            return fresh.value();
        }
    }

    /** Forgets cached OAuth2 tokens (e.g. after rotating credentials). */
    public static void clearTokenCache() {
        TOKEN_CACHE.clear();
    }

    private static CachedToken requestToken(String tokenUrl, String clientId, String clientSecret) {
        RequestSpecification req = RestAssured.given()
                .contentType(ContentType.URLENC)
                .accept(ContentType.JSON)
                .formParam("grant_type", "client_credentials")
                .formParam("client_id", clientId)
                .formParam("client_secret", clientSecret);
        String scope = config.getOAuth2Scope();
        if (!isBlank(scope)) {
            req.formParam("scope", scope);
        }
        if (!tokenUrl.startsWith("http")) {
            req.baseUri(config.getBaseUrl());
        }
        Response response = req.post(tokenUrl);
        if (response.getStatusCode() >= 300) {
            throw new IllegalStateException("OAuth2 token request to " + tokenUrl + " failed with HTTP "
                    + response.getStatusCode() + ": " + response.getBody().asString());
        }
        String token = firstNonBlank(response.jsonPath().getString("access_token"),
                response.jsonPath().getString("data.access_token"));
        if (isBlank(token)) {
            throw new IllegalStateException("OAuth2 token response has no access_token: " + response.getBody().asString());
        }
        Integer expiresIn = firstNonNull(response.jsonPath().get("expires_in"), response.jsonPath().get("data.expires_in"));
        long lifetime = expiresIn == null ? 300 : Math.max(30, expiresIn - 30); // refresh 30s early
        logger.info("Obtained OAuth2 token for client {} (valid ~{}s)", clientId, lifetime);
        return new CachedToken(token, Instant.now().plusSeconds(lifetime));
    }

    // ------------------------------------------------------------------ helpers

    public static RequestSpecification applyCustomHeaders(RequestSpecification requestSpec, Map<String, String> headers) {
        return (headers == null || headers.isEmpty()) ? requestSpec : requestSpec.headers(headers);
    }

    /** Auth headers for the given type, e.g. to build a request outside REST Assured. */
    public static Map<String, String> getAuthHeaders(AuthType authType) {
        Map<String, String> headers = new HashMap<>();
        switch (authType) {
            case BEARER -> putIfPresent(headers, "Authorization", config.getAuthToken(), "Bearer ");
            case BASIC -> {
                if (!isBlank(config.getAuthUsername())) {
                    headers.put("Authorization", "Basic " + basic(config.getAuthUsername(), config.getAuthPassword()));
                }
            }
            case API_KEY -> putIfPresent(headers, config.getApiKeyHeader(), config.getApiKey(), "");
            case COOKIE_SESSION -> putIfPresent(headers, "Cookie", config.getSessionId(),
                    config.getProperty("auth.session.cookie", "session_id") + "=");
            case OAUTH2 -> {
                if (!isBlank(config.getOAuth2ClientId()) && !isBlank(config.getOAuth2ClientSecret())) {
                    headers.put("Authorization", "Bearer " + getOAuth2Token(config.getOAuth2ClientId(), config.getOAuth2ClientSecret()));
                } else {
                    putIfPresent(headers, "Authorization", config.getAuthToken(), "Bearer ");
                }
            }
            default -> {
            }
        }
        return headers;
    }

    private static void putIfPresent(Map<String, String> headers, String name, String value, String prefix) {
        if (!isBlank(value)) {
            headers.put(name, prefix + value);
        }
    }

    private static String basic(String username, String password) {
        return Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String firstNonBlank(String a, String b) {
        return !isBlank(a) ? a : b;
    }

    private static Integer firstNonNull(Object a, Object b) {
        Object v = a != null ? a : b;
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
