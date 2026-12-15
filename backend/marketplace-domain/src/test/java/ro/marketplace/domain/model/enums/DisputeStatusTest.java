package ro.marketplace.domain.model.enums;

import ro.marketplace.domain.model.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DisputeStatusTest {

    @Test
    @DisplayName("db values round-trip and ignore case and surrounding spaces")
    void fromDbValue() {
        assertThat(DisputeStatus.IN_ANALIZA.getDbValue()).isEqualTo("in_analiza");
        assertThat(DisputeStatus.fromDbValue("in_analiza")).isEqualTo(DisputeStatus.IN_ANALIZA);
        assertThat(DisputeStatus.fromDbValue(" APROBAT ")).isEqualTo(DisputeStatus.APROBAT);
        assertThat(DisputeStatus.fromDbValue("Respins")).isEqualTo(DisputeStatus.RESPINS);
    }

    @Test
    @DisplayName("unknown values are rejected")
    void rejectsUnknownValues() {
        assertThatThrownBy(() -> DisputeStatus.fromDbValue("cancelled"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
