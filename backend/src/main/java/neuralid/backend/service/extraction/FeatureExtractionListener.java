package neuralid.backend.service.extraction;

import neuralid.backend.service.verification.VerificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

@Component
public class FeatureExtractionListener {

    private static final Logger log = LoggerFactory.getLogger(FeatureExtractionListener.class);

    private final FeatureExtractionService extractionService;
    private final VerificationService verificationService;

    public FeatureExtractionListener(FeatureExtractionService extractionService,
                                     VerificationService verificationService) {
        this.extractionService = extractionService;
        this.verificationService = verificationService;
    }

    // AFTER_COMMIT: submit commit edilmeden çalışmaz (oturum DB'de kesin SUBMITTED).
    // @Async: submit isteği extraction'ı beklemez. Burada transaction yok; servis kendi
    // transaction'ını açar, hata olursa FAILED yazmak için ikinci bir transaction açılır.
    // Extraction commit edildikten sonra doğrulama kendi transaction'ında çalışır; oradaki bir
    // hata oturumu FAILED yapmaz (vektör zaten kalıcı), sadece loglanır.
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSessionSubmitted(SessionSubmittedEvent event) {
        UUID sessionId = event.sessionId();
        try {
            extractionService.extract(sessionId);
        } catch (Exception e) {
            log.error("Feature extraction failed for session {}", sessionId, e);
            try {
                extractionService.markFailed(sessionId);
            } catch (Exception markError) {
                log.error("Could not mark session {} as FAILED", sessionId, markError);
            }
            return;
        }
        try {
            verificationService.verify(sessionId);
        } catch (Exception e) {
            log.error("Verification failed for session {}", sessionId, e);
        }
    }
}
