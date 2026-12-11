package com.communitypulse.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.DocumentRepository;
import com.communitypulse.ingestion.AlgoliaSearchResponse.AlgoliaHit;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class IngestionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final String LONG_TEXT = "A sufficiently long comment about scaling a Postgres cluster in production.";

    @Mock HackerNewsClient client;
    @Mock DocumentRepository documents;
    @Mock IngestionRunRepository runs;
    @Mock ApplicationEventPublisher events;

    private final IngestionProperties properties = new IngestionProperties(7, 20, 30, 10, 40, 2000);
    private final List<Runnable> queued = new ArrayList<>();
    private IngestionService service;

    @BeforeEach
    void setUp() {
        Executor deferred = queued::add;
        var mapper = new DocumentMapper(new TextCleaner(properties), properties);
        service = new IngestionService(client, mapper, documents, runs, properties, deferred,
                Clock.fixed(NOW, ZoneOffset.UTC), events);
        Mockito.lenient().when(runs.create(NOW)).thenReturn(IngestionRun.started(1L, NOW));
    }

    @Test
    void storesNewDocumentsAndCountsDuplicatesAndSkips() {
        when(client.fetchStories(NOW.minusSeconds(7 * 86_400), NOW)).thenReturn(List.of(story(1)));
        when(client.fetchTopLevelComments(1)).thenReturn(List.of(comment(2, LONG_TEXT), comment(3, LONG_TEXT + "!"), comment(4, "short")));
        when(documents.insertIfNew(any(), any())).thenReturn(true, true, false);

        IngestionRun run = service.runNow();

        assertThat(run.status()).isEqualTo(IngestionRun.Status.SUCCEEDED);
        assertThat(run).extracting(IngestionRun::fetched, IngestionRun::stored, IngestionRun::duplicates, IngestionRun::skipped)
                .containsExactly(4, 2, 1, 1);
        Mockito.verify(runs).update(run);
        Mockito.verify(events).publishEvent(new IngestionFinishedEvent(run));
    }

    @Test
    void storedDocumentsKeepSourceUrlAndTimestamp() {
        when(client.fetchStories(any(), any())).thenReturn(List.of(story(1)));
        when(client.fetchTopLevelComments(anyLong())).thenReturn(List.of());
        when(documents.insertIfNew(any(), any())).thenReturn(true);

        service.runNow();

        var captor = ArgumentCaptor.forClass(CommunityDocument.class);
        Mockito.verify(documents).insertIfNew(captor.capture(), any());
        assertThat(captor.getValue().sourceUrl()).isEqualTo("https://news.ycombinator.com/item?id=1");
        assertThat(captor.getValue().createdAt()).isEqualTo(Instant.ofEpochSecond(1_700_000_000L));
    }

    @Test
    void commentFailureMarksRunPartialAndTracksFailedFetches() {
        when(client.fetchStories(any(), any())).thenReturn(List.of(story(1), story(2)));
        when(client.fetchTopLevelComments(1)).thenThrow(new HackerNewsException("boom", null));
        when(client.fetchTopLevelComments(2)).thenReturn(List.of());
        when(documents.insertIfNew(any(), any())).thenReturn(true);

        IngestionRun run = service.runNow();

        assertThat(run.status()).isEqualTo(IngestionRun.Status.PARTIAL);
        assertThat(run.failedFetches()).isEqualTo(1);
        assertThat(run.stored()).isEqualTo(2);
    }

    @Test
    void storyFetchFailureMarksRunFailedAndReleasesTheGuard() {
        when(client.fetchStories(any(), any())).thenThrow(new HackerNewsException("down", null)).thenReturn(List.of());

        IngestionRun failed = service.runNow();
        IngestionRun retried = service.runNow();

        assertThat(failed.status()).isEqualTo(IngestionRun.Status.FAILED);
        assertThat(failed.error()).isEqualTo("Hacker News API request failed");
        assertThat(retried.status()).isEqualTo(IngestionRun.Status.SUCCEEDED);
    }

    @Test
    void failInterruptedRunsDelegatesToRepository() {
        when(runs.failInterruptedRuns(NOW)).thenReturn(2);

        service.failInterruptedRuns();

        Mockito.verify(runs).failInterruptedRuns(NOW);
    }

    @Test
    void releasesGuardWhenExecutorRejectsTask() {
        var mapper = new DocumentMapper(new TextCleaner(properties), properties);
        Executor rejecting = r -> {
            throw new java.util.concurrent.RejectedExecutionException("shutting down");
        };
        var svc = new IngestionService(client, mapper, documents, runs, properties, rejecting,
                Clock.fixed(NOW, ZoneOffset.UTC), events);

        assertThatThrownBy(svc::startAsync).isInstanceOf(java.util.concurrent.RejectedExecutionException.class);
        Mockito.verify(runs).update(any());
        // Guard must be released so a subsequent call can still attempt to claim
        assertThatThrownBy(svc::startAsync).isInstanceOf(java.util.concurrent.RejectedExecutionException.class);
    }

    @Test
    void rejectsOverlappingRunsUntilTheActiveOneFinishes() {
        when(client.fetchStories(any(), any())).thenReturn(List.of());

        service.startAsync();

        assertThatThrownBy(service::startAsync).isInstanceOf(IngestionInProgressException.class);
        queued.getFirst().run();
        assertThat(service.startAsync().status()).isEqualTo(IngestionRun.Status.RUNNING);
    }

    private static AlgoliaHit story(long id) {
        return new AlgoliaHit(String.valueOf(id), "Story " + id, null, "alice", 100, null, null, 1_700_000_000L, null, null);
    }

    private static AlgoliaHit comment(long id, String text) {
        return new AlgoliaHit(String.valueOf(id), null, null, "bob", null, null, text, 1_700_000_100L, 1L, 1L);
    }
}
