package com.communitypulse.ingestion;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class IngestionRunRepository {

    private final JdbcClient jdbc;

    public IngestionRunRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public IngestionRun create(Instant startedAt) {
        long id = jdbc.sql("INSERT INTO ingestion_run (status, started_at) VALUES ('RUNNING', :startedAt) RETURNING id")
                .param("startedAt", startedAt.atOffset(ZoneOffset.UTC))
                .query(Long.class)
                .single();
        return IngestionRun.started(id, startedAt);
    }

    public void update(IngestionRun run) {
        jdbc.sql("""
                        UPDATE ingestion_run
                           SET status = :status, finished_at = :finishedAt, fetched = :fetched,
                               stored = :stored, duplicates = :duplicates, skipped = :skipped,
                               failed_fetches = :failedFetches, error = :error
                         WHERE id = :id
                        """)
                .param("status", run.status().name())
                .param("finishedAt", run.finishedAt() == null ? null : run.finishedAt().atOffset(ZoneOffset.UTC))
                .param("fetched", run.fetched())
                .param("stored", run.stored())
                .param("duplicates", run.duplicates())
                .param("skipped", run.skipped())
                .param("failedFetches", run.failedFetches())
                .param("error", run.error())
                .param("id", run.id())
                .update();
    }

    public Optional<IngestionRun> findLatest() {
        return jdbc.sql("SELECT * FROM ingestion_run ORDER BY id DESC LIMIT 1")
                .query(IngestionRunRepository::mapRow)
                .optional();
    }

    /** Runs still marked RUNNING after a restart can never complete; mark them FAILED. */
    public int failInterruptedRuns(Instant now) {
        return jdbc.sql("""
                        UPDATE ingestion_run
                           SET status = 'FAILED', finished_at = :now, error = 'Interrupted by application restart'
                         WHERE status = 'RUNNING'
                        """)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    private static IngestionRun mapRow(ResultSet rs, int rowNum) throws SQLException {
        OffsetDateTime finishedAt = rs.getObject("finished_at", OffsetDateTime.class);
        return new IngestionRun(
                rs.getLong("id"),
                IngestionRun.Status.valueOf(rs.getString("status")),
                rs.getObject("started_at", OffsetDateTime.class).toInstant(),
                finishedAt == null ? null : finishedAt.toInstant(),
                rs.getInt("fetched"),
                rs.getInt("stored"),
                rs.getInt("duplicates"),
                rs.getInt("skipped"),
                rs.getInt("failed_fetches"),
                rs.getString("error"));
    }
}
