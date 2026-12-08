package neuralid.backend.service.extraction;

import neuralid.backend.db.BehaviorVector;
import neuralid.backend.db.BehaviorVectorRepository;
import neuralid.backend.db.InteractionEventRepository;
import neuralid.backend.db.NewInteractionEvent;
import neuralid.backend.db.SessionStatus;
import neuralid.backend.db.TaskSession;
import neuralid.backend.db.TaskSessionRepository;
import neuralid.backend.service.SessionNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class FeatureExtractionService {

    private static final Logger log = LoggerFactory.getLogger(FeatureExtractionService.class);

    private final TaskSessionRepository taskSessionRepository;
    private final InteractionEventRepository interactionEventRepository;
    private final BehaviorVectorRepository behaviorVectorRepository;
    private final FeatureExtractorRegistry extractorRegistry;

    public FeatureExtractionService(TaskSessionRepository taskSessionRepository,
                                    InteractionEventRepository interactionEventRepository,
                                    BehaviorVectorRepository behaviorVectorRepository,
                                    FeatureExtractorRegistry extractorRegistry) {
        this.taskSessionRepository = taskSessionRepository;
        this.interactionEventRepository = interactionEventRepository;
        this.behaviorVectorRepository = behaviorVectorRepository;
        this.extractorRegistry = extractorRegistry;
    }

    /**
     * SUBMITTED oturumun olaylarından davranış vektörünü hesaplar, behavior_vector'e yazar
     * ve oturumu PROCESSED yapar. Hepsi tek transaction'da: biri başarısız olursa hiçbiri kalmaz.
     * Oturum SUBMITTED değilse (ör. aynı olay iki kez işlendi) hiçbir şey yapmaz.
     */
    @Transactional
    public void extract(UUID sessionId) {
        TaskSession session = taskSessionRepository.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new SessionNotFoundException(sessionId));

        if (session.getStatus() != SessionStatus.SUBMITTED) {
            log.info("Skipping feature extraction for session {}: status is {}", sessionId, session.getStatus());
            return;
        }
        if (behaviorVectorRepository.existsBySessionId(sessionId)) {
            log.warn("Behavior vector already exists for session {}, marking PROCESSED", sessionId);
            session.setStatus(SessionStatus.PROCESSED);
            return;
        }

        List<NewInteractionEvent> events = interactionEventRepository.findBySessionIdOrdered(sessionId);
        ExtractionContext context = new ExtractionContext(
                sessionId,
                session.getTask().getTaskType(),
                session.getStartedAt().toInstant().toEpochMilli(),
                session.getSubmittedAt().toInstant().toEpochMilli(),
                events,
                session.getTask().getContent()
        );

        FeatureVector vector = extractorRegistry.forTaskType(context.taskType()).extract(context);
        behaviorVectorRepository.save(new BehaviorVector(sessionId, vector.names(), vector.values()));
        session.setStatus(SessionStatus.PROCESSED);

        log.debug("Extracted {} features from {} events for session {}", vector.names().length, events.size(), sessionId);
    }

    // extract() başarısız olduğunda ayrı bir transaction'da çağrılır: SUBMITTED → FAILED
    @Transactional
    public void markFailed(UUID sessionId) {
        taskSessionRepository.findByIdForUpdate(sessionId).ifPresent(session -> {
            if (session.getStatus() == SessionStatus.SUBMITTED) {
                session.setStatus(SessionStatus.FAILED);
            }
        });
    }
}
