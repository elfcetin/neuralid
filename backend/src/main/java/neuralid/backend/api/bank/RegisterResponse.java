package neuralid.backend.api.bank;

import java.util.UUID;

public record RegisterResponse(UUID participantId, String username) {
}
