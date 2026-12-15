package com.api.automation.ai;

import com.api.automation.config.ConfigManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class LlmClientsTest {

    @TempDir
    Path emptyConfigHome;

    private ConfigManager config(String provider) {
        return new ConfigManager("dev", Map.of("ai.provider", provider), Map.of());
    }

    @Test
    void auto_without_credentials_runs_offline() {
        LlmClient client = LlmClients.fromConfig(config("auto"), Map.of("XDG_CONFIG_HOME", emptyConfigHome.toString()));
        assertThat(client.isAvailable()).isFalse();
        assertThat(client).isInstanceOf(NoOpLlmClient.class);
    }

    @Test
    void auto_with_api_key_uses_claude_opus_by_default() {
        LlmClient client = LlmClients.fromConfig(config("auto"), Map.of("ANTHROPIC_API_KEY", "test-key"));
        assertThat(client).isInstanceOf(AnthropicLlmClient.class);
        assertThat(client.describe()).contains("claude-opus-5-5");
    }

    @Test
    void none_disables_ai_even_with_credentials() {
        LlmClient client = LlmClients.fromConfig(config("none"), Map.of("ANTHROPIC_API_KEY", "test-key"));
        assertThat(client.isAvailable()).isFalse();
    }

    @Test
    void custom_provider_class_is_instantiated() {
        LlmClient client = LlmClients.fromConfig(config(FakeLlmClient.class.getName()), Map.of());
        assertThat(client).isInstanceOf(FakeLlmClient.class);
    }
}
