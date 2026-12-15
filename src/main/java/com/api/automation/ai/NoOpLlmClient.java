package com.api.automation.ai;

/**
 * Used when no LLM is configured. AI features detect it via {@link #isAvailable()} and fall back
 * to their offline behaviour (heuristic triage, template-based generation).
 */
public final class NoOpLlmClient implements LlmClient {
    private final String reason;

    public NoOpLlmClient(String reason) {
        this.reason = reason;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        throw new LlmException("No LLM configured: " + reason);
    }

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public String describe() {
        return "none (" + reason + ")";
    }
}
