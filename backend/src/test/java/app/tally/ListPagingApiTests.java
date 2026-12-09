package app.tally;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The paging contract (spec P1, P2), run against all three list endpoints so the cases are written once.
 * The size clamp's upper bound is covered by {@code ChecksTest}: proving it here would need 500+ rows.
 */
class ListPagingApiTests extends IntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    enum Endpoint {
        MEALS("/api/meals", "{\"mealDate\": \"%s\", \"food\": \"Oats\", \"calories\": 400}"),
        WEIGH_INS("/api/weigh-ins", "{\"weighDate\": \"%s\", \"weightKg\": 72.4}"),
        WORKOUTS("/api/workouts",
                "{\"workoutDate\": \"%s\", \"exercises\": [{\"name\": \"Squat\", \"sets\": [{\"reps\": 5}]}]}");

        final String path;
        final String bodyTemplate;

        Endpoint(String path, String bodyTemplate) {
            this.path = path;
            this.bodyTemplate = bodyTemplate;
        }
    }

    private record Row(long id, String date) {
    }

    private Cookie cookie;

    @BeforeEach
    void signInFirst() throws Exception {
        cookie = signIn();
    }

    @ParameterizedTest
    @EnumSource(Endpoint.class)
    void noParametersGiveTheFirstTwentyAndTheTotal(Endpoint endpoint) throws Exception {
        for (int i = 0; i < 21; i++) {
            create(endpoint, "2026-11-20");
        }

        JsonNode page = list(get(endpoint.path));

        assertThat(page.propertyNames()).containsExactlyInAnyOrder("items", "total");
        assertThat(page.get("items")).hasSize(20);
        assertThat(page.get("total").asLong()).isEqualTo(21);
    }

    @ParameterizedTest
    @EnumSource(Endpoint.class)
    void pagesJoinUpToNewestFirstWithIdBreakingTies(Endpoint endpoint) throws Exception {
        List<Row> rows = new ArrayList<>();
        for (String date : List.of("2026-11-18", "2026-11-20", "2026-11-19", "2026-11-20", "2026-11-18")) {
            rows.add(new Row(create(endpoint, date), date));
        }
        List<Long> expected = rows.stream()
                .sorted(Comparator.comparing(Row::date).thenComparing(Row::id).reversed())
                .map(Row::id)
                .toList();

        List<Long> paged = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode body = list(get(endpoint.path).param("page", "" + page).param("size", "2"));
            assertThat(body.get("total").asLong()).isEqualTo(5);
            body.get("items").forEach(item -> paged.add(item.get("id").asLong()));
        }

        assertThat(paged).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(Endpoint.class)
    void aPagePastTheEndIsEmptyButKeepsTheTotal(Endpoint endpoint) throws Exception {
        for (int i = 0; i < 3; i++) {
            create(endpoint, "2026-11-20");
        }

        JsonNode page = list(get(endpoint.path).param("page", "5").param("size", "2"));

        assertThat(page.get("items")).isEmpty();
        assertThat(page.get("total").asLong()).isEqualTo(3);
    }

    @ParameterizedTest
    @EnumSource(Endpoint.class)
    void anEmptyTableHasNoItemsAndTotalZero(Endpoint endpoint) throws Exception {
        JsonNode page = list(get(endpoint.path));

        assertThat(page.get("items")).isEmpty();
        assertThat(page.get("total").asLong()).isZero();
    }

    @ParameterizedTest
    @EnumSource(Endpoint.class)
    void sizeZeroIsClampedToOneAndOldLimitIsIgnored(Endpoint endpoint) throws Exception {
        for (int i = 0; i < 3; i++) {
            create(endpoint, "2026-11-20");
        }

        assertThat(list(get(endpoint.path).param("size", "0")).get("items")).hasSize(1);
        assertThat(list(get(endpoint.path).param("limit", "1")).get("items")).hasSize(3);
    }

    @ParameterizedTest
    @EnumSource(Endpoint.class)
    void aNegativeOrNonNumericPageIsRejected(Endpoint endpoint) throws Exception {
        mvc.perform(get(endpoint.path).param("page", "-1").cookie(cookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Page must be 0 or more"));
        mvc.perform(get(endpoint.path).param("page", "abc").cookie(cookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid value for page"));
    }

    private long create(Endpoint endpoint, String date) throws Exception {
        String body = mvc.perform(post(endpoint.path).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content(endpoint.bodyTemplate.formatted(date)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).get("id").asLong();
    }

    private JsonNode list(MockHttpServletRequestBuilder request) throws Exception {
        String body = mvc.perform(request.cookie(cookie))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body);
    }
}
