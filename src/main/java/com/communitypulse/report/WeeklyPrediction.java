package com.communitypulse.report;

import java.util.List;

/** Forward-looking inference for the upcoming week, explicitly separated from historical observations. */
public record WeeklyPrediction(String statement, String rationale, List<SourceReference> supportingSources) {

    public WeeklyPrediction {
        supportingSources = supportingSources == null ? List.of() : List.copyOf(supportingSources);
    }
}
