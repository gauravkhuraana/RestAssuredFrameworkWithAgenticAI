package com.api.automation.reporting;

import com.api.automation.config.ConfigManager;
import io.restassured.filter.Filter;
import io.restassured.filter.FilterContext;
import io.restassured.http.Header;
import io.restassured.response.Response;
import io.restassured.specification.FilterableRequestSpecification;
import io.restassured.specification.FilterableResponseSpecification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * REST Assured filter that keeps the last few HTTP exchanges made on the current thread.
 *
 * <p>{@link FailureContextExtension} writes them next to a failing test so a person, or the AI
 * failure analyzer, can see exactly what was sent and received. Secret headers are masked and
 * bodies are truncated.
 */
public class HttpExchangeRecorder implements Filter {
    private static final int MAX_EXCHANGES = 5;
    private static final int MAX_BODY_CHARS = 4000;
    private static final Set<String> SECRET_HEADERS = Set.of("authorization", "x-api-key", "cookie", "set-cookie", "proxy-authorization");

    private static final ThreadLocal<List<Exchange>> RECENT = ThreadLocal.withInitial(ArrayList::new);

    /** One request/response pair. */
    public record Exchange(String method, String uri, Map<String, String> requestHeaders, String requestBody,
                           int status, long timeMs, String responseBody) {
    }

    @Override
    public Response filter(FilterableRequestSpecification req, FilterableResponseSpecification res, FilterContext ctx) {
        long start = System.nanoTime();
        Response response = ctx.next(req, res);
        long timeMs = (System.nanoTime() - start) / 1_000_000;

        Map<String, String> headers = new LinkedHashMap<>();
        for (Header h : req.getHeaders()) {
            boolean secret = SECRET_HEADERS.contains(h.getName().toLowerCase(Locale.ROOT));
            headers.put(h.getName(), secret ? ConfigManager.mask(h.getValue()) : h.getValue());
        }
        String requestBody = req.getBody() == null ? null : truncate(String.valueOf((Object) req.getBody()));
        String responseBody;
        try {
            responseBody = truncate(response.getBody().asString());
        } catch (RuntimeException e) {
            responseBody = "<unreadable body: " + e.getMessage() + ">";
        }

        List<Exchange> list = RECENT.get();
        list.add(new Exchange(req.getMethod(), req.getURI(), headers, requestBody, response.getStatusCode(), timeMs, responseBody));
        if (list.size() > MAX_EXCHANGES) {
            list.remove(0);
        }
        return response;
    }

    /** Exchanges recorded on this thread since the last {@link #clear()}, oldest first. */
    public static List<Exchange> recent() {
        return Collections.unmodifiableList(new ArrayList<>(RECENT.get()));
    }

    public static void clear() {
        RECENT.get().clear();
    }

    private static String truncate(String s) {
        if (s == null) {
            return null;
        }
        return s.length() <= MAX_BODY_CHARS ? s : s.substring(0, MAX_BODY_CHARS) + "... [truncated " + (s.length() - MAX_BODY_CHARS) + " chars]";
    }
}
