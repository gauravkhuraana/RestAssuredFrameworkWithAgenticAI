package com.api.automation.ai;

/**
 * Minimal, provider-neutral LLM interface used by the framework's AI features.
 *
 * <p>The default implementation is {@link AnthropicLlmClient} (Claude). To use another provider,
 * implement this interface in your project and set {@code ai.provider=com.yourcompany.MyLlmClient}
 * (the class needs a public no-argument constructor).
 */
public interface LlmClient {

    /**
     * Sends one prompt and returns the model's text answer.
     *
     * @param systemPrompt instructions that set the model's role and rules
     * @param userPrompt   the actual task and its input data
     * @return the text of the answer
     * @throws LlmException when the provider fails or declines to answer
     */
    String complete(String systemPrompt, String userPrompt);

    /** True when this client can actually call a model (credentials present, provider enabled). */
    boolean isAvailable();

    /** Short description for logs and reports, e.g. {@code anthropic/claude-opus-5-5}. */
    String describe();

    /** Raised when the provider cannot produce an answer. */
    class LlmException extends RuntimeException {
        public LlmException(String message) {
            super(message);
        }

        public LlmException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
