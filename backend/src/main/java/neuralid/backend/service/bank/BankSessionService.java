package neuralid.backend.service.bank;

import neuralid.backend.db.BankMode;
import neuralid.backend.db.BankSession;
import neuralid.backend.db.BankSessionRepository;
import neuralid.backend.db.BankSessionStatus;
import neuralid.backend.db.ParticipantRepository;
import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.TaskRepository;
import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.db.TaskType;
import neuralid.backend.db.TransferStatus;
import neuralid.backend.service.TaskNotFoundException;
import neuralid.backend.service.risk.RiskAction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Bank oturumunun ve segmentlerinin durum geçişleri; her metot tek transaction. Segmentin kapanışındaki
 * özellik çıkarma ve doğrulama {@link SegmentCompletionService}'te. Kilit sırası hep bank_session →
 * task_session.
 */
@Service
public class BankSessionService {

    private static final List<TaskType> SEGMENT_ORDER =
            List.of(TaskType.LOGIN, TaskType.DASHBOARD, TaskType.TRANSFER);

    private final BankSessionRepository bankSessionRepository;
    private final TaskSessionRepository taskSessionRepository;
    private final TaskRepository taskRepository;
    private final ParticipantRepository participantRepository;

    public BankSessionService(BankSessionRepository bankSessionRepository,
                              TaskSessionRepository taskSessionRepository,
                              TaskRepository taskRepository,
                              ParticipantRepository participantRepository) {
        this.bankSessionRepository = bankSessionRepository;
        this.taskSessionRepository = taskSessionRepository;
        this.taskRepository = taskRepository;
        this.participantRepository = participantRepository;
    }

    // Yeni bank oturumu ve LOGIN segmenti; dönen segment bankSessionId'yi taşır
    @Transactional
    public TaskSession open(UUID accountId, UUID actorId, BankMode mode) {
        BankSession session = bankSessionRepository.save(new BankSession(accountId, actorId, mode));
        return openSegment(session, TaskType.LOGIN);
    }

    @Transactional
    public TaskSession startSegment(UUID bankSessionId, TaskType segment) {
        BankSession session = lock(bankSessionId);
        requireActive(session);
        if (segment != TaskType.DASHBOARD && segment != TaskType.TRANSFER) {
            throw new BankException(BankError.VALIDATION, "segment must be DASHBOARD or TRANSFER");
        }
        int opened = taskSessionRepository.countByBankSessionId(bankSessionId);
        TaskType expected = opened < SEGMENT_ORDER.size() ? SEGMENT_ORDER.get(opened) : null;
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

    // Transfer isteği: submitSegment, ama oturum açık ve segment TRANSFER olmalı
    @Transactional
    public void submitTransferSegment(UUID bankSessionId, UUID sessionId) {
        requireActive(lock(bankSessionId));
        TaskType segment = submit(bankSessionId, sessionId);
        if (segment != TaskType.TRANSFER) {
            // Transaction geri alınır: segment açık kalır
            throw new BankException(BankError.SEGMENT_OUT_OF_ORDER, "Not a TRANSFER segment");
        }
    }

    // Transfer kararını uygular. STEP_UP'ta oturum açık kalır: transfer SMS doğrulamasını bekler.
    // Bu arada gelen /end (sekme kapanışı) oturumu ABANDONED yapmış olabilir; sonuçlanan transfer
    // (COMPLETED ya da BLOCKED) onu geçersiz kılar.
    @Transactional
    public TransferStatus resolveTransfer(UUID bankSessionId, RiskAction action) {
        BankSession session = lock(bankSessionId);
        TransferStatus status = switch (action) {
            case ALLOW -> TransferStatus.COMPLETED;
            case STEP_UP -> TransferStatus.PENDING_STEP_UP;
            case BLOCK -> TransferStatus.BLOCKED;
        };
        session.setTransferStatus(status);
        if (status == TransferStatus.COMPLETED) {
            session.close(BankSessionStatus.COMPLETED);
        } else if (status == TransferStatus.BLOCKED) {
            session.close(BankSessionStatus.BLOCKED);
        }
        return status;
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

    // Güvenlik nedeniyle durdurma (SMS denemeleri bitti); bekleyen transfer gönderilmez
    @Transactional
    public void block(UUID bankSessionId) {
        BankSession session = lock(bankSessionId);
        requireActive(session);
        abandonOpenSegments(bankSessionId);
        if (session.getTransferStatus() == TransferStatus.PENDING_STEP_UP) {
            session.setTransferStatus(TransferStatus.BLOCKED);
        }
        session.close(BankSessionStatus.BLOCKED);
    }

    private void abandonOpenSegments(UUID bankSessionId) {
        for (TaskSession segment : taskSessionRepository.findOpenSegmentsForUpdate(bankSessionId, SessionStatus.STARTED)) {
            segment.setStatus(SessionStatus.ABANDONED);
        }
    }

    private TaskSession openSegment(BankSession session, TaskType type) {
        var task = taskRepository.findFirstByTaskTypeAndActiveTrue(type)
                .orElseThrow(() -> new TaskNotFoundException(type));
        // Segment her zaman hesap sahibine yazılır; klavyedeki kişi bank_session.actor_id'de
        var owner = participantRepository.getReferenceById(session.getAccountId());
        return taskSessionRepository.save(new TaskSession(owner, task, session.getBankSessionId()));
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
