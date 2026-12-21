package neuralid.backend.service.risk;

// Robust z seviyesi; sıra önemli (karşılaştırma ordinal ile)
public enum AnomalyLevel {
    NONE, MILD, MODERATE, SERIOUS, CRITICAL;

    public boolean atLeast(AnomalyLevel other) {
        return compareTo(other) >= 0;
    }

    static AnomalyLevel min(AnomalyLevel a, AnomalyLevel b) {
        return a.compareTo(b) <= 0 ? a : b;
    }
}
