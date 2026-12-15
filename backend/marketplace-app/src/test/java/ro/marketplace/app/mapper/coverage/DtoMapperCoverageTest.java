package ro.marketplace.app.mapper.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.app.dto.CreateCustomerRequest;
import ro.marketplace.app.dto.CreateLeadRequest;
import ro.marketplace.app.dto.CreditBundleResponse;
import ro.marketplace.app.dto.LeadResponse;
import ro.marketplace.app.dto.RaiseDisputeRequest;
import ro.marketplace.app.dto.UpdateCustomerRequest;
import ro.marketplace.app.mapper.CustomerDtoMapper;
import ro.marketplace.app.mapper.LeadDtoMapper;
import ro.marketplace.domain.model.CreditBundle;
import ro.marketplace.domain.model.Customer;
import ro.marketplace.domain.model.Lead;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DtoMapperCoverageTest {

    private static CreateLeadRequest request(String title, String categoryId, String subcategory,
                                             String description, String location, BigDecimal min,
                                             BigDecimal max, String timeline,
                                             Lead.WorkMode workMode, String city) {
        return new CreateLeadRequest(title, categoryId, subcategory, description, location,
                min, max, "RON", true, true, timeline, city, workMode,
                List.of("Payments"), List.of("Branding"));
    }

    @Test
    @DisplayName("customer mappings tolerate nulls and copy every field")
    void customerMapping() {
        assertThat(CustomerDtoMapper.toDomain((CreateCustomerRequest) null)).isNull();
        assertThat(CustomerDtoMapper.toDomain((UpdateCustomerRequest) null)).isNull();
        assertThat(CustomerDtoMapper.toResponse(null)).isNull();

        Customer created = CustomerDtoMapper.toDomain(
                new CreateCustomerRequest("Ana", "ana@example.com", "0711"));
        assertThat(created.getName()).isEqualTo("Ana");
        assertThat(created.getPhone()).isEqualTo("0711");

        Customer updated = CustomerDtoMapper.toDomain(
                new UpdateCustomerRequest("Ana", "ana@example.com", "0711", 7L));
        assertThat(updated.getVersion()).isEqualTo(7L);

        CustomerResponseAssertions.assertMapped(created);
    }

    @Test
    @DisplayName("lead creation maps defaults and scores completeness")
    void leadCreationDefaults() {
        assertThat(LeadDtoMapper.toDomain(null)).isNull();

        CreateLeadRequest request = new CreateLeadRequest("Website", "it", "Web", "Desc", "Iasi",
                null, null, null, null, null, "Timeline", "Iasi", Lead.WorkMode.REMOTE,
                null, null);
        Lead lead = LeadDtoMapper.toDomain(request);

        assertThat(lead.getBudgetCurrency()).isEqualTo("RON");
        assertThat(lead.isBudgetIsNegotiable()).isTrue();
        assertThat(lead.isBudgetIsConfirmed()).isTrue();
        assertThat(lead.getRequiredCapabilities()).isEmpty();
        assertThat(lead.getPreferredCapabilities()).isEmpty();
    }

    @Test
    @DisplayName("completeness drives the coherence label across all bands")
    void coherenceBands() {
        Lead complete = LeadDtoMapper.toDomain(request("T", "c", "s", "d", "l",
                BigDecimal.ONE, BigDecimal.TEN, "t", Lead.WorkMode.REMOTE, "city"));
        assertThat(complete.getPassportCoherenceStatus()).isEqualTo("Complet");

        Lead partial = LeadDtoMapper.toDomain(request("T", "c", "s", "d", "l",
                null, null, null, Lead.WorkMode.REMOTE, null));
        assertThat(partial.getPassportCoherenceStatus()).isEqualTo("Parțial");

        Lead incomplete = LeadDtoMapper.toDomain(request("T", "c", null, null, null,
                null, null, null, null, null));
        assertThat(incomplete.getPassportCoherenceStatus()).isEqualTo("Incomplet");
    }

    @Test
    @DisplayName("lead responses include match explanations and parsed lists")
    void leadResponseWithMatch() {
        Lead lead = Lead.builder()
                .id(UUID.randomUUID())
                .clientId(UUID.randomUUID())
                .status(ro.marketplace.domain.model.LeadStatus.VALIDAT)
                .passportRequiredDeliverables("a; b; ;c")
                .passportClarificationsRemaining("  ")
                .matchOverallScore(80)
                .matchDeterministicFit(true)
                .matchReasons("reason one;reason two")
                .matchSemanticKeywords("keyword")
                .matchDistanceKm(BigDecimal.ONE)
                .matchExpectedResponseTime("2h")
                .build();

        LeadResponse response = LeadDtoMapper.toResponse(lead, false);

        assertThat(response.matchExplanation()).isNotNull();
        assertThat(response.matchExplanation().reasons()).containsExactly("reason one", "reason two");
        assertThat(response.matchExplanation().semanticKeywords()).containsExactly("keyword");
        assertThat(response.leadPassport().requiredDeliverables()).containsExactly("a", "b", "c");
        assertThat(response.leadPassport().clarificationsRemaining()).isEmpty();
    }

    @Test
    @DisplayName("lead response masks contact details in every edge case")
    void contactMasking() {
        assertThat(LeadDtoMapper.toResponse(null)).isNull();

        Lead shortPhone = Lead.builder()
                .id(UUID.randomUUID())
                .clientPhone("12")
                .clientEmail("no-at-sign")
                .build();
        assertThat(LeadDtoMapper.toResponse(shortPhone).client().phone()).isEqualTo("••••");
        assertThat(LeadDtoMapper.toResponse(shortPhone).client().email()).isEqualTo("•••••");

        Lead blank = Lead.builder().id(UUID.randomUUID()).clientPhone(" ").clientEmail(null).build();
        assertThat(LeadDtoMapper.toResponse(blank).client().phone()).isEqualTo(" ");
        assertThat(LeadDtoMapper.toResponse(blank).client().email()).isNull();

        Lead full = Lead.builder()
                .id(UUID.randomUUID())
                .clientPhone("+40712345678")
                .clientEmail("ana@example.com")
                .build();
        assertThat(LeadDtoMapper.toResponse(full, true).client().phone()).isEqualTo("+40712345678");
        assertThat(LeadDtoMapper.toResponse(full, true).client().email()).isEqualTo("ana@example.com");
    }

    @Test
    @DisplayName("credit bundles and simple records are constructed")
    void simpleRecords() {
        CreditBundle bundle = new CreditBundle("starter", "Starter", "tag", 10, 2, 1_000, "RON", true);
        CreditBundleResponse response = CreditBundleResponse.from(bundle);

        assertThat(response.totalCredits()).isEqualTo(12);
        assertThat(response.amountMinor()).isEqualTo(1_000);

        RaiseDisputeRequest dispute = new RaiseDisputeRequest(UUID.randomUUID(), "title", "reason",
                "details", 5);
        assertThat(dispute.creditsRequested()).isEqualTo(5);

        LeadResponse.MatchExplanationDto match = new LeadResponse.MatchExplanationDto(
                1, true, List.of(), List.of(), null, null);
        assertThat(match.overallScore()).isEqualTo(1);
    }

    private static final class CustomerResponseAssertions {
        private static void assertMapped(Customer customer) {
            assertThat(CustomerDtoMapper.toResponse(customer).name()).isEqualTo("Ana");
        }
    }
}
