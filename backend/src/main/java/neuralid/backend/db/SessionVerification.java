package neuralid.backend.db;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

// Bir oturumun doğrulama sonucu (oturum başına bir tane).
// ENROLLING'de score/threshold null; ACCEPTED/REJECTED'da dolu.
@Entity
@Table(name = "session_verification")
public class SessionVerification {

    @Id
    @Column(name = "session_id")
    private UUID sessionId;

    @Column(name = "participant_id", nullable = false)
    private UUID participantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "task_type", nullable = false)
    private TaskType taskType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private VerificationStatus status;

    @Column(name = "enrolled_count", nullable = false)
    private int enrolledCount;

    @Column(name = "score")
    private Double score;

    @Column(name = "threshold")
    private Double threshold;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected SessionVerification() {
        // JPA için gerekli boş constructor
    }

    private SessionVerification(UUID sessionId, UUID participantId, TaskType taskType, VerificationStatus status,
                                int enrolledCount, Double score, Double threshold) {
        this.sessionId = sessionId;
        this.participantId = participantId;
        this.taskType = taskType;
        this.status = status;
        this.enrolledCount = enrolledCount;
        this.score = score;
        this.threshold = threshold;
        this.createdAt = OffsetDateTime.now();
    }

    public static SessionVerification enrolling(UUID sessionId, UUID participantId, TaskType taskType, int enrolledCount) {
        return new SessionVerification(sessionId, participantId, taskType, VerificationStatus.ENROLLING,
                enrolledCount, null, null);
    }

    public static SessionVerification verified(UUID sessionId, UUID participantId, TaskType taskType,
                                               int enrolledCount, double score, double threshold) {
        return new SessionVerification(sessionId, participantId, taskType, statusOf(score, threshold),
                enrolledCount, score, threshold);
    }

    // Yeniden skorlama: yalnızca profile göre skorlanmış (ENROLLING olmayan) oturumda
    public void rescore(double score, double threshold) {
        if (status == VerificationStatus.ENROLLING) {
            throw new IllegalStateException("Enrolling session has no score: " + sessionId);
        }
        this.score = score;
        this.threshold = threshold;
        this.status = statusOf(score, threshold);
    }

    private static VerificationStatus statusOf(double score, double threshold) {
        return score < threshold ? VerificationStatus.ACCEPTED : VerificationStatus.REJECTED;
    }

    public UUID getSessionId() { return sessionId; }
    public UUID getParticipantId() { return participantId; }
    public TaskType getTaskType() { return taskType; }
    public VerificationStatus getStatus() { return status; }
    public int getEnrolledCount() { return enrolledCount; }
    public Double getScore() { return score; }
    public Double getThreshold() { return threshold; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
