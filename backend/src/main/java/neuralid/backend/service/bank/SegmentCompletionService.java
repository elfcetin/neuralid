package neuralid.backend.service.bank;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.TaskType;
import neuralid.backend.db.VerificationStatus;
import neuralid.backend.service.extraction.FeatureExtractionService;
import neuralid.backend.service.verification.VerificationNotFoundException;
import neuralid.backend.service.verification.VerificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Segment kapanışı: SUBMITTED → özellik çıkarma → doğrulama, istek içinde sırayla.
 *
 * <p>Bilerek {@code @Transactional} değil; her adım kendi transaction'ında commit edilir. Böylece çıkarma
 * hatasında segment FAILED yazılabilir, doğrulama hatası da vektörü geri almaz.
 */
@Service
public class SegmentCompletionService {

    private static final Logger log = LoggerFactory.getLogger(SegmentCompletionService.class);

    private final BankSessionService bankSessionService;
    private final FeatureExtractionService extractionService;
    private final VerificationService verificationService;

    public SegmentCompletionService(BankSessionService bankSessionService,
                                    FeatureExtractionService extractionService,
                                    VerificationService verificationService) {
        this.bankSessionService = bankSessionService;
        this.extractionService = extractionService;
        this.verificationService = verificationService;
    }

    // Herhangi bir segmenti kapatır. TRANSFER ise transfer de tamamlanır.
    public SegmentResult complete(UUID bankSessionId, UUID sessionId) {
        TaskType segment = bankSessionService.submitSegment(bankSessionId, sessionId);
        return process(bankSessionId, sessionId, segment);
    }

    public SegmentResult completeTransfer(UUID bankSessionId, UUID sessionId) {
        bankSessionService.submitTransferSegment(bankSessionId, sessionId);
        return process(bankSessionId, sessionId, TaskType.TRANSFER);
    }

    private SegmentResult process(UUID bankSessionId, UUID sessionId, TaskType segment) {
        boolean extracted = extract(sessionId);
        SegmentResult result = extracted ? verify(sessionId, segment) : null;
        // Karar bu adımda hep ALLOW (risk motoru 6. adımda). Çıkarma hatası da transferi engellemez.
        if (segment == TaskType.TRANSFER) {
            bankSessionService.completeTransfer(bankSessionId);
        }
        if (!extracted) {
            throw new BankException(BankError.EXTRACTION_FAILED, "Feature extraction failed");
        }
        return result;
    }

    private boolean extract(UUID sessionId) {
        try {
            extractionService.extract(sessionId);
            return true;
        } catch (Exception e) {
            log.error("Feature extraction failed for segment {}", sessionId, e);
            try {
                extractionService.markFailed(sessionId);
            } catch (Exception markError) {
                log.error("Could not mark segment {} as FAILED", sessionId, markError);
            }
            return false;
        }
    }

    private SegmentResult verify(UUID sessionId, TaskType segment) {
        int required = verificationService.getEnrollSessions();
        try {
            verificationService.verify(sessionId);
            SessionVerification v = verificationService.getVerification(sessionId);
            ProfileStatus status = v.getStatus() == VerificationStatus.ENROLLING
                    ? ProfileStatus.ENROLLING : ProfileStatus.SCORED;
            return new SegmentResult(segment, status, v.getEnrolledCount(), required);
        } catch (VerificationNotFoundException e) {
            log.warn("Segment {} could not be scored", sessionId);
        } catch (Exception e) {
            log.error("Verification failed for segment {}", sessionId, e);
        }
        return new SegmentResult(segment, ProfileStatus.UNSCORED, 0, required);
    }
}
