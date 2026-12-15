package com.api.automation.framework;

import com.api.automation.config.ConfigManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@DisplayName("ConfigManager: layered configuration")
class ConfigManagerTest {

    @Test
    void file_values_are_loaded_for_the_selected_environment() {
        ConfigManager config = new ConfigManager("qa", Map.of(), Map.of());
        assertThat(config.getEnvironment()).isEqualTo("qa");
        assertThat(config.getRetryAttempts()).isEqualTo(3);
        // from default.properties
        assertThat(config.getProperty("ai.model")).isEqualTo("claude-opus-5-5");
    }

    @Test
    void environment_variable_overrides_file_value() {
        ConfigManager config = new ConfigManager("dev", Map.of(), Map.of("API_TIMEOUT", "1234"));
        assertThat(config.getApiTimeout()).isEqualTo(1234);
    }

    @Test
    void system_property_overrides_environment_variable() {
        ConfigManager config = new ConfigManager("dev", Map.of("api.timeout", "999"), Map.of("API_TIMEOUT", "1234"));
        assertThat(config.getApiTimeout()).isEqualTo(999);
    }

    @Test
    void placeholders_use_env_var_or_default() {
        ConfigManager withDefault = new ConfigManager("dev", Map.of(), Map.of());
        assertThat(withDefault.getBaseUrl()).startsWith("https://billpay-api.");

        ConfigManager withEnv = new ConfigManager("dev", Map.of(), Map.of("BILLPAY_BASE_URL", "http://localhost:9999"));
        assertThat(withEnv.getBaseUrl()).isEqualTo("http://localhost:9999");
    }

    @Test
    void blank_environment_variables_count_as_unset() {
        // GitHub Actions turns an undefined secret into an empty variable
        ConfigManager config = new ConfigManager("dev", Map.of(), Map.of("BILLPAY_API_KEY", "", "API_TIMEOUT", " "));
        assertThat(config.getApiKey()).isEqualTo("demo-api-key-123");
        assertThat(config.getApiTimeout()).isEqualTo(30000);
    }

    @Test
    void empty_secret_placeholders_resolve_to_empty_not_literal_text() {
        ConfigManager config = new ConfigManager("prod", Map.of(), Map.of());
        assertThat(config.getAuthToken()).isEmpty();
    }

    @Test
    void env_is_taken_from_system_property_then_ENV_variable() {
        assertThat(new ConfigManager(null, Map.of("env", "qa"), Map.of("ENV", "prod")).getEnvironment()).isEqualTo("qa");
        assertThat(new ConfigManager(null, Map.of(), Map.of("ENV", "prod")).getEnvironment()).isEqualTo("prod");
        assertThat(new ConfigManager(null, Map.of(), Map.of()).getEnvironment()).isEqualTo("dev");
    }

    @Test
    void missing_required_value_explains_how_to_set_it() {
        ConfigManager config = new ConfigManager("does-not-exist", Map.of(), Map.of());
        assertThatThrownBy(config::getBaseUrl)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("base.url")
                .hasMessageContaining("BASE_URL");
    }

    @Test
    void helpers_map_keys_and_mask_secrets() {
        assertThat(ConfigManager.toEnvVarName("auth.api.key")).isEqualTo("AUTH_API_KEY");
        assertThat(ConfigManager.isSecretKey("auth.oauth2.client.secret")).isTrue();
        assertThat(ConfigManager.mask("supersecret")).isEqualTo("su****et");
        assertThat(new ConfigManager("dev", Map.of(), Map.of()).describe().get("auth.password")).doesNotContain("password123");
    }
}
