package ro.marketplace.infrastructure.persistence.adapter.coverage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.domain.exception.ConflictException;
import ro.marketplace.domain.exception.ResourceNotFoundException;
import ro.marketplace.domain.model.ProfessionalProfile;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.CurrentActorProvider;
import ro.marketplace.infrastructure.persistence.adapter.UserRepositoryAdapter;
import ro.marketplace.infrastructure.persistence.entity.ProfessionalProfileEntity;
import ro.marketplace.infrastructure.persistence.entity.UserEntity;
import ro.marketplace.infrastructure.persistence.repository.SpringDataUserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserRepositoryAdapterCoverageTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 10, 0);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private SpringDataUserRepository repository;
    @Mock
    private CurrentActorProvider currentActorProvider;

    private UserRepositoryAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new UserRepositoryAdapter(repository, currentActorProvider, CLOCK);
    }

    @Test
    @DisplayName("create persists and maps the saved entity")
    void create() {
        UUID id = UUID.randomUUID();
        User user = User.builder()
                .id(id).email("pro@example.com").name("Pro").role(UserRole.PRO).build();
        when(repository.save(org.mockito.ArgumentMatchers.any(UserEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        User saved = adapter.create(user);

        assertThat(saved.getId()).isEqualTo(id);
        assertThat(saved.getEmail()).isEqualTo("pro@example.com");
        assertThatThrownBy(() -> adapter.create(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("updateProfessionalProfile copies identity fields and touches the version")
    void updateProfessionalProfile() {
        UUID id = UUID.randomUUID();
        UserEntity entity = UserEntity.builder().id(id).name("Old").build();
        ProfessionalProfileEntity profile = new ProfessionalProfileEntity();
        profile.setVersion(3L);
        entity.setProfessionalProfile(profile);
        when(repository.findById(id)).thenReturn(Optional.of(entity));

        User update = User.builder()
                .id(id)
                .name("New")
                .companyName("ACME")
                .title("Engineer")
                .phone("0711")
                .bio("bio")
                .role(UserRole.PRO)
                .professionalProfile(ProfessionalProfile.builder()
                        .categories(java.util.List.of("it"))
                        .servicesOffered(java.util.List.of("web"))
                        .build())
                .build();

        User result = adapter.updateProfessionalProfile(update, 3L);

        assertThat(result.getName()).isEqualTo("New");
        assertThat(entity.getCompanyName()).isEqualTo("ACME");
        assertThat(entity.getTitle()).isEqualTo("Engineer");
        assertThat(entity.getPhone()).isEqualTo("0711");
        assertThat(entity.getBio()).isEqualTo("bio");
        assertThat(profile.getUpdatedAt()).isEqualTo(NOW);
        verify(repository).flush();
    }

    @Test
    @DisplayName("updateProfessionalProfile rejects a missing entity")
    void updateProfessionalProfileMissing() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adapter.updateProfessionalProfile(
                User.builder().id(id).build(), 1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("updateProfessionalProfile rejects a stale or absent profile version")
    void updateProfessionalProfileRejectsStaleVersion() {
        UUID id = UUID.randomUUID();
        UserEntity withoutProfile = UserEntity.builder().id(id).build();
        when(repository.findById(id)).thenReturn(Optional.of(withoutProfile));

        assertThatThrownBy(() -> adapter.updateProfessionalProfile(
                User.builder().id(id).build(), 1L))
                .isInstanceOf(ConflictException.class);

        ProfessionalProfileEntity profile = new ProfessionalProfileEntity();
        profile.setVersion(null);
        UserEntity nullVersion = UserEntity.builder().id(id).build();
        nullVersion.setProfessionalProfile(profile);
        when(repository.findById(id)).thenReturn(Optional.of(nullVersion));

        assertThatThrownBy(() -> adapter.updateProfessionalProfile(
                User.builder().id(id).build(), 1L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("updateProfessionalProfile rejects a version mismatch")
    void updateProfessionalProfileRejectsMismatch() {
        UUID id = UUID.randomUUID();
        ProfessionalProfileEntity profile = new ProfessionalProfileEntity();
        profile.setVersion(1L);
        UserEntity entity = UserEntity.builder().id(id).build();
        entity.setProfessionalProfile(profile);
        when(repository.findById(id)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> adapter.updateProfessionalProfile(
                User.builder().id(id).build(), 2L))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    @DisplayName("identity lookups map entities and reject nulls")
    void lookups() {
        UUID id = UUID.randomUUID();
        UserEntity entity = UserEntity.builder()
                .id(id).email("pro@example.com").name("Pro").role("pro").build();
        when(repository.findById(id)).thenReturn(Optional.of(entity));
        when(repository.findByEmail("pro@example.com")).thenReturn(Optional.of(entity));
        when(repository.existsByEmail("pro@example.com")).thenReturn(true);

        assertThat(adapter.findById(id)).isPresent();
        assertThat(adapter.findByEmail("pro@example.com")).isPresent();
        assertThat(adapter.existsByEmail("pro@example.com")).isTrue();

        assertThatThrownBy(() -> adapter.findById(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.findByEmail(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.existsByEmail(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("a missing user yields empty lookups")
    void missingLookups() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());
        when(repository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThat(adapter.findById(id)).isEmpty();
        assertThat(adapter.findByEmail("missing@example.com")).isEmpty();
    }

    @Test
    @DisplayName("resetLoginState delegates and records the actor")
    void resetLoginState() {
        UUID id = UUID.randomUUID();
        when(currentActorProvider.currentActor()).thenReturn(Optional.of("admin@example.com"));
        when(repository.resetLoginState(id, "admin@example.com", NOW)).thenReturn(1);

        assertThat(adapter.resetLoginState(id)).isTrue();
        verify(repository).resetLoginState(id, "admin@example.com", NOW);

        assertThatThrownBy(() -> adapter.resetLoginState(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("adding credits returns empty when the user is missing")
    void addCreditsMissingUser() {
        UUID id = UUID.randomUUID();
        when(repository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThat(adapter.addCredits(id, 5)).isEmpty();
    }

    @Test
    @DisplayName("deducting credits returns empty when the user is missing")
    void deductCreditsMissingUser() {
        UUID id = UUID.randomUUID();
        when(repository.findByIdForUpdate(id)).thenReturn(Optional.empty());

        assertThat(adapter.deductCredits(id, 5)).isEmpty();
    }

    @Test
    @DisplayName("credit operations reject null user ids")
    void creditOperationsRejectNullIds() {
        assertThatThrownBy(() -> adapter.addCredits(null, 1))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.deductCredits(null, 1))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("login and verification operations reject null ids")
    void lifecycleRejectsNullIds() {
        assertThatThrownBy(() -> adapter.registerFailedLogin(null, 5, NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.registerFailedLogin(UUID.randomUUID(), 5, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> adapter.verifyPro(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("login and verification updates report false when no row changes")
    void lifecycleWithoutRowChange() {
        UUID id = UUID.randomUUID();
        when(currentActorProvider.currentActor()).thenReturn(Optional.empty());
        when(repository.registerFailedLogin(id, 5, NOW, "system", NOW)).thenReturn(0);
        when(repository.resetLoginState(id, "system", NOW)).thenReturn(0);
        when(repository.verifyPro(id, "pro", "system", NOW)).thenReturn(0);

        assertThat(adapter.registerFailedLogin(id, 5, NOW)).isFalse();
        assertThat(adapter.resetLoginState(id)).isFalse();
        assertThat(adapter.verifyPro(id)).isFalse();
    }
}
