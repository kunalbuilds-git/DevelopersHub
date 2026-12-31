package com.developershub.backend.controller;

import com.developershub.backend.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The public listing is ordered by deadline, soonest first, with
 * opportunities that have no deadline at the end.
 *
 * <p>Every fixture uses a deadline relative to today, so the suite keeps
 * passing as the calendar moves on.
 */
class OpportunitySortingTests extends IntegrationTestBase {

    private String admin;

    @BeforeEach
    void seedOpportunities() {
        admin = adminToken("admin@test.dev");

        // Created out of order on purpose, so a correct sort cannot pass by
        // accident.
        createOpportunity(admin, opportunityBody("No Deadline", "PROGRAM", null, "shared"));
        createOpportunity(admin, opportunityBody("Latest", "HACKATHON", deadlineInDays(90), "shared"));
        createOpportunity(admin, opportunityBody("Soonest", "HACKATHON", deadlineInDays(2), "shared"));
        createOpportunity(admin, opportunityBody("Middle", "INTERNSHIP", deadlineInDays(30), "shared"));
        createOpportunity(admin, opportunityBody("Also No Deadline", "EVENT", null, "shared"));
    }

    @SuppressWarnings("unchecked")
    private ResponseEntity<Map<String, Object>> page(String query) {
        return rest.exchange(
                "/api/opportunities" + (query == null ? "" : query),
                HttpMethod.GET,
                new HttpEntity<>(headers(null)),
                (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> list(String query) {
        return content(page(query));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> content(ResponseEntity<Map<String, Object>> response) {
        return (List<Map<String, Object>>) response.getBody().get("content");
    }

    private List<String> titles(List<Map<String, Object>> rows) {
        List<String> titles = new ArrayList<>();
        rows.forEach(row -> titles.add((String) row.get("title")));
        return titles;
    }

    @Test
    void plainListIsSortedByDeadlineSoonestFirstWithNoDeadlineLast() {
        assertEquals(
                List.of("Soonest", "Middle", "Latest", "No Deadline", "Also No Deadline"),
                titles(list(null)));
    }

    @Test
    void filteredListKeepsTheDeadlineOrder() {
        // A type filter must narrow the list without disturbing the order.
        assertEquals(List.of("Soonest", "Latest"), titles(list("?type=HACKATHON")));

        // A tag filter, applied across types, does the same.
        assertEquals(
                List.of("Soonest", "Middle", "Latest", "No Deadline", "Also No Deadline"),
                titles(list("?tag=shared")));

        // A keyword filter too.
        assertEquals(List.of("Middle"), titles(list("?keyword=Middle")));
    }

    @Test
    void orderIsPreservedAcrossPageBoundaries() {
        List<String> firstPage = titles(list("?size=2"));
        List<String> secondPage = titles(list("?size=2&page=1"));
        List<String> thirdPage = titles(list("?size=2&page=2"));

        assertEquals(List.of("Soonest", "Middle"), firstPage);
        assertEquals(List.of("Latest", "No Deadline"), secondPage);
        assertEquals(List.of("Also No Deadline"), thirdPage);

        // Read together, the pages must form one continuous ordered list with
        // nothing repeated and nothing skipped.
        List<String> together = new ArrayList<>();
        together.addAll(firstPage);
        together.addAll(secondPage);
        together.addAll(thirdPage);
        assertEquals(
                List.of("Soonest", "Middle", "Latest", "No Deadline", "Also No Deadline"),
                together);
        assertEquals(5, together.stream().distinct().count(), "no opportunity may appear twice");
    }

    @Test
    void opportunitiesWithTheSameDeadlineKeepTheirOrderAcrossAPageBoundary() {
        // Two listings that close on the same day have no deadline order
        // between them, so the id tie-breaker decides. They are given their own
        // tag so the seeded listings stay out of the way.
        String deadline = deadlineInDays(45);
        createOpportunity(admin, opportunityBody("Equal One", "HACKATHON", deadline, "equal-deadline"));
        createOpportunity(admin, opportunityBody("Equal Two", "HACKATHON", deadline, "equal-deadline"));

        ResponseEntity<Map<String, Object>> firstPage = page("?tag=equal-deadline&size=1");
        ResponseEntity<Map<String, Object>> secondPage = page("?tag=equal-deadline&size=1&page=1");

        assertEquals(2, ((Number) firstPage.getBody().get("totalElements")).intValue());
        assertEquals(2, ((Number) firstPage.getBody().get("totalPages")).intValue());

        List<String> first = titles(content(firstPage));
        List<String> second = titles(content(secondPage));
        assertEquals(1, first.size());
        assertEquals(1, second.size());

        // Read together, the pages must form one continuous ordered list with
        // nothing repeated and nothing skipped.
        List<String> together = new ArrayList<>();
        together.addAll(first);
        together.addAll(second);
        assertEquals(2, together.size());
        assertEquals(2, together.stream().distinct().count(), "no opportunity may appear twice");
        assertEquals(List.of("Equal One", "Equal Two"), together,
                "the id tie-breaker must keep the order stable");
    }

    @Test
    void expiredItemsStillSortIntoTheirDeadlinePosition() {
        // An expired opportunity is hidden by default, but when the caller asks
        // for it the order must still be by deadline, not by age.
        createOpportunity(admin, opportunityBody("Already Closed", "HACKATHON", deadlineInDays(-5), "shared"));

        assertEquals(
                List.of("Soonest", "Middle", "Latest", "No Deadline", "Also No Deadline"),
                titles(list(null)),
                "the expired one stays hidden by default");

        assertEquals(
                List.of("Already Closed", "Soonest", "Middle", "Latest", "No Deadline", "Also No Deadline"),
                titles(list("?includeExpired=true")),
                "with includeExpired the expired one keeps its deadline position");
    }

    @Test
    void theSavedListAgreesWithThePublicList() {
        // The saved list is a separate query, and it was already ordered by
        // deadline. The public list must agree with it.
        String token = register("reader@test.dev");
        List<Map<String, Object>> rows = list(null);
        Long soonestId = ((Number) rows.get(0).get("id")).longValue();

        rest.exchange("/api/bookmarks/" + soonestId, HttpMethod.POST,
                new HttpEntity<>(headers(token)), Void.class);

        ResponseEntity<List<Map<String, Object>>> saved = rest.exchange(
                "/api/bookmarks", HttpMethod.GET, new HttpEntity<>(headers(token)),
                (Class<List<Map<String, Object>>>) (Class<?>) List.class);

        List<Map<String, Object>> savedRows = saved.getBody();
        assertEquals(1, savedRows.size());
        assertEquals("Soonest", savedRows.get(0).get("title"));
        assertEquals(soonestId, ((Number) savedRows.get(0).get("opportunityId")).longValue());
    }
}
