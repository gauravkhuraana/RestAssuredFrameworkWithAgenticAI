# Copilot instructions

Follow [AGENTS.md](../AGENTS.md) at the repository root. Most important rules:

- Java 17+, REST Assured 7, JUnit 6 Jupiter, AssertJ, Lombok, Jackson, Allure.
- Tests call service classes (`extends BaseApiClient`), never `RestAssured.given()` directly.
- No hard-coded URLs, tokens or keys: use `config/*.properties` with `${ENV_VAR}` references.
- Keep tests parallel-safe: no mutable statics, no changes to `RestAssured` global config.
- Models: Lombok `@Data @Builder @NoArgsConstructor @AllArgsConstructor`, `@JsonIgnoreProperties(ignoreUnknown = true)`.
- Tests: `@DisplayName`, Allure `@Epic/@Feature/@Story/@Severity`, `@Tag("smoke"|"regression"|"negative")`.
- Framework unit tests are `@Tag("unit")` and offline. Verify with `mvn test -Punit`.
- AI code (`com.api.automation.ai`) must keep working with no API key (check `LlmClient.isAvailable()`).
