package neuralid.backend.service.verification;

import java.util.UUID;

// Oturum için doğrulama kaydı yok (henüz işlenmedi ya da doğrulanamadı) → 404
public class VerificationNotFoundException extends RuntimeException {
    public VerificationNotFoundException(UUID sessionId) {
        super("Verification not available for session: " + sessionId);
    }
}
