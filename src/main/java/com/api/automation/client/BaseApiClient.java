package com.api.automation.client;

import com.api.automation.auth.AuthHandler;
import com.api.automation.config.ConfigManager;
import com.api.automation.config.RestAssuredConfig;
import com.api.automation.retry.RetryHandler;
import com.api.automation.utils.JsonUtils;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Map;
import java.util.function.Function;

/**
 * Base class for API service objects ({@code UserService}, {@code OrderService}, ...).
 *
 * <h2>Parallel safety</h2>
 * A service instance can be shared by tests running on many threads at once. Everything set with the
 * fluent {@code with...} methods (auth, headers, query/path params, body) belongs to the <em>next request
 * made on the current thread only</em>: it lives in a {@link ThreadLocal} and is cleared after the request
 * runs, so values never leak into other requests or other threads.
 *
 * <p>Settings that should apply to every request of an instance (for example a default auth scheme)
 * go into the shared base spec with {@link #withDefaultAuth(AuthHandler.AuthType)} or
 * {@link #customizeBaseSpec(Function)}; call those while setting the instance up, before it is shared.
 *
 * <pre>{@code
 * public class OrderService extends BaseApiClient {
 *     public Response getOrder(String id) {
 *         return withAuth(AuthHandler.AuthType.BEARER).withPathParam("id", id).get("/orders/{id}");
 *     }
 * }
 * }</pre>
 */
public class BaseApiClient {
    protected static final Logger logger = LoggerFactory.getLogger(BaseApiClient.class);
    protected static final ConfigManager config = ConfigManager.getInstance();

    private volatile RequestSpecification baseSpec;
    private final ThreadLocal<RequestSpecification> pending = new ThreadLocal<>();

    /** Uses {@code base.url} and the other settings from the current environment's configuration. */
    public BaseApiClient() {
        this(RestAssuredConfig.baseRequestSpec());
    }

    /** Uses a different base URL, e.g. for a second service in the same test run. */
    public BaseApiClient(String baseUrl) {
        this(RestAssuredConfig.baseRequestSpec(baseUrl));
    }

    /** Uses a fully custom base specification. */
    public BaseApiClient(RequestSpecification baseSpec) {
        if (baseSpec == null) {
            throw new IllegalArgumentException("baseSpec must not be null");
        }
        this.baseSpec = baseSpec;
    }

    /** A client that sends the configured auth ({@code auth.type}) on every request. */
    public static BaseApiClient withAuthentication() {
        BaseApiClient client = new BaseApiClient();
        return client.withDefaultAuth(AuthHandler.AuthType.fromConfig(config.getAuthType()));
    }

    // ------------------------------------------------------------------ instance-wide settings

    /** Applies auth to every request this instance makes. Call during setup, before sharing the instance. */
    public BaseApiClient withDefaultAuth(AuthHandler.AuthType authType) {
        return customizeBaseSpec(spec -> AuthHandler.applyAuth(spec, authType));
    }

    /** Changes the shared base spec. Call during setup, before sharing the instance across threads. */
    public synchronized BaseApiClient customizeBaseSpec(Function<RequestSpecification, RequestSpecification> customizer) {
        RequestSpecification copy = RestAssured.given().spec(baseSpec);
        this.baseSpec = customizer.apply(copy);
        return this;
    }

    // ------------------------------------------------------------------ per-request settings

    /** Multipart requests need a multipart content type instead of the JSON default. */
    private RequestSpecification multipartRequest() {
        return request().contentType("multipart/form-data");
    }

    /** The specification being built for the next request on this thread. */
    protected RequestSpecification request() {
        RequestSpecification spec = pending.get();
        if (spec == null) {
            spec = RestAssured.given().spec(baseSpec);
            pending.set(spec);
        }
        return spec;
    }

    public BaseApiClient withAuth(AuthHandler.AuthType authType) {
        AuthHandler.applyAuth(request(), authType);
        return this;
    }

    public BaseApiClient withHeaders(Map<String, String> headers) {
        if (headers != null && !headers.isEmpty()) {
            request().headers(headers);
        }
        return this;
    }

    public BaseApiClient withHeader(String name, String value) {
        request().header(name, value);
        return this;
    }

    public BaseApiClient withContentType(ContentType contentType) {
        request().contentType(contentType);
        return this;
    }

    public BaseApiClient withBody(String body) {
        request().body(body);
        return this;
    }

    /** Serialises the object to JSON with the framework's Jackson settings. */
    public BaseApiClient withBody(Object body) {
        request().body(JsonUtils.objectToJson(body));
        return this;
    }

    public BaseApiClient withQueryParams(Map<String, ?> queryParams) {
        if (queryParams != null && !queryParams.isEmpty()) {
            request().queryParams(queryParams);
        }
        return this;
    }

    public BaseApiClient withQueryParam(String name, Object value) {
        request().queryParam(name, value);
        return this;
    }

    public BaseApiClient withPathParams(Map<String, ?> pathParams) {
        if (pathParams != null && !pathParams.isEmpty()) {
            request().pathParams(pathParams);
        }
        return this;
    }

    public BaseApiClient withPathParam(String name, Object value) {
        request().pathParam(name, value);
        return this;
    }

    public BaseApiClient withMultiPart(String controlName, File file) {
        multipartRequest().multiPart(controlName, file);
        return this;
    }

    public BaseApiClient withMultiPart(String controlName, File file, String mimeType) {
        multipartRequest().multiPart(controlName, file, mimeType);
        return this;
    }

    public BaseApiClient withMultiPart(String controlName, String fileName, byte[] content, String mimeType) {
        multipartRequest().multiPart(controlName, fileName, content, mimeType);
        return this;
    }

    public BaseApiClient withMultiParts(String controlName, File... files) {
        for (File file : files) {
            multipartRequest().multiPart(controlName, file);
        }
        return this;
    }

    public BaseApiClient withFormParam(String name, Object value) {
        request().formParam(name, value);
        return this;
    }

    public BaseApiClient withFormParams(Map<String, ?> formParams) {
        if (formParams != null && !formParams.isEmpty()) {
            request().formParams(formParams);
        }
        return this;
    }

    // ------------------------------------------------------------------ HTTP verbs

    public Response get(String endpoint) {
        return execute("GET", endpoint, spec -> spec.when().get(endpoint));
    }

    public Response post(String endpoint) {
        return execute("POST", endpoint, spec -> spec.when().post(endpoint));
    }

    public Response put(String endpoint) {
        return execute("PUT", endpoint, spec -> spec.when().put(endpoint));
    }

    public Response patch(String endpoint) {
        return execute("PATCH", endpoint, spec -> spec.when().patch(endpoint));
    }

    public Response delete(String endpoint) {
        return execute("DELETE", endpoint, spec -> spec.when().delete(endpoint));
    }

    public Response head(String endpoint) {
        return execute("HEAD", endpoint, spec -> spec.when().head(endpoint));
    }

    public Response options(String endpoint) {
        return execute("OPTIONS", endpoint, spec -> spec.when().options(endpoint));
    }

    private Response execute(String method, String endpoint, Function<RequestSpecification, Response> call) {
        if (endpoint == null) {
            throw new IllegalArgumentException("Endpoint cannot be null");
        }
        RequestSpecification spec = request();
        pending.remove(); // the next request on this thread starts clean, even if this one fails
        logger.info("{} {}", method, endpoint);
        try {
            return RetryHandler.executeWithRetry(() -> call.apply(spec));
        } catch (RuntimeException e) {
            logger.error("{} {} failed: {}", method, endpoint, e.getMessage());
            throw new ApiRequestException(method + " " + endpoint + " failed: " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------ misc

    /** A new instance with the default configuration. */
    public BaseApiClient fresh() {
        return new BaseApiClient();
    }

    /** Drops anything set with {@code with...} on this thread that has not been sent yet. */
    public BaseApiClient reset() {
        pending.remove();
        return this;
    }

    /**
     * Hands over the specification built so far on this thread (for code that calls
     * {@code .when().get(...)} itself). The next request on this thread starts clean.
     */
    public RequestSpecification getRequestSpec() {
        RequestSpecification spec = request();
        pending.remove();
        return spec;
    }

    /** Thrown when a request cannot be executed (connection errors, timeouts). HTTP error codes are not exceptions. */
    public static class ApiRequestException extends RuntimeException {
        public ApiRequestException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
