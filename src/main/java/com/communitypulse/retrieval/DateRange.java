package com.communitypulse.retrieval;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Inclusive time window applied to every retrieval. */
public record DateRange(Instant from, Instant to) {

    public DateRange {
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("'from' must not be after 'to'");
        }
    }

    public static DateRange lastDays(int days, Clock clock) {
        Instant now = clock.instant();
        return new DateRange(now.minus(Duration.ofDays(days)), now);
    }
}
