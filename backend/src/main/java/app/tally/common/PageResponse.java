package app.tally.common;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * Shape of a paged list response: one page of items, newest first, and the number of rows in the whole table
 * (see P2). Shared by the meal, weigh-in and workout list endpoints (see P3).
 */
public record PageResponse<T>(List<T> items, long total) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<? super E, T> mapper) {
        return new PageResponse<T>(page.map(mapper).getContent(), page.getTotalElements());
    }
}
