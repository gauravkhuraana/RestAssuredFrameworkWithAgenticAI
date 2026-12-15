package com.api.automation.ai;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class AiTestGeneratorTest {

    private static final String SPEC = Path.of("sample-swagger.json").toAbsolutePath().toString();

    private AiTestGenerator.Options options(Path out) {
        AiTestGenerator.Options d = AiTestGenerator.Options.defaults(SPEC);
        return new AiTestGenerator.Options(SPEC, out, d.servicePackage(), d.testPackage(), null, "API_KEY", 10);
    }

    @Test
    void offline_mode_writes_ready_to_paste_prompts(@TempDir Path out) throws Exception {
        List<AiTestGenerator.GeneratedGroup> groups = new AiTestGenerator(new NoOpLlmClient("test")).generate(options(out));

        assertThat(groups).isNotEmpty();
        assertThat(groups).allMatch(g -> !g.usedLlm());
        String prompt = Files.readString(groups.get(0).files().get(0));
        assertThat(prompt).contains("BaseApiClient").contains("GET /users").contains("Framework conventions");
    }

    @Test
    void llm_answer_is_split_into_main_and_test_sources(@TempDir Path out) throws Exception {
        String answer = """
                Here you go.
                ```java
                package com.api.automation.services.generated;
                public class UsersService extends com.api.automation.client.BaseApiClient { }
                ```
                ```java
                package com.api.automation.tests.generated;
                import org.junit.jupiter.api.Test;
                public class UsersApiTest { @Test void works() { } }
                ```
                """;
        List<AiTestGenerator.GeneratedGroup> groups = new AiTestGenerator(new FakeLlmClient(p -> answer)).generate(options(out));

        AiTestGenerator.GeneratedGroup first = groups.get(0);
        assertThat(first.usedLlm()).isTrue();
        assertThat(out.resolve("src/main/java/com/api/automation/services/generated/UsersService.java")).exists();
        assertThat(out.resolve("src/test/java/com/api/automation/tests/generated/UsersApiTest.java")).exists();
    }

    @Test
    void names_are_java_friendly() {
        assertThat(AiTestGenerator.toPascalCase("payment-methods")).isEqualTo("PaymentMethods");
        assertThat(AiTestGenerator.toPascalCase("2fa")).isEqualTo("Api2fa");
    }
}
