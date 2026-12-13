package neuralid.backend.db;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

// Simüle SMS kodu. Gerçek SMS yok: kod istemciye döner ve düz metin saklanır.
@Entity
@Table(name = "step_up_challenge")
public class StepUpChallenge {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "challenge_id")
    private UUID challengeId;

    @Column(name = "bank_session_id", nullable = false)
    private UUID bankSessionId;

    @Column(name = "code", nullable = false, columnDefinition = "char(6)")
    private String code;

    // Hatalı deneme sayısı
    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "verified_at")
    private OffsetDateTime verifiedAt;

    protected StepUpChallenge() {
        // JPA için gerekli boş constructor
    }

    public StepUpChallenge(UUID bankSessionId, String code, OffsetDateTime expiresAt) {
        this.bankSessionId = bankSessionId;
        this.code = code;
        this.expiresAt = expiresAt;
    }

    public UUID getChallengeId() { return challengeId; }
    public UUID getBankSessionId() { return bankSessionId; }
    public String getCode() { return code; }
    public int getAttempts() { return attempts; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public OffsetDateTime getVerifiedAt() { return verifiedAt; }

    // Süresi dolmamış ve henüz kullanılmamış
    public boolean isUsable(OffsetDateTime now) {
        return verifiedAt == null && now.isBefore(expiresAt);
    }

    public void recordFailure() { attempts++; }

    public void markVerified(OffsetDateTime now) { verifiedAt = now; }

    // Yeni kod istenince eskisi geçersiz olur
    public void expire(OffsetDateTime now) {
        if (isUsable(now)) {
            expiresAt = now;
        }
    }
}
