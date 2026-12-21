package neuralid.backend.api;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.service.verification.VerificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sessions")
public class SessionController {

    private final VerificationService verificationService;

    public SessionController(VerificationService verificationService) {
        this.verificationService = verificationService;
    }

    // Segmentin ham doğrulama sonucu. Kayıt yoksa (henüz işlenmedi) 404.
    @GetMapping("/{sessionId}/verification")
    public VerificationResponse getVerification(@PathVariable UUID sessionId) {
        SessionVerification v = verificationService.getVerification(sessionId);
        return new VerificationResponse(
                v.getStatus(),
                v.getEnrolledCount(),
                verificationService.getEnrollSessions(),
                v.getScore(),
                v.getThreshold()
        );
    }
}
