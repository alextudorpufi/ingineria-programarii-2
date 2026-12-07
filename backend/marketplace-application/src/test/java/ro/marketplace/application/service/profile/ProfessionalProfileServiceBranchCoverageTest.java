package ro.marketplace.application.service.profile;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.ProfessionalProfileService;
import ro.marketplace.application.service.ProfessionalProfileServiceImpl;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.ProfessionalProfile;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.ServiceCategoryRepository;
import ro.marketplace.domain.port.UserRepository;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfessionalProfileServiceBranchCoverageTest {

    @Mock
    private UserRepository users;
    @Mock
    private ServiceCategoryRepository categories;

    private ProfessionalProfileServiceImpl service;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new ProfessionalProfileServiceImpl(users, categories, new DirectUnitOfWork());
        when(users.findById(userId)).thenReturn(Optional.of(User.builder()
                .id(userId).role(UserRole.PRO).name("Pro").build()));
    }

    @Test
    @DisplayName("a null professional name is rejected")
    void nullNameRejected() {
        ProfessionalProfile profile = ProfessionalProfile.builder().yearsExperience(5).build();

        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update(null, null, null, null, null, profile)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Numele");
    }

    @Test
    @DisplayName("a negative profile version is rejected")
    void negativeVersionRejected() {
        ProfessionalProfile profile = ProfessionalProfile.builder().version(-1).build();

        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update("Pro", null, null, null, null, profile)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("experiența");
    }

    @Test
    @DisplayName("a missing onboarding status is rejected")
    void nullOnboardingStatusRejected() {
        ProfessionalProfile profile = ProfessionalProfile.builder().onboardingStatus(null).build();

        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update("Pro", null, null, null, null, profile)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("experiența");
    }
}
