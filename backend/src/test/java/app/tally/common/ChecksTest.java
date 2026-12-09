package app.tally.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

class ChecksTest {

    @Test
    void pageRequestDefaultsToFirstPageOfTwenty() {
        assertThat(Checks.pageRequest(null, null)).isEqualTo(PageRequest.of(0, 20));
    }

    @Test
    void pageRequestClampsSizeToOneThroughFiveHundred() {
        assertThat(Checks.pageRequest(3, 0)).isEqualTo(PageRequest.of(3, 1));
        assertThat(Checks.pageRequest(3, -7)).isEqualTo(PageRequest.of(3, 1));
        assertThat(Checks.pageRequest(3, 500)).isEqualTo(PageRequest.of(3, 500));
        assertThat(Checks.pageRequest(3, 501)).isEqualTo(PageRequest.of(3, 500));
    }

    @Test
    void pageRequestRejectsNegativePage() {
        assertThatThrownBy(() -> Checks.pageRequest(-1, 20))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Page must be 0 or more");
    }
}
