package ro.marketplace.app.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.boot.SpringApplication;
import ro.marketplace.BackendApplication;

import static org.mockito.Mockito.mockStatic;

class BackendApplicationCoverageTest {

    @Test
    @DisplayName("main delegates to Spring Boot")
    void main() {
        try (MockedStatic<SpringApplication> application = mockStatic(SpringApplication.class)) {
            BackendApplication.main(new String[]{"--spring.main.web-application-type=none"});

            application.verify(() -> SpringApplication.run(
                    BackendApplication.class,
                    new String[]{"--spring.main.web-application-type=none"}));
        }
    }
}
