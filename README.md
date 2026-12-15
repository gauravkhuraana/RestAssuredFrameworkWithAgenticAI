# REST Assured API Automation Framework

## 🎥 Watch the Framework in Action

[![REST Assured Framework Demo](https://img.youtube.com/vi/pHMoqzDw2RY/maxresdefault.jpg)](https://www.youtube.com/watch?v=pHMoqzDw2RY)

*Click the thumbnail above to watch a comprehensive demo of this REST Assured framework*

[![Practise API for Automation / Testing ](https://img.youtube.com/vi/gmSB2mWHGzU/maxresdefault.jpg)](https://www.youtube.com/watch?v=gmSB2mWHGzU)

*Watch how to build API tests using Agentic AI with this framework*

---

## 🌐 Practice API

This framework is built using a **free practice API** that you can use to learn and experiment:

🔗 **[https://gauravkhurana.in/practise-api](https://gauravkhurana.in/practise-api)**

The Practice API provides:
- **Bill Payment APIs** - Complete CRUD operations for billers, payments, and transactions
- **User Management** - Authentication and user profile endpoints
- **File Operations** - Upload and download capabilities
- **No authentication required** for most endpoints (perfect for learning!)

Feel free to use this API to practice your API testing skills!

---

## 📊 Live Test Reports

View the latest test execution results:

🔗 **[Live Allure Report](https://gauravkhuraana.github.io/RestAssuredFrameworkWithAgenticAI/)**

The report is automatically updated on every push to the main branch via GitHub Actions.

---

A modern, scalable, and modular API automation framework built with Java 17+, REST Assured 7 and JUnit 6, with optional AI features powered by Claude. It supports multiple environments, authentication methods, parallel execution, rich reporting and CI/CD out of the box.

![Java](https://img.shields.io/badge/Java-17%20%7C%2021%20%7C%2025-orange)
![REST Assured](https://img.shields.io/badge/REST%20Assured-7.0.0-green)
![JUnit](https://img.shields.io/badge/JUnit-6.1.3-blue)
![Allure](https://img.shields.io/badge/Allure-3.2.0-yellow)
![Maven](https://img.shields.io/badge/Maven-3.9%2B-red)
![Docker](https://img.shields.io/badge/Docker-Supported-blue)

## 📦 Use it in your own project

**Start here: [USING_IN_YOUR_PROJECT.md](USING_IN_YOUR_PROJECT.md)**. It covers prerequisites, template vs. dependency,
pointing the framework at your API (base URLs, auth, environments, secrets), writing a first test, running locally and
in CI, enabling the AI features, and extending the framework.

Quick start:

```bash
mvn test -Punit                 # offline self-check: no network, no API key
mvn test -Papi                  # API tests against the dev environment (the free practice API)
mvn test -Denv=qa -Dgroups=smoke
mvn allure:serve                # open the Allure report
```

## 🤖 AI Features (optional)

All AI features are optional: the framework builds and runs without an API key. They switch on when Anthropic
credentials are present (`ANTHROPIC_API_KEY` or `ant auth login`) and default to the `claude-opus-5-5` model.

| Feature | Command | Without an API key |
|---|---|---|
| **Failure triage**: groups failed tests, classifies them (product bug, test bug, data, environment, auth) and explains root causes using the recorded HTTP traffic | `mvn -q compile exec:java -Dexec.args="triage --print"` | Heuristic triage report |
| **Test generation from OpenAPI/Swagger**: one service + one JUnit test class per tag, following this framework's conventions | `mvn -q compile exec:java -Dexec.args="generate-tests --spec <file-or-url> --tag <tag>"` | Writes ready-to-paste prompts |
| **Test data generation**: realistic or edge-case JSON mapped onto your POJOs | `mvn -q compile exec:java -Dexec.args="generate-data --class <FQCN> --count 5"` | Not available |
| **Coding-agent instructions** for Claude Code, Copilot and others | [AGENTS.md](AGENTS.md), [CLAUDE.md](CLAUDE.md), [.github/copilot-instructions.md](.github/copilot-instructions.md) | Always on |

The LLM provider is pluggable (`ai.provider`), and prompts are editable Markdown files in `src/main/resources/ai/prompts/`.
In CI, the triage report is added to the GitHub Actions job summary.

## 🚀 Features

### ✅ HTTP Methods Support
- **GET, POST, PUT, DELETE, PATCH** methods
- Comprehensive request/response handling
- Custom headers and parameters support

### ✅ Authentication Support
- **Bearer Token** authentication
- **Basic Authentication** (username/password)
- **API Key** authentication
- Dynamic header configuration
- Environment-specific auth configuration

### ✅ Serialization/Deserialization
- **Jackson** and **Gson** libraries support
- POJO-based request/response handling
- Automatic JSON conversion
- Custom serialization configurations

### ✅ Modular Framework Structure
```
src/
├── main/java/com/api/automation/
│   ├── auth/           # Authentication handlers
│   ├── client/         # Base API client
│   ├── config/         # Configuration management
│   ├── models/         # POJO models
│   ├── reporting/      # Reporting utilities
│   ├── retry/          # Retry mechanisms
│   ├── services/       # API service classes
│   └── utils/          # Utility classes
├── main/resources/
│   ├── config/         # Environment configurations
│   └── log4j2.xml      # Logging configuration
└── test/
    ├── java/com/api/automation/tests/
    │   ├── base/       # Base test classes
    │   ├── smoke/      # Smoke tests
    │   ├── regression/ # Regression tests
    │   └── suites/     # Test suites
    └── resources/testdata/ # Test data files
```

### ✅ Environment Configuration
- **Layered** configuration: `-D` system property → environment variable → `config/local.properties` → `config/<env>.properties` → `config/default.properties`
- Any key can be overridden by an env var (`base.url` → `BASE_URL`); `${SECRET}` / `${SECRET:default}` placeholders keep secrets out of git
- Clear error messages for missing required values

### ✅ CI/CD Integration
- **GitHub Actions** workflow
- **Azure DevOps** pipeline
- Parallel test execution
- Automated reporting
- Security scanning

### ✅ Comprehensive Reporting
- **Extent Reports** with HTML output
- **Allure Reports** with detailed analytics
- Request/response logging
- Screenshot capture (when applicable)
- Step-by-step execution logs

### ✅ Logging & Debugging
- **Log4j2** integration
- Request/response logging
- Separate log files for different components
- Configurable log levels
- Console and file output

### ✅ Error Handling & Retry Logic
- Robust exception handling
- Configurable retry mechanisms
- Custom retry annotations
- Failure analysis and reporting

### ✅ Parallel Execution
- Test classes run in parallel; methods inside a class keep their order
- Service objects are thread-safe: per-request settings (`withAuth`, `withQueryParam`, `withBody`...) never leak between requests or threads
- No REST Assured global state is mutated per test
- Thread count via `-Dparallel.threads=N`

### ✅ Docker Support
- **Dockerfile** for containerized execution
- **Docker Compose** for service orchestration
- Volume mounting for reports
- Environment variable support

## 🎯 Bonus Features

The framework includes advanced bonus features for enhanced API testing capabilities:

### ✅ **Advanced JSON Validation**
- **JSONPath utilities** for complex response validation
- **Path existence validation** and **array element counting**
- **Nested object extraction** and **structure validation**

### ✅ **API Import & Code Generation**
- **Swagger/OpenAPI import** - Generate tests from API specifications
- **Postman collection import** - Convert Postman tests to framework tests
- **Auto-generated service classes** and **test templates**
- **API documentation generation** from specifications

### ✅ **Debug & Troubleshooting Tools**
- **cURL command generation** for failed tests reproduction
- **HAR file generation** for browser dev tools analysis
- **Comprehensive debug reports** with troubleshooting suggestions
- **Automatic artifact generation** on test failures

### ✅ **Enhanced Data-Driven Testing**
- **CSV/Excel support** for comprehensive test data management
- **Random data generation** utilities for dynamic testing
- **JSON test data management** with validation
- **Parameterized test execution** with multiple data sources

📖 **[Complete Bonus Features Documentation →](BONUS_FEATURES.md)**

---

## 🔗 End-to-End API Chaining Flow

The framework includes comprehensive **End-to-End scenario tests** that demonstrate real-world API chaining - where the response from one API call is used as input for subsequent API calls.

### 📊 Flow Diagram

```
┌─────────────────────────────────────────────────────────────────────────────────────┐
│                        COMPLETE BILL PAYMENT E2E FLOW                               │
│                           (API Chaining Demonstration)                              │
└─────────────────────────────────────────────────────────────────────────────────────┘

    ┌──────────────┐
    │   Step 0     │
    │ Create User  │
    │   POST       │
    │  /v1/users   │
    └──────┬───────┘
           │
           │  userId: "user-abc123"
           ▼
    ┌──────────────┐
    │   Step 1     │
    │Create Biller │
    │   POST       │
    │ /v1/billers  │
    └──────┬───────┘
           │
           │  billerId: "biller-xyz789"
           ▼
    ┌──────────────┐
    │   Step 2     │◄─── Uses: userId + billerId
    │ Create Bill  │
    │   POST       │
    │  /v1/bills   │
    └──────┬───────┘
           │
           │  billId: "bill-def456"
           ▼
    ┌──────────────┐
    │   Step 3     │◄─── Uses: userId
    │Create Payment│
    │   Method     │
    │   POST       │
    │/v1/payment-  │
    │   methods    │
    └──────┬───────┘
           │
           │  paymentMethodId: "pm-ghi012"
           ▼
    ┌──────────────┐
    │   Step 4     │◄─── Uses: billId + userId + paymentMethodId
    │Make Payment  │     (COMPLETE API CHAINING!)
    │   POST       │
    │ /v1/payments │
    └──────┬───────┘
           │
           │  paymentId: "pay-jkl345"
           ▼
    ┌──────────────┐
    │   Step 5     │◄─── Uses: paymentId
    │   Verify     │
    │   Payment    │
    │    GET       │
    │/v1/payments/ │
    │    {id}      │
    └──────┬───────┘
           │
           ▼
    ┌──────────────┐
    │   Step 6     │◄─── Uses: billId
    │ Verify Bill  │
    │   Status     │
    │    GET       │
    │ /v1/bills/   │
    │    {id}      │
    └──────┬───────┘
           │
           ▼
    ┌──────────────┐
    │   Cleanup    │◄─── Uses: ALL IDs
    │  Delete All  │
    │  Test Data   │
    └──────────────┘
```

### 📝 High-Level Steps

| Step | Action | API Endpoint | Input | Output (Chained) |
|------|--------|--------------|-------|------------------|
| **0** | Create User | `POST /v1/users` | email, firstName, lastName | `userId` ➡️ |
| **1** | Create Biller | `POST /v1/billers` | name, displayName, category | `billerId` ➡️ |
| **2** | Create Bill | `POST /v1/bills` | `userId`, `billerId`, amount, customerIdentifier | `billId` ➡️ |
| **3** | Add Payment Method | `POST /v1/payment-methods` | `userId`, type, cardDetails | `paymentMethodId` ➡️ |
| **4** | Make Payment | `POST /v1/payments` | `billId`, `userId`, `paymentMethodId`, amount | `paymentId` ➡️ |
| **5** | Verify Payment | `GET /v1/payments/{id}` | `paymentId` | Payment details |
| **6** | Verify Bill Status | `GET /v1/bills/{id}` | `billId` | Bill status (PAID) |
| **Cleanup** | Delete Test Data | `DELETE` endpoints | All created IDs | Clean state |

### 🎯 What This Demonstrates

1. **API Chaining**: Response IDs from one API are passed to subsequent APIs
2. **Data Dependencies**: Bill requires User + Biller, Payment requires Bill + PaymentMethod
3. **Real-World Workflow**: Mimics actual bill payment business process
4. **Test Data Management**: Proper cleanup of created resources

### 🏃‍♂️ Run the E2E Tests

```bash
# Run E2E scenario tests
mvn clean test -Dtest=EndToEndScenarioTests -Denv=dev

# Run with verbose output
mvn clean test -Dtest=EndToEndScenarioTests -Denv=dev -X
```

### 📁 Test File Location

```
src/test/java/com/api/automation/tests/billpay/EndToEndScenarioTests.java
```

### 💡 Practice Exercises

Try extending the E2E tests with these exercises:

1. **Add a second payment method** and switch between them
2. **Create multiple bills** for the same biller and pay them in a loop
3. **Implement a partial payment** scenario (pay less than bill amount)
4. **Add error handling** for when a user tries to pay an already-paid bill
5. **Create a refund flow** and verify the bill status changes back

---

### ✅ Test Organization
- **Tag-based** test execution (@smoke, @regression)
- **Test suites** for different test types
- **Data-driven** testing support
- **JSON/CSV/Excel** test data support

## 📋 Prerequisites

- **Java 17** or higher (CI runs 17, 21 and 25)
- **Maven 3.9+**
- **Docker** (optional, for containerized execution)
- **Git** for version control

## 🛠️ Setup Instructions

### 1. Clone the Repository
```bash
git clone <repository-url>
cd RestAssuredFrameworkWithAgenticAI
```

### 2. Install Dependencies
```bash
mvn clean install
```

### 3. Configure Environment
Environment files live in `src/main/resources/config/` (`default.properties` plus `dev`, `qa`, `prod`).
Select one with `-Denv=qa`. See [USING_IN_YOUR_PROJECT.md](USING_IN_YOUR_PROJECT.md#3-point-it-at-your-api) for all options.

### 4. Set Environment Variables (Optional)
Secrets are referenced as `${VAR}` in the properties files and supplied as environment variables
(see [.env.example](.env.example)):
```bash
export QA_BASE_URL="https://qa.api.example.com"
export QA_API_TOKEN="your_bearer_token"
export ANTHROPIC_API_KEY="..."   # optional, enables AI features
```

## 🏃‍♂️ Running Tests

### Local Execution

#### Run All Tests
```bash
mvn clean test
```

#### Run Specific Environment
```bash
mvn clean test -Denv=qa
```

#### Run Smoke Tests
```bash
mvn clean test -Psmoke
```

#### Run Regression Tests
```bash
mvn clean test -Pregression
```

#### Run Specific Test Class
```bash
mvn clean test -Dtest=UserSmokeTest
```

#### Run Tests with Custom Parameters
```bash
mvn clean test -Denv=qa -Psuite=smoke -Dparallel.threads=6
```

### Docker Execution

#### Build Docker Image
```bash
docker build -t api-automation-tests .
```

#### Run Tests in Container
```bash
docker run --rm \
  -e env=dev \
  -e API_TOKEN=your_token \
  -v $(pwd)/test-output:/app/test-output \
  api-automation-tests
```

#### Using Docker Compose
```bash
# Run smoke tests
docker-compose up api-tests

# Run with custom environment
docker-compose run -e env=qa api-tests mvn clean test -Denv=qa -Pregression
```

## 📊 Reporting

### Extent Reports
- **Location**: `test-output/extent-reports/`
- **Format**: HTML with interactive features
- **Features**: Request/response details, screenshots, step logging

### Allure Reports
```bash
# Generate Allure report
mvn allure:report

# Serve Allure report
mvn allure:serve
```

### Logs
- **Application Logs**: `logs/api-tests.log`
- **Request/Response Logs**: `logs/request-response.log`

## 🧪 Adding New Tests

### 1. Create Test Data
Add test data in `src/test/resources/testdata/`:
```json
{
  "name": "Test User",
  "username": "testuser",
  "email": "test@example.com"
}
```

### 2. Create Test Class
```java
@Tag("smoke")
@Epic("User Management")
@Feature("User API")
public class NewUserTest extends BaseTest {
    
    private final UserService userService = new UserService();
    
    @Test
    @DisplayName("Test New Functionality")
    @Description("Test description")
    @Severity(SeverityLevel.CRITICAL)
    void testNewFunctionality() {
        logStep("Perform test step");
        
        Response response = userService.getAllUsers();
        
        logStep("Verify response");
        response.then()
                .statusCode(200)
                .body("size()", greaterThan(0));
        
        logVerification("Verification successful");
    }
}
```

### 3. Create Service Class (if needed)
```java
public class NewService extends BaseApiClient {
    
    public Response getResource() {
        return get("/resource");
    }
    
    public Response createResource(Object resource) {
        return withBody(resource).post("/resource");
    }
}
```

## 🔧 Configuration

### Environment Configuration
Update `src/main/resources/config/{env}.properties`:
```properties
base.url=https://api.example.com
api.timeout=30000
auth.type=bearer
auth.token=${API_TOKEN}
```

### Maven Profiles
```xml
<profile>
    <id>custom-env</id>
    <properties>
        <env>custom</env>
        <suite>custom</suite>
    </properties>
</profile>
```

### JUnit Configuration
Create `junit-platform.properties`:
```properties
junit.jupiter.execution.parallel.enabled=true
junit.jupiter.execution.parallel.mode.default=concurrent
junit.jupiter.execution.parallel.config.strategy=dynamic
```

## 🐳 Docker Configuration

### Environment Variables
```bash
ENV_NAME=dev
API_TOKEN=your_token
API_USERNAME=your_username
API_PASSWORD=your_password
MAVEN_OPTS=-Xmx1024m
```

### Volume Mounts
```bash
-v $(pwd)/test-output:/app/test-output
-v $(pwd)/logs:/app/logs
-v $(pwd)/allure-results:/app/allure-results
```

## 🔄 CI/CD Integration

### GitHub Actions
- Triggered on push/PR to main/develop
- Matrix strategy for multiple environments
- Artifact upload for reports
- Security scanning with Trivy

### Azure DevOps
- Multi-stage pipeline
- Parallel job execution
- Test result publishing
- Docker container testing

### Pipeline Configuration
```yaml
# Environment variables
API_TOKEN: ${{ secrets.API_TOKEN }}
API_USERNAME: ${{ secrets.API_USERNAME }}
API_PASSWORD: ${{ secrets.API_PASSWORD }}
API_KEY: ${{ secrets.API_KEY }}
```

## 📈 Best Practices

### Test Design
- Use Page Object Model concepts for API services
- Implement data-driven testing for comprehensive coverage
- Use meaningful test names and descriptions
- Add appropriate tags for test categorization

### Error Handling
- Implement retry mechanisms for flaky tests
- Use custom exceptions for better error reporting
- Log all API interactions for debugging

### Data Management
- Use external data files (JSON, CSV, Excel)
- Implement data builders for complex objects
- Use random data generation where appropriate

### Reporting
- Log each test step for better traceability
- Include request/response details in reports
- Use screenshots and attachments when relevant

## 🔍 Troubleshooting

### Common Issues

#### Authentication Failures
```bash
# Check environment variables
echo $API_TOKEN

# Verify configuration
cat src/main/resources/config/dev.properties
```

#### Test Failures
```bash
# Check logs
tail -f logs/api-tests.log

# Run with debug logging
mvn clean test -Dlog.level=DEBUG
```

#### Report Generation Issues
```bash
# Clear previous reports
rm -rf test-output/*

# Regenerate reports
mvn clean test allure:report
```

## 📚 Additional Resources

- [REST Assured Documentation](https://rest-assured.io/)
- [JUnit 5 User Guide](https://junit.org/junit5/docs/current/user-guide/)
- [Allure Framework](https://docs.qameta.io/allure/)
- [Extent Reports](https://www.extentreports.com/)
- [Docker Documentation](https://docs.docker.com/)

## 🤝 Contributing

1. Fork the repository
2. Create a feature branch
3. Make your changes
4. Add tests for new functionality
5. Ensure all tests pass
6. Submit a pull request

## 📄 License

This project is licensed under the MIT License - see the LICENSE file for details.

## 🆘 Support

For questions and support:
- Create an issue in the repository
- Contact the development team
- Check the troubleshooting section

---

**Happy Testing! 🚀**
