package com.communitypulse.comparison;

import com.communitypulse.config.AiAvailability;
import com.communitypulse.report.BaselineReportGenerator;
import com.communitypulse.report.CommunityReport;
import com.communitypulse.report.RagReportGenerator;
import com.communitypulse.report.RagReportGenerator.RagGenerationResult;
import com.communitypulse.report.ReportProperties;
import com.communitypulse.retrieval.DateRange;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Service;

/**
 * Coordinates paired baseline and RAG generation using a single captured UTC timestamp and date window,
 * computes A/B metrics, and persists the resulting comparison.
 */
@Service
public class ReportOrchestrationService {

    static final int MIN_WINDOW_DAYS = 1;
    static final int MAX_WINDOW_DAYS = 30;

    private final AtomicBoolean generating = new AtomicBoolean();
    private final BaselineReportGenerator baselineGenerator;
    private final RagReportGenerator ragGenerator;
    private final ComparisonService comparisonService;
    private final ReportComparisonRepository repository;
    private final DemoReportProvider demoProvider;
    private final ReportProperties properties;
    private final AiAvailability ai;
    private final Clock clock;

    public ReportOrchestrationService(
            BaselineReportGenerator baselineGenerator,
            RagReportGenerator ragGenerator,
            ComparisonService comparisonService,
            ReportComparisonRepository repository,
            DemoReportProvider demoProvider,
            ReportProperties properties,
            AiAvailability ai,
            Clock clock) {
        this.baselineGenerator = baselineGenerator;
        this.ragGenerator = ragGenerator;
        this.comparisonService = comparisonService;
        this.repository = repository;
        this.demoProvider = demoProvider;
        this.properties = properties;
        this.ai = ai;
        this.clock = clock;
    }

    public ReportComparison generate(Integer requestedWindowDays, boolean demo) {
        int windowDays = resolveWindowDays(requestedWindowDays);
        Instant generatedAt = clock.instant();
        DateRange reportingPeriod = new DateRange(generatedAt.minus(Duration.ofDays(windowDays)), generatedAt);

        if (demo) {
            return demoProvider.sampleComparison(reportingPeriod, generatedAt);
        }
        ai.requireConfigured();
        if (!generating.compareAndSet(false, true)) {
            throw new ReportInProgressException();
        }
        try {
            CommunityReport baseline = baselineGenerator.generate(reportingPeriod, generatedAt);
            RagGenerationResult ragResult = ragGenerator.generate(reportingPeriod, generatedAt);
            ComparisonSummary summary = comparisonService.compare(
                    baseline, ragResult.report(), ragResult.suppliedDocuments());

            ReportComparison comparison = new ReportComparison(
                    UUID.randomUUID(),
                    false,
                    null,
                    properties.communityName(),
                    reportingPeriod,
                    generatedAt,
                    baseline,
                    ragResult.report(),
                    summary);
            repository.save(comparison);
            return comparison;
        } finally {
            generating.set(false);
        }
    }

    public Optional<ReportComparison> latest() {
        return repository.findLatest();
    }

    private int resolveWindowDays(Integer requested) {
        int days = requested == null ? properties.windowDays() : requested;
        if (days < MIN_WINDOW_DAYS || days > MAX_WINDOW_DAYS) {
            throw new IllegalArgumentException(
                    "windowDays must be between %d and %d".formatted(MIN_WINDOW_DAYS, MAX_WINDOW_DAYS));
        }
        return days;
    }
}
