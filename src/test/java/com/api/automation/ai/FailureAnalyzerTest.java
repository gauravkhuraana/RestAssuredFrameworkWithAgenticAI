package com.api.automation.ai;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class FailureAnalyzerTest {

    private static final String REPORT = """
            <?xml version="1.0" encoding="UTF-8"?>
            <testsuite name="com.example.BillTests" tests="6" failures="3" errors="1" skipped="1">
              <testcase classname="com.example.BillTests" name="createBill" time="0.2">
                <failure type="org.opentest4j.AssertionFailedError" message="expected: &lt;201&gt; but was: &lt;500&gt;">trace</failure>
              </testcase>
              <testcase classname="com.example.BillTests" name="updateBill" time="0.2">
                <failure type="org.opentest4j.AssertionFailedError" message="expected: &lt;200&gt; but was: &lt;500&gt;">trace</failure>
              </testcase>
              <testcase classname="com.example.BillTests" name="getProfile" time="0.1">
                <failure type="org.opentest4j.AssertionFailedError" message="expected: &lt;200&gt; but was: &lt;401&gt;">trace</failure>
              </testcase>
              <testcase classname="com.example.BillTests" name="health" time="0.1">
                <error type="com.api.automation.client.BaseApiClient$ApiRequestException" message="GET /health failed: java.net.ConnectException: Connection refused">trace</error>
              </testcase>
              <testcase classname="com.example.BillTests" name="skipped"><skipped/></testcase>
              <testcase classname="com.example.BillTests" name="passes" time="0.1"/>
            </testsuite>
            """;

    private Path writeReport(Path dir) throws Exception {
        Path reports = Files.createDirectories(dir.resolve("surefire-reports"));
        Files.writeString(reports.resolve("TEST-com.example.BillTests.xml"), REPORT);
        return reports;
    }

    @Test
    void groups_and_classifies_failures_offline(@TempDir Path dir) throws Exception {
        FailureAnalyzer analyzer = new FailureAnalyzer(new NoOpLlmClient("test"));
        FailureAnalyzer.Result result = analyzer.analyze(writeReport(dir), dir.resolve("none"), dir.resolve("out"));

        assertThat(result.total()).isEqualTo(6);
        assertThat(result.failed()).isEqualTo(3);
        assertThat(result.errored()).isEqualTo(1);
        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.aiAnalysis()).isNull();
        // the two 500s differ only in the expected code, so they are separate signatures but same category
        assertThat(result.groups()).extracting(FailureAnalyzer.Group::category)
                .contains("PRODUCT_BUG", "AUTH_CONFIG", "ENVIRONMENT");
        String md = Files.readString(result.markdownReport());
        assertThat(md).contains("Heuristic triage").contains("AI analysis not run");
        assertThat(dir.resolve("out/failure-analysis.json")).exists();
    }

    @Test
    void adds_ai_analysis_when_llm_available(@TempDir Path dir) throws Exception {
        FakeLlmClient llm = new FakeLlmClient(prompt -> "## Summary\nThe bills endpoint is returning 500.");
        FailureAnalyzer.Result result = new FailureAnalyzer(llm).analyze(writeReport(dir), null, dir.resolve("out"));

        assertThat(llm.userPrompts).hasSize(1);
        assertThat(llm.userPrompts.get(0)).contains("createBill").contains("Connection refused");
        assertThat(Files.readString(result.markdownReport())).contains("## AI analysis").contains("returning 500");
    }

    @Test
    void no_reports_is_not_an_error(@TempDir Path dir) throws Exception {
        FailureAnalyzer.Result result = new FailureAnalyzer(new NoOpLlmClient("test"))
                .analyze(dir.resolve("missing"), null, dir.resolve("out"));
        assertThat(result.total()).isZero();
        assertThat(Files.readString(result.markdownReport())).contains("No test reports found");
    }
}
