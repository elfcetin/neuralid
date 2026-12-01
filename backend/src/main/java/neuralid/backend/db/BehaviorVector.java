package neuralid.backend.db;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

// Oturumdan çıkarılan davranış vektörü (oturum başına bir tane).
// feature_names[i] ↔ features[i]: isimler ve değerler aynı sırada saklanır.
@Entity
@Table(name = "behavior_vector")
public class BehaviorVector {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "vector_id")
    private UUID vectorId;

    @Column(name = "session_id", nullable = false, unique = true)
    private UUID sessionId;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "feature_names", nullable = false, columnDefinition = "text[]")
    private String[] featureNames;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "features", nullable = false, columnDefinition = "double precision[]")
    private double[] features;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected BehaviorVector() {
        // JPA için gerekli boş constructor
    }

    public BehaviorVector(UUID sessionId, String[] featureNames, double[] features) {
        if (featureNames.length != features.length) {
            throw new IllegalArgumentException("featureNames and features must have the same length");
        }
        this.sessionId = sessionId;
        this.featureNames = featureNames.clone();
        this.features = features.clone();
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getVectorId() { return vectorId; }
    public UUID getSessionId() { return sessionId; }
    public String[] getFeatureNames() { return featureNames.clone(); }
    public double[] getFeatures() { return features.clone(); }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
