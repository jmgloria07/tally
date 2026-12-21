package app.tally.meal;

import app.tally.common.Checks;
import app.tally.common.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/meals")
public class MealController {

    private final MealService mealService;

    public MealController(MealService mealService) {
        this.mealService = mealService;
    }

    /** One page, newest first, with the total (see P1, P2). */
    @GetMapping
    public PageResponse<MealDto.Response> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return mealService.page(Checks.pageRequest(page, size));
    }

    /**
     * One day's totals (see N1). {@code date} is optional to Spring so that a missing value reaches
     * {@code Checks.date} and comes back as a 400 "Date is required", not an unmapped exception.
     */
    @GetMapping("/daily-totals")
    public MealDto.DailyTotals dailyTotals(@RequestParam(required = false) String date) {
        return mealService.dailyTotals(Checks.date(date, "Date"));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MealDto.Response> create(@RequestBody MealDto.Request request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(mealService.create(request));
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public MealDto.Response update(@PathVariable long id, @RequestBody MealDto.Request request) {
        return mealService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        mealService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
