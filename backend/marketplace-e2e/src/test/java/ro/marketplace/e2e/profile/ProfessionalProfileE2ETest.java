package ro.marketplace.e2e.profile;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.e2e.support.AbstractE2ETest;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProfessionalProfileE2ETest extends AbstractE2ETest {

    @Test
    @DisplayName("a new professional starts with a draft profile and can publish it")
    void draftBecomesComplete() {
        Account pro = registerPro();

        JsonNode draft = get("/api/professional-profile/me", pro.token()).body();
        assertThat(draft.path("name").asText()).isEqualTo("E2E pro");
        assertThat(draft.path("onboardingStatus").asText()).isEqualTo("DRAFT");
        assertThat(draft.path("acceptingLeads").asBoolean()).isFalse();
        assertThat(draft.path("version").asLong()).isZero();
        assertThat(draft.path("categories")).isEmpty();

        ApiResponse updated = put("/api/professional-profile/me", pro.token(), completeProfile(0));
        assertThat(updated.status()).isEqualTo(200);
        JsonNode body = updated.body();
        assertThat(body.path("name").asText()).isEqualTo("Pro Updated");
        assertThat(body.path("companyName").asText()).isEqualTo("Updated Co");
        assertThat(body.path("onboardingStatus").asText()).isEqualTo("COMPLETE");
        assertThat(body.path("acceptingLeads").asBoolean()).isTrue();
        assertThat(body.path("version").asLong()).isEqualTo(1);
        assertThat(body.path("categories").get(0).asText()).isEqualTo("it-software");
        assertThat(body.path("coverageAreas").get(0).asText()).isEqualTo("RO-IS");

        JsonNode reloaded = get("/api/professional-profile/me", pro.token()).body();
        assertThat(reloaded.path("title").asText()).isEqualTo("Developer");
        assertThat(reloaded.path("yearsExperience").asInt()).isEqualTo(5);
        assertThat(get("/api/auth/me", pro.token()).body().path("name").asText())
                .isEqualTo("Pro Updated");
    }

    @Test
    @DisplayName("profile edits are protected by optimistic locking")
    void staleProfileUpdateIsRejected() {
        Account pro = registerPro();
        assertThat(put("/api/professional-profile/me", pro.token(), completeProfile(0)).status())
                .isEqualTo(200);

        assertProblem(put("/api/professional-profile/me", pro.token(), completeProfile(0)),
                409, "conflict");
    }

    @Test
    @DisplayName("profile validation rejects unknown counties, incomplete drafts, and missing versions")
    void profileValidation() {
        Account pro = registerPro();

        Map<String, Object> unknownCounty = completeProfile(0);
        unknownCounty.put("coverageAreas", List.of("RO-NOWHERE"));
        assertProblem(put("/api/professional-profile/me", pro.token(), unknownCounty),
                422, "validation");

        Map<String, Object> draftAcceptingLeads = completeProfile(0);
        draftAcceptingLeads.put("onboardingStatus", "DRAFT");
        assertProblem(put("/api/professional-profile/me", pro.token(), draftAcceptingLeads),
                422, "validation");

        Map<String, Object> noVersion = completeProfile(0);
        noVersion.remove("version");
        assertProblem(put("/api/professional-profile/me", pro.token(), noVersion),
                400, "validation");

        Map<String, Object> noModes = completeProfile(0);
        noModes.put("supportsOnsite", false);
        noModes.put("supportsRemote", false);
        assertProblem(put("/api/professional-profile/me", pro.token(), noModes),
                422, "validation");
    }

    @Test
    @DisplayName("client accounts cannot use the professional profile endpoints")
    void clientsCannotEditProfessionalProfiles() {
        Account client = registerClient();

        assertProblem(get("/api/professional-profile/me", client.token()), 403, "forbidden");
        assertProblem(put("/api/professional-profile/me", client.token(), completeProfile(0)),
                403, "forbidden");
        assertProblem(get("/api/professional-profile/me"), 401, "unauthorized");
    }

    private static Map<String, Object> completeProfile(long version) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("name", "Pro Updated");
        profile.put("companyName", "Updated Co");
        profile.put("title", "Developer");
        profile.put("phone", "+40700000009");
        profile.put("bio", "Experienced professional");
        profile.put("categories", List.of("it-software"));
        profile.put("servicesOffered", List.of("Web development"));
        profile.put("coverageAreas", List.of("RO-IS"));
        profile.put("capabilities", List.of("Payments"));
        profile.put("supportsOnsite", false);
        profile.put("supportsRemote", true);
        profile.put("yearsExperience", 5);
        profile.put("acceptingLeads", true);
        profile.put("onboardingStatus", "COMPLETE");
        profile.put("version", version);
        return profile;
    }
}
