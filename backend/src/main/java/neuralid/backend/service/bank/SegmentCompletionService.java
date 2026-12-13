package neuralid.backend.service.bank;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.TaskType;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.extraction.FeatureExtractionService;
import neuralid.backend.service.risk.RiskDecision;
import neuralid.backend.service.risk.RiskService;
import neuralid.backend.service.verification.VerificationNotFoundException;
import neuralid.backend.service.verification.VerificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Segment kapanışı: SUBMITTED → özellik çıkarma → doğrulama → risk, istek içinde sırayla.
 *
 * <p>Bilerek {@code @Transactional} değil; her adım kendi transaction'ında commit edilir. Böylece çıkarma
 * hatasında segment FAILED yazılabilir, doğrulama ya da risk hatası da vektörü geri almaz.
 */
@Service
public class SegmentCompletionService {

    private static final Logger log = LoggerFactory.getLogger(SegmentCompletionService.class);

    private final BankSessionService bankSessionService;
    private final FeatureExtractionService extractionService;
    private final VerificationService verificationService;
    private final RiskService riskService;

    public SegmentCompletionService(BankSessionService bankSessionService,
                                    FeatureExtractionService extractionService,
                                    VerificationService verificationService,
                                    RiskService riskService) {
        this.bankSessionService = bankSessionService;
        this.extractionService = extractionService;
        this.verificationService = verificationService;
        this.riskService = riskService;
    }

    // Herhangi bir segmenti kapatır. TRANSFER ise transfer kararı da uygulanır.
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
        SessionVerification verification = extracted ? verify(sessionId) : null;
        // Çıkarma başarısız olsa da kurallar ham olaylardan çalışır ve karar kaydedilir; ama
        // uygulanmaz: sistem hatası transferi engellemez
        RiskDecision decision = assess(sessionId);
        if (!extracted) {
            decision = RiskDecision.UNASSESSED;
        }
        TransferStatus transferStatus = segment == TaskType.TRANSFER
                ? bankSessionService.resolveTransfer(bankSessionId, decision.applied()) : null;
        if (!extracted) {
            throw new BankException(BankError.EXTRACTION_FAILED, "Feature extraction failed");
        }

        ProfileStatus profileStatus = ProfileStatus.of(verification);
        int enrolled = verification == null ? 0 : verification.getEnrolledCount();
        return new SegmentResult(segment, profileStatus, enrolled, verificationService.getEnrollSessions(),
                decision, transferStatus);
    }

    // Risk hatası akışı kesmez; karar sonradan backfill ile yazılabilir
    private RiskDecision assess(UUID sessionId) {
        try {
            return riskService.assess(sessionId);
        } catch (Exception e) {
            log.error("Risk assessment failed for segment {}", sessionId, e);
            return RiskDecision.UNASSESSED;
        }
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

    // Doğrulama yapılamadıysa null
    private SessionVerification verify(UUID sessionId) {
        try {
            verificationService.verify(sessionId);
            return verificationService.getVerification(sessionId);
        } catch (VerificationNotFoundException e) {
            log.warn("Segment {} could not be scored", sessionId);
        } catch (Exception e) {
            log.error("Verification failed for segment {}", sessionId, e);
        }
        return null;
    }
}
