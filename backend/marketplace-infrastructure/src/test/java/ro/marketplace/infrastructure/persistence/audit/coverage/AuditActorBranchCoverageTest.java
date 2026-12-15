package ro.marketplace.infrastructure.persistence.audit.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.domain.port.CurrentActorProvider;
import ro.marketplace.infrastructure.persistence.audit.AuditActor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuditActorBranchCoverageTest {

    private static CurrentActorProvider provider(String actor) {
        CurrentActorProvider provider = mock(CurrentActorProvider.class);
        when(provider.currentActor()).thenReturn(Optional.ofNullable(actor));
        return provider;
    }

    @Test
    @DisplayName("a blank or missing actor resolves to system")
    void blankOrMissingActor() {
        assertThat(AuditActor.resolve(provider(null))).isEqualTo("system");
        assertThat(AuditActor.resolve(provider("   "))).isEqualTo("system");
    }

    @Test
    @DisplayName("a long actor is truncated to the column width")
    void truncatesLongActor() {
        assertThat(AuditActor.resolve(provider("x".repeat(150)))).hasSize(100);
    }

    @Test
    @DisplayName("a normal actor is preserved")
    void keepsNormalActor() {
        assertThat(AuditActor.resolve(provider("admin@example.com"))).isEqualTo("admin@example.com");
    }
}
