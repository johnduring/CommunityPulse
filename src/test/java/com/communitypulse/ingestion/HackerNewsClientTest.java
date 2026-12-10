package com.communitypulse.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.communitypulse.ingestion.AlgoliaSearchResponse.AlgoliaHit;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.RequestMatcher;
import org.springframework.web.client.RestClient;

class HackerNewsClientTest {

    private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://hn.test");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final HackerNewsProperties hnProps = new HackerNewsProperties("http://hn.test", Duration.ofSeconds(1), 3, Duration.ZERO);

    private HackerNewsClient client(int maxStoriesPerDay, int maxComments) {
        var ingestion = new IngestionProperties(7, 20, maxStoriesPerDay, maxComments, 40, 2000);
        return new HackerNewsClient(builder.build(), hnProps, ingestion);
    }

    @Test
    void queriesOneDaySlicePerDayWithDateAndPointFilters() {
        server.expect(query("tags=story", "created_at_i>=" + FROM.getEpochSecond(),
                        "created_at_i<" + FROM.plus(Duration.ofDays(1)).getEpochSecond(), "points>=20"))
                .andRespond(withJson(page(1, 1, 0)));
        server.expect(query("created_at_i>=" + FROM.plus(Duration.ofDays(1)).getEpochSecond(),
                        "created_at_i<" + FROM.plus(Duration.ofDays(2)).getEpochSecond()))
                .andRespond(withJson(page(1, 1, 100)));

        List<AlgoliaHit> stories = client(30, 10).fetchStories(FROM, FROM.plus(Duration.ofDays(2)));

        assertThat(stories).extracting(AlgoliaHit::id).containsExactly(1L, 101L);
        server.verify();
    }

    @Test
    void followsPaginationUntilDailyCapOrLastPage() {
        server.expect(query("page=0")).andRespond(withJson(page(100, 2, 0)));
        server.expect(query("page=1")).andRespond(withJson(page(20, 2, 1000)));

        List<AlgoliaHit> stories = client(150, 10).fetchStories(FROM, FROM.plus(Duration.ofDays(1)));

        assertThat(stories).hasSize(120);
        server.verify();
    }

    @Test
    void stopsAtDailyCap() {
        server.expect(query("page=0")).andRespond(withJson(page(5, 9, 0)));

        assertThat(client(5, 10).fetchStories(FROM, FROM.plus(Duration.ofDays(1)))).hasSize(5);
        server.verify();
    }

    @Test
    void retriesTransientServerErrors() {
        server.expect(method(HttpMethod.GET)).andRespond(withServerError());
        server.expect(method(HttpMethod.GET)).andRespond(withJson(page(1, 1, 0)));

        assertThat(client(30, 10).fetchStories(FROM, FROM.plus(Duration.ofDays(1)))).hasSize(1);
        server.verify();
    }

    @Test
    void givesUpAfterMaxAttempts() {
        server.expect(method(HttpMethod.GET)).andRespond(withServerError());
        server.expect(method(HttpMethod.GET)).andRespond(withServerError());
        server.expect(method(HttpMethod.GET)).andRespond(withServerError());
        HackerNewsClient client = client(30, 10);

        assertThatThrownBy(() -> client.fetchStories(FROM, FROM.plus(Duration.ofDays(1))))
                .isInstanceOf(HackerNewsException.class);
        server.verify();
    }

    @Test
    void retriesRateLimitAndIoTimeouts() {
        server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(method(HttpMethod.GET)).andRespond(request -> {
            throw new java.net.SocketTimeoutException("read timed out");
        });
        server.expect(method(HttpMethod.GET)).andRespond(withJson(page(1, 1, 0)));

        assertThat(client(30, 10).fetchStories(FROM, FROM.plus(Duration.ofDays(1)))).hasSize(1);
        server.verify();
    }

    @Test
    void doesNotRetryClientErrors() {
        server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.BAD_REQUEST));
        HackerNewsClient client = client(30, 10);

        assertThatThrownBy(() -> client.fetchStories(FROM, FROM.plus(Duration.ofDays(1))))
                .isInstanceOf(HackerNewsException.class);
        server.verify();
    }

    @Test
    void keepsOnlyTopLevelCommentsUpToLimit() {
        String json = """
                {"nbPages":1,"hits":[
                  {"objectID":"11","parent_id":10,"story_id":10,"created_at_i":1,"comment_text":"a"},
                  {"objectID":"12","parent_id":11,"story_id":10,"created_at_i":1,"comment_text":"nested"},
                  {"objectID":"13","parent_id":10,"story_id":10,"created_at_i":1,"comment_text":"b"},
                  {"objectID":"14","parent_id":10,"story_id":10,"created_at_i":1,"comment_text":"c"}]}""";
        server.expect(query("tags=comment,story_10")).andRespond(withJson(json));

        List<AlgoliaHit> comments = client(30, 2).fetchTopLevelComments(10);

        assertThat(comments).extracting(AlgoliaHit::id).containsExactly(11L, 13L);
    }

    private static RequestMatcher query(String... fragments) {
        return request -> {
            String query = request.getURI().getQuery();
            for (String fragment : fragments) {
                assertThat(query).contains(fragment);
            }
        };
    }

    private static org.springframework.test.web.client.ResponseCreator withJson(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private static String page(int hitCount, int nbPages, long idOffset) {
        String hits = IntStream.rangeClosed(1, hitCount)
                .mapToObj(i -> """
                        {"objectID":"%d","title":"Story %d","points":50,"created_at_i":1,"author":"a"}"""
                        .formatted(idOffset + i, i))
                .collect(Collectors.joining(","));
        return "{\"nbPages\":%d,\"hits\":[%s]}".formatted(nbPages, hits);
    }
}
