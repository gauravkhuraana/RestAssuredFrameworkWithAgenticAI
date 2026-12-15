package com.api.automation.tests.base;

import com.api.automation.config.ConfigManager;
import com.api.automation.reporting.ExtentReportManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Optional base class for API tests: Extent report entries and step logging.
 *
 * <p>Tests do not have to extend it. Allure capture, timeouts and the failure context for AI triage
 * are part of every {@code BaseApiClient} spec and of the auto-registered JUnit extension.
 * Nothing here touches REST Assured's global state, so classes can run in parallel.
 */
public abstract class BaseTest {
    protected static final Logger logger = LoggerFactory.getLogger(BaseTest.class);
    protected static final ConfigManager config = ConfigManager.getInstance();

    @BeforeAll
    static void setUpClass() {
        if (config.getBooleanProperty("report.extent.enabled", true)) {
            ExtentReportManager.initReports();
        }
        logger.info("Environment: {} | base.url: {}", config.getEnvironment(), config.getProperty("base.url"));
    }

    @BeforeEach
    void setUp(TestInfo testInfo) {
        String testName = testInfo.getDisplayName();
        String testClass = testInfo.getTestClass().map(Class::getSimpleName).orElse("Unknown");
        logger.info("Starting test: {} in class: {}", testName, testClass);

        ExtentReportManager.createTest(testName, "API Test: " + testName);
        ExtentReportManager.logInfo("Environment: " + config.getEnvironment());
        testInfo.getTags().forEach(ExtentReportManager::addTag);
    }

    @AfterEach
    void tearDown(TestInfo testInfo) {
        logger.info("Completed test: {}", testInfo.getDisplayName());
        ExtentReportManager.endTest();
    }

    @AfterAll
    static void tearDownClass() {
        ExtentReportManager.flushReports();
    }

    protected void logStep(String step) {
        logger.info("STEP: {}", step);
        ExtentReportManager.logInfo("STEP: " + step);
    }

    protected void logVerification(String verification) {
        logger.info("VERIFICATION: {}", verification);
        ExtentReportManager.logPass("VERIFICATION: " + verification);
    }

    protected void logFailure(String message) {
        logger.error("FAILURE: {}", message);
        ExtentReportManager.logFail("FAILURE: " + message);
    }

    protected void logFailure(String message, Throwable throwable) {
        logger.error("FAILURE: {}", message, throwable);
        ExtentReportManager.logFail("FAILURE: " + message, throwable);
    }
}
