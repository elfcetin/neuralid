package neuralid.backend.service.risk;

import neuralid.backend.db.BankMode;
import neuralid.backend.db.BankSession;
import neuralid.backend.db.BankSessionRepository;
import neuralid.backend.db.BankSessionStatus;
import neuralid.backend.db.InteractionEventRepository;
import neuralid.backend.db.SessionVerificationRepository;
import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.SessionNotFoundException;
import neuralid.backend.service.bank.BankError;
import neuralid.backend.service.bank.BankException;
import neuralid.backend.service.bank.ProfileStatus;
import neuralid.backend.service.extraction.SegmentSignals;
import neuralid.backend.service.verification.ScaledManhattan;
import neuralid.backend.service.verification.VerificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

// Kapanmış ve doğrulanmış bir segmentin risk kararını hesaplar ve risk_assessment'a yazar
@Service
public class RiskService {

    private final TaskSessionRepository taskSessionRepository;
    private final BankSessionRepository bankSessionRepository;
    private final SessionVerificationRepository verificationRepository;
    private final InteractionEventRepository eventRepository;
    private final RiskAssessmentRepository assessmentRepository;
    private final VerificationService verificationService;
    private final RiskConfig config;

    public RiskService(TaskSessionRepository taskSessionRepository,
                       BankSessionRepository bankSessionRepository,
                       SessionVerificationRepository verificationRepository,
                       InteractionEventRepository eventRepository,
                       RiskAssessmentRepository assessmentRepository,
                       VerificationService verificationService,
                       RiskProperties properties,
                       CriticalProperties critical) {
        this.taskSessionRepository = taskSessionRepository;
        this.bankSessionRepository = bankSessionRepository;
        this.verificationRepository = verificationRepository;
        this.eventRepository = eventRepository;
        this.assessmentRepository = assessmentRepository;
        this.verificationService = verificationService;
        this.config = new RiskConfig(verificationService.getThreshold(), properties, critical);
    }

    // Etkin ayarlar (analist paneli; salt okunur)
    public RiskConfig config() {
        return config;
    }

    // Kararı kaydeder; dönen aksiyon yalnızca DEMO modunda ALLOW'dan farklı olabilir
    @Transactional
    public RiskDecision assess(UUID sessionId) {
        TaskSession session = load(sessionId);
        RiskAssessment assessment = compute(session);
        assessmentRepository.save(sessionId, session.getBankSessionId(), assessment, config);
        BankSession bank = bankSessionRepository.findById(session.getBankSessionId()).orElseThrow();
        return RiskDecision.of(assessment, bank.getMode(), bank.isStepUpPassed());
    }

    // Backfill: doğrulama skorunu da yeniden hesaplar. Kayıtlı karar değiştiyse true.
    @Transactional
    public boolean reassess(UUID sessionId) {
        verificationService.rescore(sessionId);
        TaskSession session = load(sessionId);
        return assessmentRepository.save(sessionId, session.getBankSessionId(), compute(session), config);
    }

    // Demo göstergesi; COLLECTION oturumunun riski istemciye hiç açılmaz
    @Transactional(readOnly = true)
    public RiskStatus status(UUID bankSessionId) {
        BankSession bank = bankSessionRepository.findById(bankSessionId)
                .filter(b -> b.getMode() == BankMode.DEMO)
                .orElseThrow(() -> new BankException(BankError.BANK_SESSION_NOT_FOUND,
                        "Demo bank session not found: " + bankSessionId));
        List<RiskAssessment> assessments = assessmentRepository.findByBankSession(bankSessionId);
        RiskProperties risk = config.risk();
        return new RiskStatus(currentAction(bank, assessments), bank.isStepUpPassed(), risk.stepUpAt(),
                risk.blockAt(), assessments);
    }

    // Durdurulmuş oturumda BLOCK (ör. SMS denemeleri bitti), yoksa son kararın uygulanan hâli. Tamamlanmış
    // oturumda bu demo sonucudur.
    private static RiskAction currentAction(BankSession bank, List<RiskAssessment> assessments) {
        if (bank.getStatus() == BankSessionStatus.BLOCKED) {
            return RiskAction.BLOCK;
        }
        if (assessments.isEmpty()) {
            return null;
        }
        return RiskDecision.of(assessments.getLast(), bank.getMode(), bank.isStepUpPassed()).applied();
    }

    private TaskSession load(UUID sessionId) {
        return taskSessionRepository.findById(sessionId).orElseThrow(() -> new SessionNotFoundException(sessionId));
    }

    private RiskAssessment compute(TaskSession session) {
        UUID sessionId = session.getSessionId();
        TaskType segment = session.getTask().getTaskType();

        ProfileStatus profileStatus = ProfileStatus.of(verificationRepository.findById(sessionId).orElse(null));
        List<ScaledManhattan.Contribution> contributions = profileStatus == ProfileStatus.SCORED
                ? verificationService.getContributions(sessionId) : List.of();

        // Yalnızca önceki segmentler: yeniden skorlamada sonrakilerin satırı da vardır
        List<RiskAssessment> previous = assessmentRepository.findBefore(session.getBankSessionId(), sessionId);
        SegmentSignals signals = SegmentSignals.of(segment, eventRepository.findBySessionIdOrdered(sessionId));
        CriticalEngine.SegmentResult critical = CriticalEngine.evaluate(segment, profileStatus,
                profileStatus == ProfileStatus.SCORED ? verificationService.profileSamples(sessionId).orElse(null)
                        : null, config.critical());
        return RiskEngine.assess(segment, profileStatus, contributions, signals, previous, config, critical);
    }
}
