package neuralid.backend.service.bank;

import neuralid.backend.db.BankMode;
import neuralid.backend.db.BankSession;
import neuralid.backend.db.StepUpChallenge;
import neuralid.backend.db.StepUpChallengeRepository;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.risk.RiskAction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Simüle SMS doğrulaması; yalnızca DEMO oturumlarında. Hatalı denemeler kod başına değil oturum başına
 * sayılır: yeni kod istemek deneme hakkını yenilemez.
 */
@Service
public class StepUpService {

    private final BankSessionService bankSessionService;
    private final StepUpChallengeRepository challengeRepository;
    private final StepUpProperties properties;
    private final SecureRandom random = new SecureRandom();

    public StepUpService(BankSessionService bankSessionService, StepUpChallengeRepository challengeRepository,
                         StepUpProperties properties) {
        this.bankSessionService = bankSessionService;
        this.challengeRepository = challengeRepository;
        this.properties = properties;
    }

    // Yeni kod üretir; oturumun önceki kodları geçersiz olur
    @Transactional
    public StepUpChallenge start(UUID bankSessionId) {
        lockDemoSession(bankSessionId);
        OffsetDateTime now = OffsetDateTime.now();
        challengeRepository.findByBankSessionId(bankSessionId).forEach(c -> c.expire(now));
        String code = "%06d".formatted(random.nextInt(1_000_000));
        return challengeRepository.save(new StepUpChallenge(bankSessionId, code, now.plus(properties.codeTtl())));
    }

    /**
     * Doğru kodda oturum doğrulanmış sayılır; bekleyen transfer varsa tamamlanır. Hatalı denemenin ve
     * durdurmanın kaydı kalmalı, bu yüzden BankException transaction'ı geri almaz.
     *
     * @return transferin durumu; henüz transfer gönderilmediyse null
     */
    @Transactional(noRollbackFor = BankException.class)
    public TransferStatus verify(UUID bankSessionId, UUID challengeId, String code) {
        BankSession session = lockDemoSession(bankSessionId);
        StepUpChallenge challenge = challengeRepository.findById(challengeId)
                .filter(c -> bankSessionId.equals(c.getBankSessionId()))
                .orElseThrow(() -> new BankException(BankError.CHALLENGE_NOT_FOUND,
                        "Challenge not found: " + challengeId));
        OffsetDateTime now = OffsetDateTime.now();
        if (!challenge.isUsable(now)) {
            throw new BankException(BankError.CHALLENGE_EXPIRED, "Code has expired or was already used");
        }
        if (!challenge.getCode().equals(code)) {
            challenge.recordFailure();
            int failures = challengeRepository.findByBankSessionId(bankSessionId).stream()
                    .mapToInt(StepUpChallenge::getAttempts).sum();
            int left = properties.maxAttempts() - failures;
            if (left <= 0) {
                bankSessionService.block(bankSessionId);
                throw new BankException(BankError.TOO_MANY_ATTEMPTS, "Too many wrong codes, session is blocked");
            }
            throw BankException.wrongCode(left);
        }

        challenge.markVerified(now);
        session.markStepUpPassed();
        return session.getTransferStatus() == TransferStatus.PENDING_STEP_UP
                ? bankSessionService.resolveTransfer(bankSessionId, RiskAction.ALLOW)
                : session.getTransferStatus();
    }

    private BankSession lockDemoSession(UUID bankSessionId) {
        BankSession session = bankSessionService.lock(bankSessionId);
        if (session.getMode() != BankMode.DEMO) {
            throw new BankException(BankError.DEMO_ONLY, "Step-up is only available in DEMO mode");
        }
        BankSessionService.requireActive(session);
        return session;
    }
}
