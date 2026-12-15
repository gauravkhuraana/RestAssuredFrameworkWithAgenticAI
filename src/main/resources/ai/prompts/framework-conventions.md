Framework conventions (Java 17+, REST Assured 7, JUnit 6/Jupiter, AssertJ, Allure, Lombok, Jackson):
- Tests live under src/test/java and never call RestAssured.given() directly. They call a service class.
- A service class extends com.api.automation.client.BaseApiClient and exposes one method per endpoint, e.g.
  `public Response getOrder(String id) { return withAuth(AuthHandler.AuthType.BEARER).withPathParam("id", id).get("/orders/{id}"); }`
  Fluent `with...` calls (withAuth, withHeader, withQueryParam, withPathParam, withBody(Object), withMultiPart) apply to the next request on the current thread only.
- Base URL, auth and timeouts come from configuration (ConfigManager); never hard-code hosts, tokens or keys.
- Request/response bodies use Lombok POJOs (@Data @Builder @NoArgsConstructor @AllArgsConstructor, @JsonIgnoreProperties(ignoreUnknown = true)).
- Each test is independent: it creates the data it needs and cleans up when the API allows it. Classes that share state across ordered methods use @TestMethodOrder(MethodOrderer.OrderAnnotation.class).
- Tests are tagged: @Tag("smoke") for fast critical checks, @Tag("regression") for the rest; negative tests also @Tag("negative").
- Use Allure annotations: @Epic, @Feature, @Story, @Severity, @DisplayName with a readable sentence.
- Assert status code first, then body fields. Prefer AssertJ (assertThat) or REST Assured matchers. Check meaningful fields, not only "not null".
- Cover: happy path, validation errors (400/422), auth failures (401/403) where auth applies, not found (404), and boundary values.
