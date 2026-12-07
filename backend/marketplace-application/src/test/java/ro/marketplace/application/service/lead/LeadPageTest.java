package ro.marketplace.application.service.lead;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.application.service.LeadPage;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LeadPageTest {

    @Test
    @DisplayName("computes total pages for a non-empty page")
    void totalPages() {
        LeadPage page = new LeadPage(List.of(), 21, 0, 10);

        assertThat(page.totalPages()).isEqualTo(3);
    }

    @Test
    @DisplayName("a non-positive size or an empty total yields zero pages")
    void noPagesForInvalidInputs() {
        assertThat(new LeadPage(List.of(), 10, 0, 0).totalPages()).isZero();
        assertThat(new LeadPage(List.of(), 0, 0, 10).totalPages()).isZero();
    }

    @Test
    @DisplayName("an overflow of the page count is capped at the integer maximum")
    void totalPagesOverflowIsCapped() {
        LeadPage page = new LeadPage(List.of(), Long.MAX_VALUE, 0, 1);

        assertThat(page.totalPages()).isEqualTo(Integer.MAX_VALUE);
    }
}
