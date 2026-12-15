package ro.marketplace.domain.model.enums;

import ro.marketplace.domain.model.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeadStatusTest {

    @Test
    @DisplayName("db values round-trip and ignore case and surrounding spaces")
    void fromDbValue() {
        assertThat(LeadStatus.VALIDAT.getDbValue()).isEqualTo("validat");
        assertThat(LeadStatus.fromDbValue("validat")).isEqualTo(LeadStatus.VALIDAT);
        assertThat(LeadStatus.fromDbValue(" IN_ASTEPTARE ")).isEqualTo(LeadStatus.IN_ASTEPTARE);
        assertThat(LeadStatus.fromDbValue("Atribuit")).isEqualTo(LeadStatus.ATRIBUIT);
        assertThat(LeadStatus.fromDbValue("finalizat")).isEqualTo(LeadStatus.FINALIZAT);
        assertThat(LeadStatus.fromDbValue("disputat")).isEqualTo(LeadStatus.DISPUTAT);
    }

    @Test
    @DisplayName("unknown values are rejected")
    void rejectsUnknownValues() {
        assertThatThrownBy(() -> LeadStatus.fromDbValue("cancelled"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LeadStatus.fromDbValue(null))
                .isInstanceOf(NullPointerException.class);
    }
}
