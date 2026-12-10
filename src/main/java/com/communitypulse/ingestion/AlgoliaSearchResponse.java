package com.communitypulse.ingestion;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;

/** Subset of the Algolia HN Search API response that we use. */
@JsonIgnoreProperties(ignoreUnknown = true)
record AlgoliaSearchResponse(List<AlgoliaHit> hits, int nbPages) {

    AlgoliaSearchResponse {
        hits = hits == null ? List.of() : hits;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AlgoliaHit(
            String objectID,
            String title,
            String url,
            String author,
            Integer points,
            @JsonProperty("story_text") String storyText,
            @JsonProperty("comment_text") String commentText,
            @JsonProperty("created_at_i") long createdAtEpochSeconds,
            @JsonProperty("parent_id") Long parentId,
            @JsonProperty("story_id") Long storyId) {

        long id() {
            return Long.parseLong(objectID);
        }

        Instant createdAt() {
            return Instant.ofEpochSecond(createdAtEpochSeconds);
        }
    }
}
