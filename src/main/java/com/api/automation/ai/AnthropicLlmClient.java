package com.api.automation.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.NoCredentialsException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Claude via the official Anthropic Java SDK.
 *
 * <p>Credentials are never read from config files. The SDK resolves them from the environment:
 * {@code ANTHROPIC_API_KEY}, {@code ANTHROPIC_AUTH_TOKEN}, or a profile created with
 * {@code ant auth login}. Model, effort and max tokens come from {@code ai.model},
 * {@code ai.effort} and {@code ai.max.tokens}.
 *
 * <p>Requests opt into server-side refusal fallbacks ({@code fallbacks: "default"}), so if the
 * model declines a request on safety grounds the API retries it on a fallback model instead of
 * returning nothing.
 */
public final class AnthropicLlmClient implements LlmClient {
    private static final Logger logger = LoggerFactory.getLogger(AnthropicLlmClient.class);
    public static final String DEFAULT_MODEL = "claude-opus-5-5";

    private final String model;
    private final BetaOutputConfig.Effort effort;
    private final long maxTokens;
    private volatile AnthropicClient client;

    public AnthropicLlmClient(String model, String effort, long maxTokens) {
        this.model = (model == null || model.isBlank()) ? DEFAULT_MODEL : model.trim();
        this.effort = BetaOutputConfig.Effort.of((effort == null || effort.isBlank() ? "high" : effort).trim().toLowerCase(Locale.ROOT));
        this.maxTokens = maxTokens > 0 ? maxTokens : 16000;
    }

    private AnthropicClient client() {
        AnthropicClient c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) {
                    client = AnthropicOkHttpClient.fromEnv();
                }
                c = client;
            }
        }
        return c;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(systemPrompt)
                .addUserMessage(userPrompt)
                .outputConfig(BetaOutputConfig.builder().effort(effort).build())
                .fallbacksDefault()
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .build();
        try {
            BetaMessage message = client().beta().messages().create(params);
            if (message.stopReason().map(BetaStopReason.REFUSAL::equals).orElse(false)) {
                String why = message.stopDetails().map(Object::toString).orElse("no details");
                throw new LlmException("Claude declined the request: " + why);
            }
            if (message.stopReason().map(BetaStopReason.MAX_TOKENS::equals).orElse(false)) {
                logger.warn("Claude answer hit ai.max.tokens={} and may be cut off; raise ai.max.tokens", maxTokens);
            }
            String text = message.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(t -> t.text())
                    .collect(Collectors.joining());
            logger.debug("Claude usage: {}", message.usage());
            return text;
        } catch (NoCredentialsException e) {
            throw new LlmException("No Anthropic credentials found. Set ANTHROPIC_API_KEY or run `ant auth login`.", e);
        } catch (UnauthorizedException e) {
            throw new LlmException("Anthropic credentials were rejected. Check ANTHROPIC_API_KEY or run `ant auth login`.", e);
        } catch (RateLimitException e) {
            throw new LlmException("Anthropic rate limit reached; try again later or lower parallelism.", e);
        } catch (AnthropicServiceException e) {
            throw new LlmException("Anthropic API error " + e.statusCode() + ": " + e.getMessage(), e);
        } catch (LlmException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new LlmException("Could not call Claude: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String describe() {
        return "anthropic/" + model + " (effort " + effort + ")";
    }
}
