package app.tally.meal;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MealRepository extends JpaRepository<Meal, Long> {

    List<Meal> findAllByOrderByMealDateDescIdDesc(Pageable page);

    /** One page of the list endpoint, newest first (see P1); the List query above serves the dashboard. */
    Page<Meal> findPageByOrderByMealDateDescIdDesc(Pageable page);

    List<Meal> findByMealDateBetweenOrderByMealDateDescIdDesc(LocalDate from, LocalDate to);

    List<Meal> findByMealDate(LocalDate date);
}
