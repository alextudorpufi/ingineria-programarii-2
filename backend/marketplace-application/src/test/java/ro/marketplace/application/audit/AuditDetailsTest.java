package ro.marketplace.application.audit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditDetailsTest {

    @Test
    @DisplayName("builds a JSON object from alternating keys and values")
    void buildsJsonObject() {
        String json = AuditDetails.of(
                "text", "value",
                "number", 42,
                "flag", true,
                "id", UUID.fromString("00000000-0000-0000-0000-000000000001"));

        assertThat(json).isEqualTo("{\"text\":\"value\",\"number\":42,\"flag\":true,"
                + "\"id\":\"00000000-0000-0000-0000-000000000001\"}");
    }

    @Test
    @DisplayName("renders a null value as the JSON null literal")
    void nullValue() {
        assertThat(AuditDetails.of("value", null)).isEqualTo("{\"value\":null}");
    }

    @Test
    @DisplayName("escapes quotes, backslashes, control characters, and unicode controls")
    void escapesSpecialCharacters() {
        String json = AuditDetails.of("key", "a\"b\\c\nd\re\tf\u0001g");

        assertThat(json).isEqualTo("{\"key\":\"a\\\"b\\\\c\\nd\\re\\tf\\u0001g\"}");
    }

    @Test
    @DisplayName("rejects an odd number of arguments")
    void rejectsOddArguments() {
        assertThatThrownBy(() -> AuditDetails.of("key"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("alternating");
    }

    @Test
    @DisplayName("rejects null keys")
    void rejectsNullKeys() {
        assertThatThrownBy(() -> AuditDetails.of((Object) null, "value"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> AuditDetails.of((Object[]) null))
                .isInstanceOf(NullPointerException.class);
    }
}
