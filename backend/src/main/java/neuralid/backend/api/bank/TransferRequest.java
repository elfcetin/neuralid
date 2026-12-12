package neuralid.backend.api.bank;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TransferRequest(@NotNull UUID sessionId) {
}
