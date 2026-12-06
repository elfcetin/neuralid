package neuralid.backend.db;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

// Katılımcının bir görev tipindeki referans profili. feature_names[i] ↔ means[i] ↔ mads[i].
// Oluşturulduktan sonra değişmez (@Immutable: Hibernate update üretmez).
@Entity
@Immutable
@IdClass(ParticipantProfile.Key.class)
@Table(name = "participant_profile")
public class ParticipantProfile {

    @Id
    @Column(name = "participant_id")
    private UUID participantId;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "task_type")
    private TaskType taskType;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "feature_names", nullable = false, columnDefinition = "text[]")
    private String[] featureNames;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "means", nullable = false, columnDefinition = "double precision[]")
    private double[] means;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "mads", nullable = false, columnDefinition = "double precision[]")
    private double[] mads;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "session_ids", nullable = false, columnDefinition = "uuid[]")
    private UUID[] sessionIds;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected ParticipantProfile() {
        // JPA için gerekli boş constructor
    }

    public ParticipantProfile(UUID participantId, TaskType taskType, String[] featureNames,
                              double[] means, double[] mads, UUID[] sessionIds) {
        if (featureNames.length != means.length || featureNames.length != mads.length) {
            throw new IllegalArgumentException("featureNames, means and mads must have the same length");
        }
        this.participantId = participantId;
        this.taskType = taskType;
        this.featureNames = featureNames.clone();
        this.means = means.clone();
        this.mads = mads.clone();
        this.sessionIds = sessionIds.clone();
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getParticipantId() { return participantId; }
    public TaskType getTaskType() { return taskType; }
    public String[] getFeatureNames() { return featureNames.clone(); }
    public double[] getMeans() { return means.clone(); }
    public double[] getMads() { return mads.clone(); }
    public UUID[] getSessionIds() { return sessionIds.clone(); }
    public OffsetDateTime getCreatedAt() { return createdAt; }

    // @IdClass: alan adları entity'deki @Id alanlarıyla eşleşmeli
    public static class Key implements Serializable {

        private UUID participantId;
        private TaskType taskType;

        protected Key() {
            // JPA için gerekli boş constructor
        }

        public Key(UUID participantId, TaskType taskType) {
            this.participantId = participantId;
            this.taskType = taskType;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key other
                    && Objects.equals(participantId, other.participantId)
                    && taskType == other.taskType;
        }

        @Override
        public int hashCode() {
            return Objects.hash(participantId, taskType);
        }
    }
}
