Write tests for the "{{group}}" part of this API.

Produce exactly two Java files, each in its own ```java fenced block, in this order:
1. A service class `{{servicePackage}}.{{serviceClass}}` that extends com.api.automation.client.BaseApiClient, with one method per operation below.
2. A JUnit test class `{{testPackage}}.{{testClass}}` that uses that service.

Default auth scheme for this API: {{authType}} (use AuthHandler.AuthType.{{authType}} where the spec requires security).
If request/response models are needed, declare them as public static nested classes inside the service class (Lombok @Data @Builder @NoArgsConstructor @AllArgsConstructor, @JsonIgnoreProperties(ignoreUnknown = true)).

Operations (from the OpenAPI spec "{{specTitle}}"):

{{operations}}
