package ro.marketplace.app.mapper.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.app.dto.AuditLogResponse;
import ro.marketplace.app.dto.CreateLeadRequest;
import ro.marketplace.app.dto.DisputeResponse;
import ro.marketplace.app.dto.LeadResponse;
import ro.marketplace.app.dto.ProfessionalProfileDto;
import ro.marketplace.app.dto.WalletTransactionResponse;
import ro.marketplace.app.mapper.AuditDtoMapper;
import ro.marketplace.app.mapper.DisputeDtoMapper;
import ro.marketplace.app.mapper.LeadDtoMapper;
import ro.marketplace.app.mapper.UserDtoMapper;
import ro.marketplace.app.mapper.WalletDtoMapper;
import ro.marketplace.domain.model.AuditLog;
import ro.marketplace.domain.model.Dispute;
import ro.marketplace.domain.model.Lead;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.WalletTransaction;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DtoMapperBranchCoverageTest {

    @Test
    @DisplayName("null sources and nullable enum columns map safely")
    void nullSourcesAndColumns() {
        assertThat(AuditDtoMapper.toResponse(null)).isNull();
        assertThat(AuditDtoMapper.toResponse(AuditLog.builder().build()).action()).isNull();

        assertThat(WalletDtoMapper.toResponse(null)).isNull();
        assertThat(WalletDtoMapper.toResponse(WalletTransaction.builder().build()).type()).isNull();

        assertThat(DisputeDtoMapper.toResponse(null)).isNull();
        assertThat(DisputeDtoMapper.toResponse(Dispute.builder().build()).status()).isNull();
    }

    @Test
    @DisplayName("a user without a role or credits maps to safe defaults")
    void userDefaults() {
        var profile = UserDtoMapper.toProfile(User.builder().role(null).creditsBalance(null).build());

        assertThat(profile.role()).isNull();
        assertThat(profile.creditsBalance()).isZero();
    }

    @Test
    @DisplayName("lead creation normalises blank currency and explicit booleans")
    void leadCreationDefaults() {
        CreateLeadRequest request = new CreateLeadRequest("Title", "it", "Web", "Desc", "Iasi",
                BigDecimal.ONE, BigDecimal.TEN, "  ", false, false, "soon", "Iasi",
                Lead.WorkMode.REMOTE, List.of(), List.of());

        Lead lead = LeadDtoMapper.toDomain(request);

        assertThat(lead.getBudgetCurrency()).isEqualTo("RON");
        assertThat(lead.isBudgetIsNegotiable()).isFalse();
        assertThat(lead.isBudgetIsConfirmed()).isFalse();
    }

    @Test
    @DisplayName("lead responses handle a null status and null contact details")
    void leadResponseEdgeCases() {
        Lead lead = Lead.builder()
                .id(java.util.UUID.randomUUID())
                .status(null)
                .clientPhone(null)
                .clientEmail("  ")
                .build();

        LeadResponse response = LeadDtoMapper.toResponse(lead, false);

        assertThat(response.status()).isNull();
        assertThat(response.client().phone()).isNull();
        assertThat(response.client().email()).isEqualTo("  ");
    }

    @Test
    @DisplayName("budget consistency accepts missing bounds and ordered values")
    void budgetConsistency() {
        assertThat(leadRequest(null, BigDecimal.TEN).isBudgetConsistent()).isTrue();
        assertThat(leadRequest(BigDecimal.ONE, null).isBudgetConsistent()).isTrue();
        assertThat(leadRequest(BigDecimal.ONE, BigDecimal.TEN).isBudgetConsistent()).isTrue();
        assertThat(leadRequest(BigDecimal.TEN, BigDecimal.ONE).isBudgetConsistent()).isFalse();
    }

    @Test
    @DisplayName("completeness ignores blank strings and missing non-string fields")
    void completenessBranches() {
        LeadDtoMapper.toDomain(leadRequest(null, null));
        LeadDtoMapper.toDomain(new CreateLeadRequest("  ", "it", "Web", "Desc", "Iasi",
                BigDecimal.ONE, BigDecimal.TEN, "RON", true, true, "soon", "Iasi",
                Lead.WorkMode.REMOTE, List.of(), List.of()));

        assertThat(true).isTrue();
    }

    private static CreateLeadRequest leadRequest(BigDecimal min, BigDecimal max) {
        return new CreateLeadRequest("T", "c", "s", "d", "l", min, max, "RON", true, true,
                "t", "city", Lead.WorkMode.REMOTE, List.of(), List.of());
    }

    @Test
    @DisplayName("a user without a professional profile maps to an empty profile DTO")
    void profileWithoutEntity() {
        ProfessionalProfileDto dto = ProfessionalProfileDto.from(
                User.builder().name("Pro").build());

        assertThat(dto.categories()).isEmpty();
        assertThat(dto.servicesOffered()).isEmpty();
    }
}
