package neuralid.backend.api;

import neuralid.backend.db.TaskSession;
import neuralid.backend.db.SessionVerification;
import neuralid.backend.service.SessionService;
import neuralid.backend.service.verification.VerificationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/sessions")
public class SessionController {

    private final SessionService sessionService;
    private final VerificationService verificationService;

    public SessionController(SessionService sessionService, VerificationService verificationService) {
        this.sessionService = sessionService;
        this.verificationService = verificationService;
    }

    @PostMapping("/start")
    public ResponseEntity<StartSessionResponse> startSession(@RequestBody StartSessionRequest request) {
        TaskSession session = sessionService.startSession(
                request.userID(),
                request.taskID(),
                request.consentGiven()
        );

        StartSessionResponse body = new StartSessionResponse(
                session.getSessionId(),
                session.getStartedAt()
        );

        return ResponseEntity
                .created(URI.create("/api/v1/sessions/" + session.getSessionId()))
                .body(body);
    }

    @PostMapping("/submit")
    public ResponseEntity<Void> submitAnswer(@Valid @RequestBody SubmitAnswerRequest request) {
        sessionService.submitAnswer(request.sessionID(), request.finalAnswer());
        return ResponseEntity.ok().build();
    }

    // Katılımcı "Çalışmadan ayrıl" dediğinde: STARTED → ABANDONED.
    // Zaten gönderilmiş oturum için 409.
    @PostMapping("/{sessionId}/abandon")
    public ResponseEntity<Void> abandonSession(@PathVariable UUID sessionId) {
        sessionService.abandonSession(sessionId);
        return ResponseEntity.noContent().build();
    }

    // Oturumun kişi bazlı doğrulama sonucu. Kayıt yoksa (henüz işlenmedi) 404.
    @GetMapping("/{sessionId}/verification")
    public VerificationResponse getVerification(@PathVariable UUID sessionId) {
        SessionVerification v = verificationService.getVerification(sessionId);
        return new VerificationResponse(
                v.getStatus(),
                v.getEnrolledCount(),
                verificationService.getEnrollSessions(v.getTaskType()),
                v.getScore(),
                v.getThreshold()
        );
    }
}
