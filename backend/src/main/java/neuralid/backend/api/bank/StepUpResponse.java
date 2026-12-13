package neuralid.backend.api.bank;

import neuralid.backend.db.StepUpChallenge;

import java.time.Instant;
import java.util.UUID;

// SMS gerçek olmadığı için kod cevapta döner
public record StepUpResponse(UUID challengeId, String simulatedCode, Instant expiresAt) {

    static StepUpResponse of(StepUpChallenge c) {
        return new StepUpResponse(c.getChallengeId(), c.getCode(), c.getExpiresAt().toInstant());
    }
}
