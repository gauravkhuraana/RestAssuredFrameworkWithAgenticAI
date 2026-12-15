package com.api.automation.config;

import com.api.automation.reporting.HttpExchangeRecorder;
import io.qameta.allure.restassured.AllureRestAssured;
import io.restassured.RestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.builder.ResponseSpecBuilder;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.LogConfig;
import io.restassured.filter.log.LogDetail;
import io.restassured.filter.log.RequestLoggingFilter;
import io.restassured.filter.log.ResponseLoggingFilter;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.ResponseSpecification;
import org.hamcrest.Matchers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/**
 * Builds REST Assured specifications from configuration.
 *
 * <p>Nothing here mutates REST Assured's global static state per test, so tests can run in parallel.
 * Every spec carries its own base URI, timeouts and filters (Allure attachment, HTTP exchange
 * recorder for failure triage, optional full logging).
 */
public final class RestAssuredConfig {
    private static final Logger logger = LoggerFactory.getLogger(RestAssuredConfig.class);
    private static final String USER_AGENT = "RestAssured-Agentic-Framework/2.0";

    private RestAssuredConfig() {
    }

    /** Kept for backwards compatibility. Specs are now self-contained, so there is nothing global to set up. */
    public static void setup() {
        logger.debug("RestAssuredConfig.setup() is a no-op: specs are built per client");
    }

    /** Base spec for the configured {@code base.url}. */
    public static RequestSpecification baseRequestSpec() {
        return baseRequestSpec(ConfigManager.getInstance().getBaseUrl());
    }

    /** Base spec for any base URL, with the configured timeouts, headers and filters. */
    public static RequestSpecification baseRequestSpec(String baseUrl) {
        ConfigManager config = ConfigManager.getInstance();
        Duration timeout = Duration.ofMillis(config.getApiTimeout());

        io.restassured.config.RestAssuredConfig raConfig = RestAssured.config()
                .httpClient(HttpClientConfig.httpClientConfig()
                        .connectTimeout(timeout)
                        .readTimeout(timeout))
                .logConfig(LogConfig.logConfig()
                        .enableLoggingOfRequestAndResponseIfValidationFails()
                        .blacklistHeader("Authorization", "X-API-Key", "Cookie", "Set-Cookie"));

        RequestSpecBuilder builder = new RequestSpecBuilder()
                .setBaseUri(baseUrl)
                .setConfig(raConfig)
                .setContentType(ContentType.JSON)
                .setAccept(ContentType.JSON)
                .addHeader("User-Agent", USER_AGENT)
                .addFilter(new HttpExchangeRecorder());

        if (config.getBooleanProperty("report.allure.enabled", true)) {
            builder.addFilter(new AllureRestAssured());
        }
        if (config.isHttpLoggingEnabled()) {
            builder.addFilter(new RequestLoggingFilter(LogDetail.ALL));
            builder.addFilter(new ResponseLoggingFilter(LogDetail.ALL));
        }
        return builder.build();
    }

    /** @deprecated use {@link #baseRequestSpec()}; kept for existing callers. */
    @Deprecated
    public static RequestSpecification getDefaultRequestSpec() {
        return baseRequestSpec();
    }

    /** Response spec that fails when a response takes longer than {@code api.timeout}. */
    public static ResponseSpecification getDefaultResponseSpec() {
        return new ResponseSpecBuilder()
                .expectResponseTime(Matchers.lessThan((long) ConfigManager.getInstance().getApiTimeout()))
                .build();
    }

    /** Base spec with the configured {@code auth.type} applied. */
    public static RequestSpecification getAuthenticatedRequestSpec() {
        ConfigManager config = ConfigManager.getInstance();
        RequestSpecification spec = RestAssured.given().spec(baseRequestSpec());
        return com.api.automation.auth.AuthHandler.applyAuth(spec,
                com.api.automation.auth.AuthHandler.AuthType.fromConfig(config.getAuthType()));
    }

    /**
     * @deprecated resetting REST Assured's global state while other tests run in parallel breaks them.
     * This method now does nothing.
     */
    @Deprecated
    public static void reset() {
        logger.debug("RestAssuredConfig.reset() is a no-op");
    }

    /** True when running under a CI server (GitHub Actions, Azure DevOps, GitLab, Jenkins...). */
    public static boolean isRunningInCI() {
        return "true".equalsIgnoreCase(System.getenv("CI"))
                || "true".equalsIgnoreCase(System.getenv("GITHUB_ACTIONS"))
                || System.getenv("TF_BUILD") != null
                || System.getenv("JENKINS_URL") != null;
    }
}
