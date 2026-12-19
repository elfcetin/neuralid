package neuralid.backend.api.bank;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.UUID;

public record VerifyStepUpRequest(@NotNull UUID challengeId, @NotNull @Pattern(regexp = "[0-9]{6}") String code) {
}
