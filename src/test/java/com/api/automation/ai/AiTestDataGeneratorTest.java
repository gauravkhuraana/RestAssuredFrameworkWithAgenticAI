package com.api.automation.ai;

import com.api.automation.models.billpay.Address;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
class AiTestDataGeneratorTest {

    @Test
    void parses_generated_json_into_pojos() {
        FakeLlmClient llm = new FakeLlmClient(p -> """
                ```json
                [{"line1":"1 Test Street","city":"Pune","state":"MH","postalCode":"411001","country":"IN"},
                 {"line1":"2 Example Road","city":"Delhi","state":"DL","postalCode":"110001","country":"IN"}]
                ```
                """);
        List<Address> addresses = new AiTestDataGenerator(llm).generate(Address.class, 2, "Indian addresses");

        assertThat(addresses).hasSize(2);
        assertThat(addresses.get(0).getCity()).isEqualTo("Pune");
        assertThat(llm.userPrompts.get(0)).contains("line1").contains("Indian addresses");
    }

    @Test
    void rejects_output_that_is_not_a_json_array() {
        FakeLlmClient llm = new FakeLlmClient(p -> "Sorry, I can't.");
        assertThatThrownBy(() -> new AiTestDataGenerator(llm).generate(Address.class, 1, null))
                .isInstanceOf(LlmClient.LlmException.class);
    }
}
