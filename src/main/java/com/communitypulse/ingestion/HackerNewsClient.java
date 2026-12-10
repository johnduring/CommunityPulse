package com.communitypulse.ingestion;

import com.communitypulse.ingestion.AlgoliaSearchResponse.AlgoliaHit;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Reads the Algolia Hacker News Search API.
 * <ul>
 *   <li>Stories are fetched per one-day slice, ranked by points, so each day is represented
 *       and no query nears Algolia's 1000-result ceiling.</li>
 *   <li>Pagination follows {@code nbPages}, bounded by the per-day cap and {@link #MAX_PAGES_PER_SLICE}.</li>
 *   <li>Transient failures (network, 429, 5xx) are retried with linear backoff.</li>
 * </ul>
 */
@Component
public class HackerNewsClient {

    private static final Logger log = LoggerFactory.getLogger(HackerNewsClient.class);
    private static final String HIT_FIELDS =
            "objectID,title,url,author,points,story_text,comment_text,created_at_i,parent_id,story_id";
    private static final String SEARCH_URI = "/search?tags={tags}&hitsPerPage={size}&page={page}"
            + "&attributesToRetrieve=" + HIT_FIELDS + "&attributesToHighlight=none";
    private static final String FILTER_PARAM = "&numericFilters={filters}";
    private static final Duration SLICE = Duration.ofDays(1);
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PAGES_PER_SLICE = 10;
    private static final int COMMENT_CANDIDATES = 100;

    private final RestClient restClient;
    private final HackerNewsProperties hn;
    private final IngestionProperties ingestion;

    public HackerNewsClient(RestClient hackerNewsRestClient, HackerNewsProperties hn, IngestionProperties ingestion) {
        this.restClient = hackerNewsRestClient;
        this.hn = hn;
        this.ingestion = ingestion;
    }

    /** Top stories (by points) for each day-slice in [from, to), newest slice last. */
    public List<AlgoliaHit> fetchStories(Instant from, Instant to) {
        long sliceCount = (long) Math.ceil((double) Duration.between(from, to).toSeconds() / SLICE.toSeconds());
        return IntStream.range(0, (int) sliceCount)
                .mapToObj(i -> from.plus(SLICE.multipliedBy(i)))
                .flatMap(start -> topStories(start, min(start.plus(SLICE), to)).stream())
                .toList();
    }

    /** Top-level comments of a story (comments whose parent is the story itself), up to the configured limit. */
    public List<AlgoliaHit> fetchTopLevelComments(long storyId) {
        var response = search("comment,story_" + storyId, null, COMMENT_CANDIDATES, 0);
        return response.hits().stream()
                .filter(hit -> hit.parentId() != null && hit.parentId() == storyId)
                .limit(ingestion.maxCommentsPerStory())
                .toList();
    }

    private List<AlgoliaHit> topStories(Instant start, Instant end) {
        String filters = "created_at_i>=%d,created_at_i<%d,points>=%d"
                .formatted(start.getEpochSecond(), end.getEpochSecond(), ingestion.minPoints());
        int pageSize = Math.min(MAX_PAGE_SIZE, ingestion.maxStoriesPerDay());
        List<AlgoliaHit> hits = new ArrayList<>();
        int page = 0;
        AlgoliaSearchResponse response;
        do {
            response = search("story", filters, pageSize, page++);
            hits.addAll(response.hits());
        } while (hits.size() < ingestion.maxStoriesPerDay()
                && page < response.nbPages() && page < MAX_PAGES_PER_SLICE);
        return hits.stream().limit(ingestion.maxStoriesPerDay()).toList();
    }

    /** {@code filters} may be null (no numeric filter). Query values are always template-encoded. */
    private AlgoliaSearchResponse search(String tags, String filters, int size, int page) {
        Map<String, Object> vars = new HashMap<>(Map.of("tags", tags, "size", size, "page", page));
        Optional.ofNullable(filters).ifPresent(value -> vars.put("filters", value));
        String uri = filters == null ? SEARCH_URI : SEARCH_URI + FILTER_PARAM;
        for (int attempt = 1; ; attempt++) {
            try {
                AlgoliaSearchResponse body = restClient.get().uri(uri, vars).retrieve().body(AlgoliaSearchResponse.class);
                if (body == null) {
                    throw new HackerNewsException("Empty response body from Hacker News for tags=" + tags, null);
                }
                return body;
            } catch (RestClientException e) {
                if (attempt >= hn.maxAttempts() || !isTransient(e)) {
                    throw new HackerNewsException("Hacker News search failed for tags=" + tags, e);
                }
                log.warn("Hacker News request failed (attempt {}/{}): {}", attempt, hn.maxAttempts(), e.getMessage());
                pause(hn.retryBackoff().multipliedBy(attempt));
            }
        }
    }

    private static boolean isTransient(RestClientException e) {
        if (e instanceof ResourceAccessException) {
            return true;
        }
        if (e instanceof RestClientResponseException response) {
            HttpStatusCode status = response.getStatusCode();
            return status.is5xxServerError() || status.value() == 429;
        }
        return false;
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HackerNewsException("Interrupted while waiting to retry", e);
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
