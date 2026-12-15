# Using this framework in your own project

This guide takes you from zero to running API tests against **your** API, then shows how to switch on
the optional AI features and run everything in CI.

- [1. Prerequisites](#1-prerequisites)
- [2. Pick how you consume the framework](#2-pick-how-you-consume-the-framework)
- [3. Point it at your API](#3-point-it-at-your-api)
- [4. Write your first test](#4-write-your-first-test)
- [5. Run tests locally](#5-run-tests-locally)
- [6. Turn on the AI features (optional)](#6-turn-on-the-ai-features-optional)
- [7. Run in CI](#7-run-in-ci)
- [8. Extend the framework](#8-extend-the-framework)
- [9. Troubleshooting](#9-troubleshooting)

---

## 1. Prerequisites

| Tool | Version | Check |
|---|---|---|
| JDK | 17 or newer (CI runs 17, 21 and 25) | `java -version` |
| Maven | 3.9 or newer | `mvn -v` |
| Git | any | `git --version` |
| IDE (optional) | IntelliJ IDEA / VS Code with the Lombok plugin | |

Main libraries (all pinned in `pom.xml`): REST Assured 7, JUnit 6 (Jupiter API), AssertJ, Jackson 2,
Lombok, Allure 3, Extent Reports 5, Log4j2, swagger-parser, Anthropic Java SDK (only used for AI features).

Check that everything works before you change anything. This runs offline, with no API key:

```bash
mvn test -Punit
```

---

## 2. Pick how you consume the framework

### Option A: Copy it as a template (recommended for most teams)

You own the code and can change anything.

1. On GitHub, click **Use this template** (or fork), or:
   ```bash
   git clone https://github.com/gauravkhuraana/RestAssuredFrameworkWithAgenticAI.git my-api-tests
   cd my-api-tests
   rm -rf .git && git init
   ```
2. Change `groupId` / `artifactId` in `pom.xml` to your own.
3. Keep the framework packages (`config`, `client`, `auth`, `reporting`, `retry`, `ai`, `utils`).
4. Delete the example API when you no longer need it as a reference:
   `models/billpay`, `services/billpay`, `tests/billpay`, `tests/petstore`, `tests/generated`, `tests/connectivity`.

### Option B: Use it as a library from your existing test project

You keep the framework separate and upgrade it like any dependency.

1. Install it into your local Maven repository (or publish it to your company's Nexus/Artifactory):
   ```bash
   git clone https://github.com/gauravkhuraana/RestAssuredFrameworkWithAgenticAI.git
   cd RestAssuredFrameworkWithAgenticAI
   mvn install -DskipTests
   ```
   Alternatively, [JitPack](https://jitpack.io) can build it straight from a GitHub tag
   (`com.github.gauravkhuraana:RestAssuredFrameworkWithAgenticAI:<tag>`); this route is not covered by
   this repo's CI, so try it before relying on it.
2. Add the dependency to your project's `pom.xml`:
   ```xml
   <dependency>
       <groupId>com.api.automation</groupId>
       <artifactId>rest-assured-framework</artifactId>
       <version>2.0.0-SNAPSHOT</version>
       <scope>test</scope>
   </dependency>
   ```
3. Copy these into your project, because Maven doesn't inherit them from a dependency:
   - the `maven-surefire-plugin` block (and `exec-maven-plugin` if you want the AI command line) from this `pom.xml`
   - `src/test/resources/junit-platform.properties` (parallel settings and extension auto-detection)
4. Add your own `src/test/resources/config/<env>.properties` (next section). Files in your project
   come first on the classpath and override the ones shipped in the jar.

---

## 3. Point it at your API

### Configuration files

Configuration lives in `config/*.properties` on the classpath:

| File | Purpose |
|---|---|
| `config/default.properties` | Shared defaults for all environments |
| `config/<env>.properties` | One per environment: `dev`, `qa`, `prod`, or any name you like |
| `config/local.properties` | Your machine only (git-ignored); copy from `local.properties.example` |

Pick the environment with `-Denv=qa` (or the `ENV` environment variable). Default is `dev`.

A minimal `config/qa.properties` for your API:

```properties
base.url=${QA_BASE_URL:https://qa.api.mycompany.com}
api.timeout=30000
retry.attempts=2

auth.type=bearer
auth.token=${QA_API_TOKEN}
```

### Precedence: how a value is resolved

For a key like `base.url`, the first match wins:

1. JVM system property: `mvn test -Dbase.url=http://localhost:8080`
2. Environment variable: `BASE_URL` (dots and dashes become `_`, upper case). Empty values count as unset.
3. A file passed with `-Dconfig.file=/path/to/file.properties` (or `CONFIG_FILE`)
4. `config/local.properties`
5. `config/<env>.properties`
6. `config/default.properties`

`${NAME}` and `${NAME:default}` inside values are filled from environment variables (or other keys).

> **Never commit secrets.** Put `${SOME_SECRET}` in the file and provide `SOME_SECRET` as an
> environment variable locally and as a secret in CI. Missing required values (such as `base.url`)
> fail with a message that names the key and the env var to set.

### Authentication

Set `auth.type` and the matching keys:

| `auth.type` | Keys | Sent as |
|---|---|---|
| `none` | | nothing |
| `bearer` | `auth.token` | `Authorization: Bearer <token>` |
| `basic` | `auth.username`, `auth.password` | `Authorization: Basic ...` |
| `api_key` | `auth.api.key`, `auth.api.key.header` (default `X-API-Key`) | header |
| `api_key_query` | `auth.api.key`, `auth.api.key.query.param` (default `api_key`) | query parameter |
| `cookie_session` | `auth.session.id`, `auth.session.cookie` (default `session_id`) | cookie |
| `oauth2` | `auth.oauth2.client.id`, `auth.oauth2.client.secret`, `auth.oauth2.token.url`, `auth.oauth2.scope` | client-credentials token, fetched once and cached until it expires |

A service method picks the scheme per request with `withAuth(AuthHandler.AuthType.BEARER)`, or a client
uses one for every request with `withDefaultAuth(...)`.

### Several APIs in one test project

Create a client per base URL:

```java
public class PaymentsService extends BaseApiClient {
    public PaymentsService() {
        super(ConfigManager.getInstance().getRequiredProperty("payments.base.url"));
    }
}
```

---

## 4. Write your first test

Three small pieces: a model, a service, a test. (Or let the AI draft them, see section 6.)

**Model** `src/main/java/com/mycompany/models/Order.java`:

```java
@Data @Builder @NoArgsConstructor @AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class Order {
    private String id;
    private String product;
    private int quantity;
    private String status;
}
```

**Service** `src/main/java/com/mycompany/services/OrderService.java`:

```java
public class OrderService extends BaseApiClient {
    public Response createOrder(Order order) {
        return withAuth(AuthHandler.AuthType.BEARER).withBody(order).post("/orders");
    }

    public Response getOrder(String id) {
        return withAuth(AuthHandler.AuthType.BEARER).withPathParam("id", id).get("/orders/{id}");
    }
}
```

`with...` calls only affect the next request on the current thread, so one service instance can be
shared safely by tests running in parallel.

**Test** `src/test/java/com/mycompany/tests/OrderApiTest.java`:

```java
@Epic("Orders")
@Feature("Create and read orders")
class OrderApiTest {
    private static final OrderService orders = new OrderService();

    @Test
    @Tag("smoke")
    @DisplayName("A created order can be read back")
    void createdOrderCanBeRead() {
        Order request = Order.builder().product("book").quantity(2).build();

        Response created = orders.createOrder(request);
        assertThat(created.statusCode()).isEqualTo(201);
        String id = created.jsonPath().getString("id");

        Response fetched = orders.getOrder(id);
        assertThat(fetched.statusCode()).isEqualTo(200);
        assertThat(fetched.as(Order.class).getProduct()).isEqualTo("book");
    }

    @Test
    @Tag("negative")
    @DisplayName("An unknown order returns 404")
    void unknownOrderReturns404() {
        assertThat(orders.getOrder("does-not-exist").statusCode()).isEqualTo(404);
    }
}
```

Extending `BaseTest` is optional; it adds Extent report entries and `logStep(...)` helpers.

---

## 5. Run tests locally

| What | Command |
|---|---|
| Everything | `mvn test` |
| Another environment | `mvn test -Denv=qa` |
| Only offline framework tests | `mvn test -Punit` |
| Only API tests | `mvn test -Papi` |
| One class / one method | `mvn test -Dtest=OrderApiTest` / `-Dtest=OrderApiTest#unknownOrderReturns404` |
| By tag | `mvn test -Dgroups=smoke` or `-Dgroups="smoke | negative"` |
| More or fewer threads | `mvn test -Dparallel.threads=8` |
| Log every request/response | `mvn test -Dhttp.log.all=true` |

**Parallelism:** test classes run in parallel; methods inside a class run in order, so classes that build
state step by step (`@TestMethodOrder`) stay correct. Mark a class
`@Execution(ExecutionMode.CONCURRENT)` if its methods are independent.

**Reports:**

- Allure: `mvn allure:serve` (opens in the browser) or `mvn allure:report` (`target/site/allure-maven-plugin`)
- Extent: `test-output/extent-reports/*.html`
- Logs: `logs/`
- Failing tests: the HTTP requests/responses of each failing test (secrets masked) in
  `target/ai-triage/context/`

---

## 6. Turn on the AI features (optional)

Everything above works without AI. The AI features use Claude through the official Anthropic Java SDK and
switch on automatically when credentials are found (`ai.provider=auto`).

### Credentials

The easiest way on your own machine is the Anthropic CLI browser sign-in, which needs no key:

```bash
ant auth login
```

Or set an API key from the [Claude Console](https://platform.claude.com/):

```bash
export ANTHROPIC_API_KEY=...          # PowerShell: $env:ANTHROPIC_API_KEY="..."
```

Keys are only read from the environment, never from config files. Check the setup:

```bash
mvn -q compile exec:java -Dexec.args="status"
```

### Settings

In `config/default.properties` (or env vars `AI_PROVIDER`, `AI_MODEL`, ...):

| Key | Default | Meaning |
|---|---|---|
| `ai.provider` | `auto` | `auto`, `anthropic`, `none`, or the class name of your own `LlmClient` |
| `ai.model` | `claude-opus-5-5` | Claude model id |
| `ai.effort` | `high` | `low`, `medium`, `high`, `xhigh`, `max` (more effort = deeper answers, more tokens) |
| `ai.max.tokens` | `16000` | Maximum answer length |

Requests opt into Anthropic's server-side refusal fallback, so a request the model declines is retried on a
fallback model instead of failing. Every call is billed to your Anthropic account; the features only call
the model when you run them (triage calls it only when there are failures).

### Feature 1: AI failure triage

After a test run:

```bash
mvn -q compile exec:java -Dexec.args="triage --print"
```

It reads `target/surefire-reports` and the saved HTTP context, groups failures with the same cause,
classifies them (product bug, test bug, test data, environment, auth/config, flaky) and, with an LLM,
explains likely root causes and fixes. Output: `target/ai-triage/failure-analysis.md` and `.json`.
Without credentials you still get the grouped heuristic triage.

### Feature 2: Generate tests from an OpenAPI / Swagger spec

```bash
mvn -q compile exec:java -Dexec.args="generate-tests --spec https://petstore3.swagger.io/api/v3/openapi.json --tag pet --auth NONE"
```

| Option | Default |
|---|---|
| `--spec` | (required) file path or URL, OpenAPI 3 or Swagger 2 |
| `--tag` | all tags; one service + one test class per tag |
| `--auth` | `API_KEY` (any `AuthHandler.AuthType`) |
| `--out` | `target/ai/generated` |
| `--service-package` / `--test-package` | `com.api.automation.services.generated` / `com.api.automation.tests.generated` |
| `--max-ops` | `25` operations per tag |

Generated files are laid out like a Maven project under the output folder. **Review them**, copy what you
want into `src/`, and run them. Without credentials the command writes ready-made prompts
(`prompts/*.prompt.md`) that you can paste into Claude, Claude Code or another coding agent.
For non-AI, deterministic generation of models and services, see
[SWAGGER_IMPORTER_GUIDE.md](SWAGGER_IMPORTER_GUIDE.md).

### Feature 3: Generate test data

From the command line (save the result and commit it, so runs stay repeatable):

```bash
mvn -q compile exec:java -Dexec.args="generate-data --class com.mycompany.models.Order --count 10 --guidance 'include boundary quantities' --out src/test/resources/testdata/orders.json"
```

Or inside a test:

```java
AiTestDataGenerator data = new AiTestDataGenerator();
assumeTrue(data.isAvailable(), "needs ANTHROPIC_API_KEY");
List<Order> orders = data.generate(Order.class, 5, "unusual but valid product names");
```

### Feature 4: Coding-agent instructions

[AGENTS.md](AGENTS.md), [CLAUDE.md](CLAUDE.md) and [.github/copilot-instructions.md](.github/copilot-instructions.md)
tell Claude Code, GitHub Copilot and other agents how this framework is laid out and which rules to follow.
Update them when you change conventions; agents then write tests that match the rest of your suite.

### Using another LLM provider

Implement `com.api.automation.ai.LlmClient` (three methods) and point `ai.provider` at your class:

```properties
ai.provider=com.mycompany.ai.MyLlmClient
```

### Changing the prompts

Prompts are Markdown files in `src/main/resources/ai/prompts/`. To change one without editing the
framework, put a file with the same name in your project's `src/test/resources/ai/prompts/`.
`framework-conventions.md` is the one most teams adapt.

---

## 7. Run in CI

### GitHub Actions

[.github/workflows/ci-simple.yml](.github/workflows/ci-simple.yml) is a working example:

- `unit` job: offline framework tests on Java 17, 21 and 25
- `test` job: API tests, AI triage written to the job summary, Allure report published to GitHub Pages

Add repository secrets (**Settings → Secrets and variables → Actions**) for your API credentials
(e.g. `QA_API_TOKEN`) and, optionally, `ANTHROPIC_API_KEY` for AI triage. Pass them to the test step as
environment variables. A minimal job for your own repo:

```yaml
jobs:
  api-tests:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21', cache: maven }
      - name: API tests
        run: mvn -B -ntp test -Denv=qa -Pci
        env:
          QA_BASE_URL: ${{ vars.QA_BASE_URL }}
          QA_API_TOKEN: ${{ secrets.QA_API_TOKEN }}
      - name: Failure triage
        if: failure()
        run: |
          mvn -B -q -ntp compile exec:java -Dexec.args="triage"
          cat target/ai-triage/failure-analysis.md >> $GITHUB_STEP_SUMMARY
        env:
          ANTHROPIC_API_KEY: ${{ secrets.ANTHROPIC_API_KEY }}
      - uses: actions/upload-artifact@v4
        if: always()
        with: { name: test-results, path: "target/surefire-reports\ntarget/ai-triage\nallure-results" }
```

### Azure DevOps, Jenkins, GitLab

Any CI that runs Maven works. Run `mvn -B test -Denv=<env> -Pci`, expose secrets as environment variables,
and publish `target/surefire-reports/*.xml` as JUnit results. See [azure-pipelines.yml](azure-pipelines.yml)
and the [Dockerfile](Dockerfile) for examples.

---

## 8. Extend the framework

| You want to | Do this |
|---|---|
| Add an endpoint | Add a method to the service class (`extends BaseApiClient`) |
| Add a header to every request | `customizeBaseSpec(spec -> spec.header("X-Tenant", "acme"))` while setting up the client |
| Add a REST Assured filter (signing, tracing) | `customizeBaseSpec(spec -> spec.filter(new MyFilter()))`, or add it in `RestAssuredConfig.baseRequestSpec` for all clients |
| Change timeouts | `api.timeout` (milliseconds) |
| Retry flaky network calls | `retry.attempts`, `retry.delay` (only exceptions are retried, not HTTP error codes) |
| Validate a JSON schema | `response.then().body(JsonSchemaValidator.matchesJsonSchemaInClasspath("schemas/order.json"))` |
| Data-driven tests | `@ParameterizedTest` with `@CsvFileSource` / `@MethodSource`; helpers in `TestDataUtils` |
| Import a Postman collection | `PostmanImporter` (see [SWAGGER_FILE_HANDLING_GUIDE.md](SWAGGER_FILE_HANDLING_GUIDE.md)) |
| Check for library updates | `mvn versions:display-dependency-updates` |

Rules that keep the suite fast and reliable as it grows are listed in [AGENTS.md](AGENTS.md#rules-for-changes).

---

## 9. Troubleshooting

| Symptom | Fix |
|---|---|
| `Missing configuration 'base.url' for environment 'x'` | Add `config/x.properties`, or set `BASE_URL` |
| 401/403 everywhere | Check `auth.type` and that the secret env var is set in this shell/CI job |
| `Content-Type application/json is not valid when using multiparts` | Use `withMultiPart(...)` from `BaseApiClient` (it sets the multipart type) |
| Tests interfere with each other | Don't keep mutable `static` state in tests; don't call `RestAssured.reset()` or `RestAssured.filters(...)` |
| `AI features are OFF` | Set `ANTHROPIC_API_KEY` or run `ant auth login`; check `ai.provider` isn't `none` |
| Lombok errors in the IDE | Install the Lombok plugin and enable annotation processing |

More in [TROUBLESHOOTING.md](TROUBLESHOOTING.md).
