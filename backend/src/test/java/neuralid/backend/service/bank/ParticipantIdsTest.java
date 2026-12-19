package neuralid.backend.service.bank;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParticipantIdsTest {

    @Test
    void matchesFrontendParticipantId() {
        // P07: frontend participantId.test.js'teki sabit örnek. Diğerleri participantUserId() çıktısı.
        assertEquals(UUID.fromString("6f35c497-ba2b-557c-89b2-6da0bbaf7829"), ParticipantIds.of("P07"));
        assertEquals(UUID.fromString("0ca4e409-6618-5328-a2ad-d532b85da1dd"), ParticipantIds.of("P12"));
        assertEquals(UUID.fromString("28a002e3-4124-533f-96d0-788c1c44a7fb"), ParticipantIds.of("AB-12"));
        assertEquals(UUID.fromString("f3a43ad3-ef46-5c58-aa7b-004ef550b729"), ParticipantIds.of("X".repeat(20)));
    }

    @Test
    void normalizesLikeFrontend() {
        assertEquals(ParticipantIds.of("P07"), ParticipantIds.of("  p07 "));
        assertEquals(5, ParticipantIds.of("P07").version());
        assertEquals(2, ParticipantIds.of("P07").variant());
    }

    @Test
    void codeRuleMatchesFrontend() {
        for (String ok : List.of("P7", "p07", "AB-12", "x".repeat(20), " ab ")) {
            assertTrue(ParticipantIds.isValid(ok), ok);
        }
        for (String bad : List.of("", "P", "x".repeat(21), "P 07", "P_07", "Ş01", "P07!")) {
            assertFalse(ParticipantIds.isValid(bad), bad);
            assertThrows(IllegalArgumentException.class, () -> ParticipantIds.of(bad));
        }
        assertFalse(ParticipantIds.isValid(null));
    }
}
