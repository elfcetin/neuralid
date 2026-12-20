package neuralid.backend.service.bank;

import neuralid.backend.db.SessionVerification;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.extraction.FeatureExtractionService;
import neuralid.backend.service.risk.RiskDecision;
import neuralid.backend.service.risk.RiskService;
import neuralid.backend.service.verification.VerificationNotFoundException;
import neuralid.backend.service.verification.VerificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Segment kapanışı: SUBMITTED → özellik çıkarma → doğrulama → risk → (son segmentse) oturumu tamamlama,
 * istek içinde sırayla.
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
    private final BatteryPlan plan;
    private final InputDeviceService inputDeviceService;

    public SegmentCompletionService(BankSessionService bankSessionService,
                                    FeatureExtractionService extractionService,
                                    VerificationService verificationService,
                                    RiskService riskService,
                                    BatteryPlan plan,
                                    InputDeviceService inputDeviceService) {
        this.bankSessionService = bankSessionService;
        this.extractionService = extractionService;
        this.verificationService = verificationService;
        this.riskService = riskService;
        this.plan = plan;
        this.inputDeviceService = inputDeviceService;
    }

    // Fare testleri: cihaz bilgisi (MOUSE_DEVICE) oturuma yazılır
    static final Set<TaskType> MOUSE_SEGMENTS = EnumSet.of(TaskType.MOUSE_TARGET, TaskType.MOUSE_SLIDER,
            TaskType.MOUSE_TRACE);

    // Herhangi bir segmenti kapatır. Sıradaki son segmentse oturum da tamamlanır.
    public SegmentResult complete(UUID bankSessionId, UUID sessionId) {
        TaskType segment = bankSessionService.submitSegment(bankSessionId, sessionId);
        if (MOUSE_SEGMENTS.contains(segment)) {
            recordInputDevice(bankSessionId, sessionId);
        }
        return process(bankSessionId, sessionId, segment);
    }

    // Cihaz bilgisi yazılamazsa akış kesilmez
    private void recordInputDevice(UUID bankSessionId, UUID sessionId) {
        try {
            inputDeviceService.record(bankSessionId, sessionId);
        } catch (Exception e) {
            log.error("Input device could not be recorded for segment {}", sessionId, e);
        }
    }

    private SegmentResult process(UUID bankSessionId, UUID sessionId, TaskType segment) {
        boolean extracted = extract(sessionId);
        SessionVerification verification = extracted ? verify(sessionId) : null;
        // Çıkarma başarısız olsa da kurallar ham olaylardan çalışır ve karar kaydedilir; ama
        // uygulanmaz: sistem hatası akışı kesmez
        RiskDecision decision = assess(sessionId);
        if (!extracted) {
            decision = RiskDecision.UNASSESSED;
        }
        // Segmentler sırayla açıldığından tipe bakmak yeterli; sırada olmayan (eski) tipte sıradaki yok
        boolean stroopSkipped = bankSessionService.isStroopSkipped(bankSessionId);
        int index = plan.segments(stroopSkipped).indexOf(segment);
        TaskType next = index < 0 ? null : plan.next(index + 1, stroopSkipped);
        boolean completed = next == null && bankSessionService.completeIfFinished(bankSessionId);
        if (!extracted) {
            throw new BankException(BankError.EXTRACTION_FAILED, "Feature extraction failed");
        }

        ProfileStatus profileStatus = ProfileStatus.of(verification);
        int enrolled = verification == null ? 0 : verification.getEnrolledCount();
        return new SegmentResult(segment, profileStatus, enrolled, verificationService.getEnrollSessions(),
                decision, next, completed);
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
