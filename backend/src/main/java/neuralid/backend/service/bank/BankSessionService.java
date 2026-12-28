package neuralid.backend.service.bank;

import neuralid.backend.db.BankAccount;
import neuralid.backend.db.BankAccountRepository;
import neuralid.backend.db.BankMode;
import neuralid.backend.db.BankSession;
import neuralid.backend.db.BankSessionRepository;
import neuralid.backend.db.BankSessionStatus;
import neuralid.backend.db.ContentLanguage;
import neuralid.backend.db.ParticipantRepository;
import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.TaskRepository;
import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import neuralid.backend.service.TaskNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Oturumun ve segmentlerinin durum geçişleri; her metot tek transaction. Segment sırası {@link BatteryPlan}:
 * LOGIN, ardından testler. Segmentin kapanışındaki özellik çıkarma ve doğrulama
 * {@link SegmentCompletionService}'te. Kilit sırası hep bank_session → task_session.
 */
@Service
public class BankSessionService {

    // Gönderilmiş segment durumları (işlenmiş ya da işlenememiş olsa da katılımcı bitirmiştir)
    private static final Set<SessionStatus> SENT = EnumSet.of(SessionStatus.SUBMITTED, SessionStatus.PROCESSED,
            SessionStatus.FAILED);

    private final BankSessionRepository bankSessionRepository;
    private final TaskSessionRepository taskSessionRepository;
    private final TaskRepository taskRepository;
    private final ParticipantRepository participantRepository;
    private final BankAccountRepository accountRepository;
    private final BatteryPlan plan;

    public BankSessionService(BankSessionRepository bankSessionRepository,
                              TaskSessionRepository taskSessionRepository,
                              TaskRepository taskRepository,
                              ParticipantRepository participantRepository,
                              BankAccountRepository accountRepository,
                              BatteryPlan plan) {
        this.bankSessionRepository = bankSessionRepository;
        this.taskSessionRepository = taskSessionRepository;
        this.taskRepository = taskRepository;
        this.participantRepository = participantRepository;
        this.accountRepository = accountRepository;
        this.plan = plan;
    }

    // Yeni bank oturumu ve LOGIN segmenti; dönen segment bankSessionId'yi taşır
    @Transactional
    public TaskSession open(UUID accountId, UUID actorId, BankMode mode) {
        return open(accountId, actorId, mode, false);
    }

    // stroopSkipped: katılımcı renk görme güçlüğü bildirdi, oturumun sırasında STROOP yok (BatteryPlan)
    @Transactional
    public TaskSession open(UUID accountId, UUID actorId, BankMode mode, boolean stroopSkipped) {
        BankSession session = bankSessionRepository.save(new BankSession(accountId, actorId, mode, stroopSkipped));
        return openSegment(session, TaskType.LOGIN);
    }

    @Transactional
    public TaskSession startSegment(UUID bankSessionId, TaskType segment) {
        BankSession session = lock(bankSessionId);
        requireActive(session);
        List<TaskType> tests = plan.tests(session.isStroopSkipped());
        if (!tests.contains(segment)) {
            throw new BankException(BankError.VALIDATION, "segment must be one of the session's tests " + tests);
        }
        TaskType expected = plan.next(taskSessionRepository.countByBankSessionId(bankSessionId),
                session.isStroopSkipped());
        if (segment != expected) {
            throw new BankException(BankError.SEGMENT_OUT_OF_ORDER,
                    "Expected " + (expected == null ? "no further segment" : expected));
        }
        return openSegment(session, segment);
    }

    // Segmenti SUBMITTED yapar; tipini döner
    @Transactional
    public TaskType submitSegment(UUID bankSessionId, UUID sessionId) {
        lock(bankSessionId);
        return submit(bankSessionId, sessionId);
    }

    /**
     * Sıradaki son segment kapandıysa oturumu COMPLETED yapar. Bu arada gelen /end (sekme kapanışı) oturumu
     * ABANDONED yapmış olabilir; tüm segmentleri gönderilmiş oturum yine de tamamlanmış sayılır.
     *
     * @return oturum tamamlandıysa true
     */
    @Transactional
    public boolean completeIfFinished(UUID bankSessionId) {
        BankSession session = lock(bankSessionId);
        if (session.getStatus() == BankSessionStatus.COMPLETED) {
            return true;
        }
        if (session.getStatus() == BankSessionStatus.BLOCKED) {
            return false;
        }
        // Sıradaki her segment gönderilmiş olmalı: açık (STARTED) ya da yarım bırakılmış (ABANDONED) segment varsa değil
        int sent = taskSessionRepository.countByBankSessionIdAndStatusIn(bankSessionId, SENT);
        int planned = plan.segments(session.isStroopSkipped()).size();
        if (sent < planned || taskSessionRepository.countByBankSessionId(bankSessionId) > sent) {
            return false;
        }
        session.close(BankSessionStatus.COMPLETED);
        return true;
    }

    /**
     * Arayüzdeki "Bitir": sıradaki tüm segmentler kapandıysa oturumu COMPLETED yapar. Son segmentin
     * complete'i bunu zaten yapar; bu istek akışın sonunu sunucuya açıkça bildirir ve tekrarı sorun değildir.
     * BLOCKED oturum kapalıdır; açılmamış ya da açık segment kaldıysa oturum tamamlanmaz.
     */
    @Transactional
    public BankSessionStatus finish(UUID bankSessionId) {
        if (completeIfFinished(bankSessionId)) {
            return BankSessionStatus.COMPLETED;
        }
        BankSession session = lock(bankSessionId);
        if (session.getStatus() == BankSessionStatus.BLOCKED) {
            throw new BankException(BankError.BANK_SESSION_CLOSED, "Bank session is BLOCKED");
        }
        throw new BankException(BankError.SESSION_NOT_FINISHED,
                "Segments left: " + taskSessionRepository.countByBankSessionId(bankSessionId) + " of "
                        + plan.segments(session.isStroopSkipped()).size() + " opened, or one is still open");
    }

    // Çıkış ya da sekme kapanışı. Tekrar çağrı ve zaten kapanmış oturum sorun değil.
    @Transactional
    public void end(UUID bankSessionId) {
        BankSession session = lock(bankSessionId);
        if (session.getStatus() != BankSessionStatus.ACTIVE) {
            return;
        }
        abandonOpenSegments(bankSessionId);
        session.close(BankSessionStatus.ABANDONED);
    }

    // Güvenlik nedeniyle durdurma (SMS denemeleri bitti)
    @Transactional
    public void block(UUID bankSessionId) {
        BankSession session = lock(bankSessionId);
        requireActive(session);
        abandonOpenSegments(bankSessionId);
        session.close(BankSessionStatus.BLOCKED);
    }

    private void abandonOpenSegments(UUID bankSessionId) {
        for (TaskSession segment : taskSessionRepository.findOpenSegmentsForUpdate(bankSessionId, SessionStatus.STARTED)) {
            segment.setStatus(SessionStatus.ABANDONED);
        }
    }

    // Görev hesabın içerik dilinde (V14): paragraf ve Stroop o dilin sürümü, diğer testler ortak
    private TaskSession openSegment(BankSession session, TaskType type) {
        ContentLanguage language = accountRepository.findById(session.getAccountId())
                .map(BankAccount::getLanguage).orElse(ContentLanguage.TR);
        var task = taskRepository.findActive(type, language)
                .orElseThrow(() -> new TaskNotFoundException(type));
        // Segment her zaman hesap sahibine yazılır; klavyedeki kişi bank_session.actor_id'de
        var owner = participantRepository.getReferenceById(session.getAccountId());
        // Stroop alıştırması yalnızca ilk seferde zorunlu: istemci bunu segment cevabından öğrenir
        boolean seenBefore = taskSessionRepository.actorHasCompleted(session.getActorId(), type);
        TaskSession segment = taskSessionRepository.save(new TaskSession(owner, task, session.getBankSessionId()));
        segment.setSeenBefore(seenBefore);
        return segment;
    }

    private TaskType submit(UUID bankSessionId, UUID sessionId) {
        TaskSession segment = taskSessionRepository.findByIdForUpdate(sessionId)
                .filter(s -> bankSessionId.equals(s.getBankSessionId()))
                .orElseThrow(() -> new BankException(BankError.SEGMENT_NOT_FOUND, "Segment not found: " + sessionId));
        if (segment.getStatus() != SessionStatus.STARTED) {
            throw new BankException(BankError.SEGMENT_NOT_ACTIVE, "Segment is " + segment.getStatus());
        }
        segment.setSubmittedAt(OffsetDateTime.now());
        segment.setStatus(SessionStatus.SUBMITTED);
        return segment.getTask().getTaskType();
    }

    // Oturumun Stroop'u atlayıp atlamadığı (segment sırası için)
    @Transactional(readOnly = true)
    public boolean isStroopSkipped(UUID bankSessionId) {
        return bankSessionRepository.findById(bankSessionId).map(BankSession::isStroopSkipped).orElse(false);
    }

    // Çağıranın transaction'ı içinde
    BankSession lock(UUID bankSessionId) {
        return bankSessionRepository.findByIdForUpdate(bankSessionId)
                .orElseThrow(() -> new BankException(BankError.BANK_SESSION_NOT_FOUND,
                        "Bank session not found: " + bankSessionId));
    }

    static void requireActive(BankSession session) {
        if (session.getStatus() != BankSessionStatus.ACTIVE) {
            throw new BankException(BankError.BANK_SESSION_CLOSED, "Bank session is " + session.getStatus());
        }
    }
}
