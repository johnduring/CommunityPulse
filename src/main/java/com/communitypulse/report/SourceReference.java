package com.communitypulse.report;

import java.time.Instant;

/** Citation to a community discussion. {@code timestamp} may be null if omitted by the model. */
public record SourceReference(String id, String title, String url, Instant timestamp) {
}
