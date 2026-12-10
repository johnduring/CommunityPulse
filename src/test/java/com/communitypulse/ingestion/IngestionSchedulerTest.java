package com.communitypulse.ingestion;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IngestionSchedulerTest {

    @Mock IngestionService service;

    @Test
    void delegatesToServiceRunNow() {
        new IngestionScheduler(service).ingest();

        verify(service).runNow();
    }

    @Test
    void swallowsInProgressConflictWithoutThrowing() {
        when(service.runNow()).thenThrow(new IngestionInProgressException());

        new IngestionScheduler(service).ingest();

        verify(service).runNow();
    }
}
