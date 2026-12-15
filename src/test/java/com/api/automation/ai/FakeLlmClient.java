package com.api.automation.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Test double: returns a canned answer and records the prompts it received. */
public class FakeLlmClient implements LlmClient {
    final List<String> userPrompts = new ArrayList<>();
    private final Function<String, String> answer;

    public FakeLlmClient() {
        this(prompt -> "fake answer");
    }

    public FakeLlmClient(Function<String, String> answer) {
        this.answer = answer;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        userPrompts.add(userPrompt);
        return answer.apply(userPrompt);
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String describe() {
        return "fake";
    }
}
