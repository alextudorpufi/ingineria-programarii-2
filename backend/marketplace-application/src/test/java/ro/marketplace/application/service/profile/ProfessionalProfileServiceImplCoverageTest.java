package ro.marketplace.application.service.profile;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ro.marketplace.application.service.ProfessionalProfileService;
import ro.marketplace.application.support.DirectUnitOfWork;
import ro.marketplace.domain.port.UnitOfWork;
import ro.marketplace.application.service.ProfessionalProfileServiceImpl;
import ro.marketplace.domain.exception.ValidationException;
import ro.marketplace.domain.model.ProfessionalProfile;
import ro.marketplace.domain.model.User;
import ro.marketplace.domain.model.UserRole;
import ro.marketplace.domain.port.ServiceCategoryRepository;
import ro.marketplace.domain.port.UserRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfessionalProfileServiceImplCoverageTest {

    private static final UnitOfWork DIRECT = new DirectUnitOfWork();

    @Mock
    private UserRepository users;
    @Mock
    private ServiceCategoryRepository categories;

    private ProfessionalProfileServiceImpl service;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new ProfessionalProfileServiceImpl(users, categories, DIRECT);
        when(users.findById(userId)).thenReturn(Optional.of(User.builder()
                .id(userId).role(UserRole.PRO).name("Pro").build()));
    }

    @Test
    @DisplayName("the professional name is required")
    void nameIsRequired() {
        ProfessionalProfile profile = ProfessionalProfile.builder().build();

        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update("  ", null, null, null, null, profile)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Numele");
    }

    @Test
    @DisplayName("years of experience must stay between zero and one hundred")
    void yearsOfExperienceIsBounded() {
        ProfessionalProfile tooLow = ProfessionalProfile.builder().yearsExperience(-1).build();
        ProfessionalProfile tooHigh = ProfessionalProfile.builder().yearsExperience(101).build();

        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update("Pro", null, null, null, null, tooLow)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("experiența");
        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update("Pro", null, null, null, null, tooHigh)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("experiența");
    }

    @Test
    @DisplayName("a completed profile requires a category and at least one service")
    void completedProfileRequiresCatalogSelections() {
        ProfessionalProfile noCategory = ProfessionalProfile.builder()
                .servicesOffered(List.of("Web"))
                .supportsRemote(true)
                .onboardingStatus(ProfessionalProfile.OnboardingStatus.COMPLETE)
                .build();
        ProfessionalProfile noService = ProfessionalProfile.builder()
                .categories(List.of("it-software"))
                .supportsRemote(true)
                .onboardingStatus(ProfessionalProfile.OnboardingStatus.COMPLETE)
                .build();

        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update("Pro", null, null, null, null, noCategory)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("categorie");
        assertThatThrownBy(() -> service.update(userId,
                new ProfessionalProfileService.Update("Pro", null, null, null, null, noService)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("categorie");
    }
}
