package app.tally.meal;

import app.tally.common.ClockConfig;
import app.tally.common.NotFoundException;
import app.tally.common.PageResponse;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MealService {

    private final MealRepository repository;
    private final Clock clock;

    public MealService(MealRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<MealDto.Response> page(Pageable pageable) {
        return PageResponse.of(repository.findPageByOrderByMealDateDescIdDesc(pageable), MealDto.Response::from);
    }

    /** Totals for every meal on {@code date}; zeros when there are none. Future dates included (see N1). */
    @Transactional(readOnly = true)
    public MealDto.DailyTotals dailyTotals(LocalDate date) {
        return MealDto.DailyTotals.from(date, MealTotals.of(repository.findByMealDate(date)));
    }

    @Transactional
    public MealDto.Response create(MealDto.Request request) {
        Meal meal = new Meal(ClockConfig.now(clock));
        request.applyTo(meal);
        return MealDto.Response.from(repository.save(meal));
    }

    @Transactional
    public MealDto.Response update(long id, MealDto.Request request) {
        Meal meal = repository.findById(id).orElseThrow(() -> new NotFoundException("Meal not found"));
        request.applyTo(meal);
        return MealDto.Response.from(meal);
    }

    @Transactional
    public void delete(long id) {
        Meal meal = repository.findById(id).orElseThrow(() -> new NotFoundException("Meal not found"));
        repository.delete(meal);
    }
}
