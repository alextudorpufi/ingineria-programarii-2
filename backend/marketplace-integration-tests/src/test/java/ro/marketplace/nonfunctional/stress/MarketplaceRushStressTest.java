package ro.marketplace.nonfunctional.stress;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.nonfunctional.support.AbstractNonFunctionalTest;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stress tests with a crowd: hundreds of professionals race for a limited pool
 * of leads. Money and capacity invariants must hold regardless of interleaving.
 */
class MarketplaceRushStressTest extends AbstractNonFunctionalTest {

    private static final int PROS = Integer.getInteger("nft.rush.pros", 300);
    private static final int LEADS = 25;
    private static final int CAPACITY = 4;
    private static final int START_CREDITS = 30;
    private static final int PARALLELISM = 64;

    @Test
    @DisplayName("hundreds of pros racing across many leads never overfill a lead or break the ledger")
    void leadRush() {
        Account client = registerClient();
        List<JsonNode> leads = new ArrayList<>();
        for (int i = 0; i < LEADS; i++) {
            leads.add(createLead(client, "instalatii"));
        }
        int price = leads.get(0).path("leadPrice").asInt();
        List<Account> pros = verifiedProfessionals(PROS, START_CREDITS, PARALLELISM);

        // Each pro tries 3 random leads, so contention is spread unevenly.
        int attempts = PROS * 3;
        List<Sample> samples = runConcurrently(attempts, PARALLELISM, i -> {
            Account pro = pros.get(i % PROS);
            JsonNode lead = leads.get(ThreadLocalRandom.current().nextInt(LEADS));
            return claim(lead, pro);
        });

        long accepted = countStatus(samples, 201);
        long conflicts = countStatus(samples, 409);
        long serverErrors = countServerErrors(samples);
        assertThat(serverErrors).as("5xx during the rush").isZero();
        assertThat(accepted + conflicts).as("every attempt is accepted or a clean conflict")
                .isEqualTo(attempts);

        long overfilled = 0;
        long totalClaims = 0;
        for (JsonNode lead : leads) {
            int claims = get("/api/leads/" + lead.path("id").asText()).body().path("claimedPros").size();
            totalClaims += claims;
            if (claims > CAPACITY) {
                overfilled++;
            }
        }
        assertThat(overfilled).as("leads above capacity").isZero();
        assertThat(totalClaims).as("claims visible on leads match accepted responses").isEqualTo(accepted);

        long ledgerPurchases = 0;
        long moneyMismatches = 0;
        for (Account pro : pros) {
            long purchases = countType(transactions(pro), "lead_purchase");
            ledgerPurchases += purchases;
            if (balance(pro) != START_CREDITS - purchases * price) {
                moneyMismatches++;
            }
        }
        assertThat(moneyMismatches).as("balances not explained by the ledger").isZero();
        assertThat(ledgerPurchases).as("one ledger row per accepted claim").isEqualTo(accepted);

        record("stress", "lead rush", "professionals", PROS, "users", "", true, attempts + " claim attempts");
        record("stress", "lead rush", "accepted_claims", accepted, "claims", "", true, "<= " + LEADS * CAPACITY + " slots");
        record("stress", "lead rush", "overfilled_leads", overfilled, "leads", 0, overfilled == 0, "capacity " + CAPACITY);
        record("stress", "lead rush", "server_errors", serverErrors, "responses", 0, serverErrors == 0, "5xx");
        record("stress", "lead rush", "balance_vs_ledger_mismatches", moneyMismatches, "users", 0,
                moneyMismatches == 0, "balance = start - purchases * price");
        record("stress", "lead rush", "ledger_purchase_rows", ledgerPurchases, "rows", accepted,
                ledgerPurchases == accepted, "append-only ledger");
    }

    @Test
    @DisplayName("a double-click storm from one pro charges exactly once")
    void doubleClickStorm() {
        Account client = registerClient();
        JsonNode lead = createLead(client, "instalatii");
        int price = lead.path("leadPrice").asInt();
        Account pro = verifiedProfessionals(1, START_CREDITS, 1).get(0);

        List<Sample> samples = runConcurrently(40, 40, i -> claim(lead, pro));

        long accepted = countStatus(samples, 201);
        assertThat(countServerErrors(samples)).isZero();
        assertThat(accepted).as("a pro can only claim a lead once").isEqualTo(1);
        assertThat(balance(pro)).isEqualTo(START_CREDITS - price);
        long purchases = countType(transactions(pro), "lead_purchase");
        assertThat(purchases).isEqualTo(1);

        record("stress", "double-click storm", "duplicate_attempts", 40, "requests", "", true, "same pro, same lead");
        record("stress", "double-click storm", "accepted_claims", accepted, "claims", 1, accepted == 1, "charged once");
        record("stress", "double-click storm", "ledger_purchase_rows", purchases, "rows", 1, purchases == 1, "no double charge");
    }

    @Test
    @DisplayName("pros with too little credit are refused cleanly under contention")
    void underfundedProsNeverGoNegative() {
        Account client = registerClient();
        JsonNode lead = createLead(client, "instalatii");
        List<Account> brokePros = verifiedProfessionals(60, 1, PARALLELISM);

        List<Sample> samples = runConcurrently(brokePros.size(), PARALLELISM, i -> claim(lead, brokePros.get(i)));

        assertThat(countServerErrors(samples)).isZero();
        assertThat(countStatus(samples, 201)).as("no claim without credit").isZero();
        long negative = brokePros.stream().filter(p -> balance(p) != 1).count();
        assertThat(negative).isZero();

        record("stress", "insufficient credits", "attempts", brokePros.size(), "claims", "", true, "balance 1, price above");
        record("stress", "insufficient credits", "accepted_claims", countStatus(samples, 201), "claims", 0, true, "all refused");
        record("stress", "insufficient credits", "balance_changes", negative, "users", 0, negative == 0, "no overdraft");
    }
}
