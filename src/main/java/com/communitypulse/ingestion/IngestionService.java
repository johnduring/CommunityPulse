package com.communitypulse.ingestion;

import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.DocumentRepository;
import com.communitypulse.ingestion.AlgoliaSearchResponse.AlgoliaHit;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Collects the last {@code windowDays} of Hacker News discussions, cleans them and stores new ones as PENDING
 * (to be embedded later). Only one run may be active at a time; scheduled and manual runs share this guard.
 */
@Service
public class IngestionService implements SmartInitializingSingleton {

    private enum Outcome { STORED, DUPLICATE, SKIPPED }

    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final AtomicBoolean running = new AtomicBoolean();
    private final HackerNewsClient client;
    private final DocumentMapper mapper;
    private final DocumentRepository documents;
    private final IngestionRunRepository runs;
    private final IngestionProperties properties;
    private final Executor executor;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public IngestionService(HackerNewsClient client, DocumentMapper mapper, DocumentRepository documents,
                            IngestionRunRepository runs, IngestionProperties properties,
                            @Qualifier("ingestionExecutor") Executor executor, Clock clock,
                            ApplicationEventPublisher events) {
        this.client = client;
        this.mapper = mapper;
        this.documents = documents;
        this.runs = runs;
        this.properties = properties;
        this.executor = executor;
        this.clock = clock;
        this.events = events;
    }

    @Override
    public void afterSingletonsInstantiated() {
        failInterruptedRuns();
    }

    void failInterruptedRuns() {
        int count = runs.failInterruptedRuns(clock.instant());
        if (count > 0) {
            log.warn("Marked {} interrupted ingestion run(s) as FAILED", count);
        }
    }

    /** Manual trigger: returns immediately with the RUNNING record. */
    public IngestionRun startAsync() {
        IngestionRun run = claim();
        try {
            executor.execute(() -> execute(run));
            return run;
        } catch (RuntimeException e) {
            running.set(false);
            try {
                runs.update(run.failed(clock.instant(), "Unable to schedule ingestion task"));
            } catch (RuntimeException updateError) {
                log.warn("Failed to mark rejected ingestion run {} as FAILED", run.id(), updateError);
            }
            throw e;
        }
    }

    /** Scheduled trigger: runs on the calling thread. */
    public IngestionRun runNow() {
        return execute(claim());
    }

    public Optional<IngestionRun> latestRun() {
        return runs.findLatest();
    }

    private IngestionRun claim() {
        if (!running.compareAndSet(false, true)) {
            throw new IngestionInProgressException();
        }
        try {
            return runs.create(clock.instant());
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
    }

    private IngestionRun execute(IngestionRun run) {
        IngestionRun finished;
        try {
            try {
                finished = run.succeeded(clock.instant(), ingest());
            } catch (HackerNewsException e) {
                log.error("Ingestion run {} failed due to Hacker News API error", run.id(), e);
                finished = run.failed(clock.instant(), "Hacker News API request failed");
            } catch (RuntimeException e) {
                log.error("Ingestion run {} failed", run.id(), e);
                finished = run.failed(clock.instant(), "Internal ingestion error");
            }
            runs.update(finished);
        } finally {
            running.set(false);
        }
        log.info("Ingestion run {} finished: {}", finished.id(), finished);
        events.publishEvent(new IngestionFinishedEvent(finished));
        return finished;
    }

    private IngestionCounts ingest() {
        Instant to = clock.instant();
        Instant from = to.minus(Duration.ofDays(properties.windowDays()));
        List<Optional<CommunityDocument>> candidates = collectCandidates(from, to);
        Map<Outcome, Long> outcomes = candidates.stream()
                .collect(Collectors.groupingBy(this::store, () -> new EnumMap<>(Outcome.class), Collectors.counting()));
        return new IngestionCounts(candidates.size(),
                count(outcomes, Outcome.STORED), count(outcomes, Outcome.DUPLICATE), count(outcomes, Outcome.SKIPPED));
    }

    private List<Optional<CommunityDocument>> collectCandidates(Instant from, Instant to) {
        List<Optional<CommunityDocument>> candidates = new ArrayList<>();
        for (AlgoliaHit story : client.fetchStories(from, to)) {
            candidates.add(mapper.toStory(story));
            fetchComments(story).forEach(comment -> candidates.add(mapper.toComment(comment, story.id())));
        }
        return candidates;
    }

    /** A single story's comments failing must not abort the whole run. */
    private List<AlgoliaHit> fetchComments(AlgoliaHit story) {
        try {
            return client.fetchTopLevelComments(story.id());
        } catch (HackerNewsException e) {
            log.warn("Skipping comments of story {}: {}", story.id(), e.getMessage());
            return List.of();
        }
    }

    private Outcome store(Optional<CommunityDocument> candidate) {
        return candidate
                .map(doc -> documents.insertIfNew(doc, clock.instant()) ? Outcome.STORED : Outcome.DUPLICATE)
                .orElse(Outcome.SKIPPED);
    }

    private static int count(Map<Outcome, Long> outcomes, Outcome outcome) {
        return outcomes.getOrDefault(outcome, 0L).intValue();
    }
}
