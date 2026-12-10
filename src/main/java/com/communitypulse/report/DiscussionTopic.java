package com.communitypulse.report;

import java.util.List;

/** Historical observation of a discussion theme from the reporting window. */
public record DiscussionTopic(String title, String summary, List<SourceReference> sources) {

    public DiscussionTopic {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }
}
