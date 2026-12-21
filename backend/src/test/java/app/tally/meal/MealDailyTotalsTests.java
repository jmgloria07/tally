package app.tally.meal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.tally.IntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** {@code GET /api/meals/daily-totals} (spec N1, N2). Today is 2026-11-20 ({@code MutableClock.DEFAULT_NOW}). */
class MealDailyTotalsTests extends IntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Cookie cookie;

    @BeforeEach
    void signInFirst() throws Exception {
        cookie = signIn();
    }

    @Test
    void sumsOnlyTheRequestedDay() throws Exception {
        meal("2026-11-16", 900, 50, 100, 30);
        meal("2026-11-17", 420, 32, 55, 9.5);
        meal("2026-11-17", 610, 41.2, 70, 18);
        meal("2026-11-17", 150, 0, 38, 0.4);
        meal("2026-11-18", 1200, 90, 120, 40);

        mvc.perform(get("/api/meals/daily-totals").param("date", "2026-11-17").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-11-17"))
                .andExpect(jsonPath("$.calories").value(1180.0))
                .andExpect(jsonPath("$.proteinG").value(73.2))
                .andExpect(jsonPath("$.carbsG").value(163.0))
                .andExpect(jsonPath("$.fatG").value(27.9));
    }

    @Test
    void dayWithoutMealsIsZero() throws Exception {
        meal("2026-11-17", 420, 32, 55, 9.5);

        mvc.perform(get("/api/meals/daily-totals").param("date", "2026-11-19").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-11-19"))
                .andExpect(jsonPath("$.calories").value(0.0))
                .andExpect(jsonPath("$.proteinG").value(0.0))
                .andExpect(jsonPath("$.carbsG").value(0.0))
                .andExpect(jsonPath("$.fatG").value(0.0));
    }

    @Test
    void roundsEachSumToOneDecimal() throws Exception {
        meal("2026-11-17", 100.04, 10.04, 0, 0);
        meal("2026-11-17", 100.04, 10.04, 0, 0);

        mvc.perform(get("/api/meals/daily-totals").param("date", "2026-11-17").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calories").value(200.1))
                .andExpect(jsonPath("$.proteinG").value(20.1));
    }

    @Test
    void futureDateCountsItsMeals() throws Exception {
        meal("2026-11-25", 700, 40, 80, 20);

        mvc.perform(get("/api/meals/daily-totals").param("date", "2026-11-25").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calories").value(700.0));
    }

    @Test
    void agreesWithTheDashboardForToday() throws Exception {
        meal("2026-11-20", 333.33, 25.55, 40.05, 11.15);
        meal("2026-11-20", 333.33, 25.55, 40.05, 11.15);
        meal("2026-11-20", 333.33, 25.55, 40.05, 11.15);

        JsonNode dashboard = json(get("/api/dashboard")).get("todayTotals");
        JsonNode day = json(get("/api/meals/daily-totals").param("date", "2026-11-20"));
        for (String field : List.of("calories", "proteinG", "carbsG", "fatG")) {
            assertThat(day.get(field).asDouble()).as(field).isEqualTo(dashboard.get(field).asDouble());
        }
        assertThat(day.get("calories").asDouble()).isEqualTo(1000.0);
    }

    @Test
    void missingDateIsRejected() throws Exception {
        mvc.perform(get("/api/meals/daily-totals").cookie(cookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Date is required"));
        mvc.perform(get("/api/meals/daily-totals").param("date", " ").cookie(cookie))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Date is required"));
    }

    @Test
    void invalidDateIsRejected() throws Exception {
        for (String bad : List.of("2026-13-40", "17/11/2026", "yesterday")) {
            mvc.perform(get("/api/meals/daily-totals").param("date", bad).cookie(cookie))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("Date must be a valid date (YYYY-MM-DD)"));
        }
    }

    @Test
    void requiresSignIn() throws Exception {
        mvc.perform(get("/api/meals/daily-totals").param("date", "2026-11-20"))
                .andExpect(status().isUnauthorized());
    }

    private void meal(String date, double calories, double protein, double carbs, double fat) throws Exception {
        String body = "{\"mealDate\":\"%s\",\"food\":\"Test meal\",\"calories\":%s,\"proteinG\":%s,\"carbsG\":%s,\"fatG\":%s}"
                .formatted(date, calories, protein, carbs, fat);
        mvc.perform(post("/api/meals").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private JsonNode json(MockHttpServletRequestBuilder request) throws Exception {
        String body = mvc.perform(request.cookie(cookie)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JSON.readTree(body);
    }
}
