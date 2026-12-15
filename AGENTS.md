# AGENTS.md

Guide for AI coding agents (Claude Code, GitHub Copilot, Cursor, Codex...) working on this repository.
Humans: see [README.md](README.md) and [USING_IN_YOUR_PROJECT.md](USING_IN_YOUR_PROJECT.md).

## What this is
A Java 17+ API test automation framework: REST Assured 7, JUnit 6 (Jupiter), AssertJ, Jackson, Lombok,
Allure 3 + Extent reports, Log4j2. Optional AI features (Claude via the Anthropic Java SDK) live in
`com.api.automation.ai` and must never be required for the framework to build or run.

## Commands
| Task | Command |
|---|---|
| Compile everything | `mvn -q test-compile` |
| Offline self-tests (no network, no key) | `mvn test -Punit` |
| Live API tests | `mvn test -Papi` (env: `-Denv=dev|qa|prod`) |
| One class / method | `mvn test -Dtest=BillerTests` / `-Dtest=BillerTests#testGetAllBillers` |
| By tag | `mvn test -Dgroups=smoke` |
| Allure report | `mvn allure:serve` |
| AI status / triage | `mvn -q compile exec:java -Dexec.args="status"` / `"triage --print"` |
| Generate tests from OpenAPI | `mvn -q compile exec:java -Dexec.args="generate-tests --spec <file-or-url> --tag <tag>"` |

Always run `mvn test -Punit` after changing framework code (`src/main`). Live API tests depend on a
public practice API and may fail for reasons outside this repo; report such failures, don't "fix" them
by loosening assertions.

## Layout
```
src/main/java/com/api/automation/
  config/     ConfigManager (layered config), RestAssuredConfig (spec factory: base URI, timeouts, filters)
  client/     BaseApiClient: base class for every service object (thread-safe fluent request builder)
  auth/       AuthHandler: bearer, basic, API key, cookie, OAuth2 client credentials (cached)
  services/   One class per API area, one method per endpoint (services/billpay = example API)
  models/     Lombok POJOs for request/response bodies
  reporting/  Extent, HttpExchangeRecorder (REST Assured filter), FailureContextExtension (JUnit)
  retry/      RetryHandler
  ai/         LlmClient (+ Anthropic/NoOp), FailureAnalyzer, AiTestGenerator, AiTestDataGenerator, AiCli
  utils/      JSON, test data, Swagger/Postman importers, cURL/HAR helpers
src/main/resources/config/   default.properties + <env>.properties
src/main/resources/ai/prompts/  prompt templates (Markdown, {{placeholders}})
src/test/java/com/api/automation/
  tests/      API tests (tests/billpay = example suite), framework/ + ai/ = offline unit tests
```

## Rules for changes
1. **Tests never call `RestAssured.given()` directly.** Add a method to a service class that extends
   `BaseApiClient`, then call it from the test.
2. **No hard-coded hosts or secrets.** Add config keys to `config/*.properties`; secrets are
   `${ENV_VAR}` references. Key `a.b.c` can always be overridden by env var `A_B_C` or `-Da.b.c=`.
3. **Parallel safety.** Classes run in parallel, methods in a class run in order. Don't add mutable
   static state to tests or services; don't touch `RestAssured.*` static config (filters, baseURI, reset).
   `with...` calls on a service apply to the next request on the current thread only.
4. **Models**: Lombok `@Data @Builder @NoArgsConstructor @AllArgsConstructor` +
   `@JsonIgnoreProperties(ignoreUnknown = true)`; enums with `@JsonValue`.
5. **Tests**: `@DisplayName` sentence, Allure `@Epic/@Feature/@Story/@Severity`, `@Tag("smoke"|"regression"|"negative")`.
   Assert status first, then meaningful body fields. Create your own data; clean up when the API allows.
6. **Offline unit tests** for framework code go in `src/test/java/com/api/automation/framework` or `.../ai`,
   tagged `@Tag("unit")`, and must not use the network (use a local `HttpServer` or `FakeLlmClient`).
7. **AI features stay optional.** Code paths that call `LlmClient` must check `isAvailable()` and degrade
   gracefully. Read credentials only from the environment (the Anthropic SDK does this); never from files.
   Default model `claude-opus-5-5`, set by `ai.model`.
8. **Dependencies**: versions are properties in `pom.xml`. Use stable releases only;
   `mvn versions:display-dependency-updates` lists updates.

## Adding tests for a new endpoint (recipe)
1. Model(s) in `models/<api>/`.
2. Service method in `services/<api>/<Area>Service.java` (extends `BaseApiClient`).
3. Test class in `src/test/java/com/api/automation/tests/<api>/`, positive + negative cases.
4. `mvn test -Dtest=<YourTestClass>`; then `mvn test -Punit`.
Or draft them with `generate-tests` and review the output in `target/ai/generated` before copying.
