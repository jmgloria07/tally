package app.tally.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** Coach-bench B2: the optional fixed clock for sandbox and benchmark runs. */
class ClockConfigTest {

    private static final ZoneId MANILA = ZoneId.of("Asia/Manila");

    @Test
    void blankOrMissingUsesTheSystemClock() {
        for (String blank : new String[] {null, "", "   "}) {
            assertThat(ClockConfig.create(blank, MANILA)).isEqualTo(Clock.system(MANILA));
        }
    }

    @Test
    void aSetValueAlwaysReadsThatLocalMoment() throws InterruptedException {
        Clock clock = ClockConfig.create(" 2026-12-14T18:30 ", MANILA);

        LocalDateTime first = LocalDateTime.now(clock);
        Thread.sleep(20);

        assertThat(first).isEqualTo(LocalDateTime.of(2026, 12, 14, 18, 30));
        assertThat(LocalDateTime.now(clock)).isEqualTo(first);
        assertThat(ClockConfig.today(clock)).hasToString("2026-12-14");
        assertThat(clock.getZone()).isEqualTo(MANILA);
    }

    @Test
    void secondsAreAccepted() {
        assertThat(ClockConfig.now(ClockConfig.create("2026-12-14T18:30:15", MANILA)))
                .isEqualTo(LocalDateTime.of(2026, 12, 14, 18, 30, 15));
    }

    @Test
    void anUnparseableValueStopsStartupAndNamesTheKey() {
        for (String bad : new String[] {"tomorrow", "2026-12-14", "14/12/2026 18:30"}) {
            assertThatThrownBy(() -> ClockConfig.create(bad, MANILA))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("tally.clock.fixed")
                    .hasMessageContaining(bad);
        }
    }
}
