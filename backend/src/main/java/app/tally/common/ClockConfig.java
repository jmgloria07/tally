package app.tally.common;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * "Today" is the server's local calendar date (spec I3). Everything time-dependent takes this injectable
 * clock so tests can pin or move time.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    static final String FIXED_KEY = "tally.clock.fixed";
    private static final Logger log = LoggerFactory.getLogger(ClockConfig.class);

    @Bean
    Clock clock(@Value("${" + FIXED_KEY + ":}") String fixed) {
        Clock clock = create(fixed, ZoneId.systemDefault());
        if (fixed != null && !fixed.isBlank()) { // see B2
            log.warn("Clock fixed at {} ({}); for sandbox and benchmark runs only.", LocalDateTime.now(clock),
                    FIXED_KEY);
        }
        return clock;
    }

    /**
     * The system clock, or with {@code tally.clock.fixed} set (an ISO local date-time such as
     * {@code 2026-12-14T18:30}) a clock that always reads that moment, so every coach request in a benchmark run
     * sees the same "Now" (see coach-bench B2). It is fixed, not running on: a long run would otherwise show later
     * models a later time of day. An unparseable value stops startup.
     */
    static Clock create(String fixed, ZoneId zone) {
        String value = fixed == null ? "" : fixed.strip();
        if (value.isEmpty()) {
            return Clock.system(zone);
        }
        try {
            return Clock.fixed(LocalDateTime.parse(value).atZone(zone).toInstant(), zone);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(FIXED_KEY + " must be a local date-time such as 2026-12-14T18:30, not \""
                    + value + "\".", e);
        }
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock);
    }

    /** Current local time, truncated to seconds like every stored timestamp. */
    public static LocalDateTime now(Clock clock) {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }
}
