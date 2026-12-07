package ro.marketplace.nonfunctional.stress;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stress test: more professionals than available slots claim the same lead at
 * the same instant. The atomic capacity reservation and the wallet ledger must
 * converge on exactly the configured number of winners, with no overdraft,
 * duplicate charge, or partial claim.
 */
class ConcurrentClaimStressTest extends AbstractNonFunctionalTest {

    private static final int PROFESSIONALS = 16;
    private static final int LEAD_CAPACITY = 4;
    private static final int STARTING_CREDITS = 30;

    @Test
    @DisplayName("concurrent claims reserve exactly the available slots and debit each winner once")
    void concurrentClaimsAreExactlyOnce() {
        Account client = registerClient();
        JsonNode lead = createLead(client, "instalatii");
        String leadId = lead.path("id").asText();
        int price = lead.path("leadPrice").asInt();
        assertThat(lead.path("maxPros").asInt()).isEqualTo(LEAD_CAPACITY);

        List<Account> professionals = IntStream.range(0, PROFESSIONALS)
                .mapToObj(i -> verifiedPro(STARTING_CREDITS))
                .toList();

        List<Sample> samples = runConcurrently(PROFESSIONALS, PROFESSIONALS,
                i -> claim(lead, professionals.get(i)));

        long accepted = samples.stream()
                .filter(sample -> sample.response().status() == 201)
                .count();
        long rejected = samples.stream()
                .filter(sample -> sample.response().status() == 409)
                .count();

        assertThat(samples).allSatisfy(sample ->
                assertThat(sample.response().status())
                        .as("only one winner per slot: %s", sample.response().raw())
                        .isIn(201, 409));
        assertThat(accepted).as("winners").isEqualTo(LEAD_CAPACITY);
        assertThat(rejected).as("losers").isEqualTo(PROFESSIONALS - LEAD_CAPACITY);

        JsonNode reloaded = get("/api/leads/" + leadId).body();
        assertThat(reloaded.path("claimedPros")).hasSize(LEAD_CAPACITY);

        List<Integer> balances = new ArrayList<>();
        long purchaseRows = 0;
        for (Account professional : professionals) {
            int balance = balance(professional);
            balances.add(balance);
            assertThat(balance)
                    .as("a professional is either fully debited once or not debited at all")
                    .isIn(STARTING_CREDITS, STARTING_CREDITS - price);
            purchaseRows += countWhere(transactions(professional), "type", "lead_purchase");
        }

        long winners = balances.stream()
                .filter(balance -> balance == STARTING_CREDITS - price)
                .count();
        assertThat(winners).as("debit count must match the claim count").isEqualTo(LEAD_CAPACITY);
        assertThat(purchaseRows)
                .as("the append-only ledger has one purchase row per successful claim")
                .isEqualTo(LEAD_CAPACITY);
        assertThat(balances).allSatisfy(balance -> assertThat(balance).isNotNegative());
    }

    private Account verifiedPro(int credits) {
        Account professional = registerPro();
        verifyProfessional(professional, credits);
        return professional;
    }

    private static long countWhere(JsonNode array, String field, String value) {
        long count = 0;
        for (JsonNode node : array) {
            if (value.equals(node.path(field).asText())) {
                count++;
            }
        }
        return count;
    }
}
