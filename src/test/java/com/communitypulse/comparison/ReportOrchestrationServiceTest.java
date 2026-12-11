package com.communitypulse.comparison;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.communitypulse.config.AiAvailability;
import com.communitypulse.config.AiNotConfiguredException;
import com.communitypulse.report.BaselineReportGenerator;
import com.communitypulse.report.CommunityReport;
import com.communitypulse.report.RagReportGenerator;
import com.communitypulse.report.RagReportGenerator.RagGenerationResult;
import com.communitypulse.report.ReportMode;
import com.communitypulse.report.ReportProperties;
import com.communitypulse.retrieval.DateRange;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReportOrchestrationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final DateRange EXPECTED_RANGE = new DateRange(NOW.minusSeconds(7 * 86_400), NOW);

    @Mock BaselineReportGenerator baselineGenerator;
    @Mock RagReportGenerator ragGenerator;
    @Mock ReportComparisonRepository repository;

    private final ReportProperties properties = new ReportProperties("Hacker News", 7, 6000, 800);
    private final ComparisonService comparisonService = new ComparisonService();
    private final DemoReportProvider demoProvider = new DemoReportProvider(properties);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private ReportOrchestrationService service(String apiKey) {
        return new ReportOrchestrationService(baselineGenerator, ragGenerator, comparisonService,
                repository, demoProvider, properties, new AiAvailability(apiKey), clock);
    }

    @Test
    void usesSingleTimestampAndDateRangeForBothReportsAndPersistsComparison() {
        var baseline = stubReport(ReportMode.BASELINE);
        var rag = stubReport(ReportMode.RAG);
        when(baselineGenerator.generate(EXPECTED_RANGE, NOW)).thenReturn(baseline);
        when(ragGenerator.generate(EXPECTED_RANGE, NOW))
                .thenReturn(new RagGenerationResult(rag, List.of(), List.of()));

        ReportComparison result = service("live-key").generate(null, false);

        assertThat(result.demoMode()).isFalse();
        assertThat(result.generatedAt()).isEqualTo(NOW);
        assertThat(result.reportingPeriod()).isEqualTo(EXPECTED_RANGE);
        assertThat(result.baseline().reportingPeriod()).isEqualTo(result.rag().reportingPeriod());
        verify(repository).save(result);
    }

    @Test
    void failsWithAiNotConfiguredWhenLiveRequestedWithoutApiKey() {
        assertThatThrownBy(() -> service("").generate(7, false))
                .isInstanceOf(AiNotConfiguredException.class);
        verifyNoInteractions(baselineGenerator, ragGenerator, repository);
    }

    @Test
    void demoModeReturnsClearlyLabeledSampleWithoutFabricatingMetricsOrPersisting() {
        ReportComparison demo = service("").generate(7, true);

        assertThat(demo.demoMode()).isTrue();
        assertThat(demo.demoNotice()).contains("DEMO MODE");
        assertThat(demo.baseline().llmLatencyMs()).isNull();
        assertThat(demo.baseline().inputTokens()).isNull();
        assertThat(demo.rag().llmLatencyMs()).isNull();
        assertThat(demo.rag().inputTokens()).isNull();
        assertThat(demo.rag().retrievedDocumentCount()).isZero();
        verifyNoInteractions(baselineGenerator, ragGenerator, repository);
    }

    @Test
    void rejectsConcurrentLiveGenerationAndAllowsDemoMode() throws Exception {
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var baseline = stubReport(ReportMode.BASELINE);
        var rag = stubReport(ReportMode.RAG);
        when(baselineGenerator.generate(EXPECTED_RANGE, NOW)).thenAnswer(inv -> {
            started.countDown();
            release.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return baseline;
        });
        when(ragGenerator.generate(EXPECTED_RANGE, NOW)).thenReturn(new RagGenerationResult(rag, List.of(), List.of()));

        var svc = service("live-key");
        var thread = new Thread(() -> svc.generate(7, false));
        thread.start();
        assertThat(started.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> svc.generate(7, false)).isInstanceOf(ReportInProgressException.class);
        assertThat(svc.generate(7, true).demoMode()).isTrue();

        release.countDown();
        thread.join(5000);
    }

    @Test
    void demoSampleTimestampsStayWithinShortReportingWindow() {
        ReportComparison demo = service("").generate(3, true);
        DateRange period = demo.reportingPeriod();

        demo.rag().topics().stream()
                .flatMap(t -> t.sources().stream())
                .forEach(src -> assertThat(src.timestamp()).isBetween(period.from(), period.to()));
    }

    @Test
    void demoModeWorksEvenWhenLiveKeyIsConfigured() {
        ReportComparison demo = service("live-key").generate(7, true);

        assertThat(demo.demoMode()).isTrue();
        verifyNoInteractions(baselineGenerator, ragGenerator, repository);
    }

    @Test
    void rejectsOutOfRangeWindowDays() {
        assertThatThrownBy(() -> service("key").generate(0, false)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service("key").generate(31, false)).isInstanceOf(IllegalArgumentException.class);
    }

    private static CommunityReport stubReport(ReportMode mode) {
        return new CommunityReport(mode, "Hacker News", EXPECTED_RANGE, "Summary", List.of(), List.of(),
                "Limits", "gpt-4o-mini", NOW, 100L, 120L, 80, 40, 0, 0, false, null);
    }
}
