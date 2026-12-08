package neuralid.backend.service.extraction;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

// Sıralı (isim → değer) özellik listesi. Ekleme sırası behavior_vector'deki dizi sırasıdır.
public final class FeatureVector {

    /**
     * Değeri küçük bir tam sayı olan (sayım) özellikler. Doğrulamada bunların sapma tabanı
     * sürekli özelliklerden farklıdır: bkz. {@code ScaledManhattan}. Yeni bir sayım özelliği
     * eklenirse buraya da eklenmeli.
     */
    public static final Set<String> COUNT_FEATURES = Set.of(
            AbstractFeatureExtractor.PAUSE_COUNT,
            AbstractFeatureExtractor.NAVIGATION_COUNT,
            LogicFeatureExtractor.ANSWER_REVISION_COUNT,
            PuzzleFeatureExtractor.PUZZLE_CELL_CLICK_COUNT,
            PuzzleFeatureExtractor.DISTINCT_PUZZLE_CELL_COUNT,
            MouseFeatureExtractor.OVERSHOOT_COUNT,
            CodeEntryFeatureExtractor.CORRECTION_COUNT
    );

    private final Map<String, Double> features;

    private FeatureVector(Map<String, Double> features) {
        this.features = features;
    }

    public static Builder builder() {
        return new Builder();
    }

    public String[] names() {
        return features.keySet().toArray(String[]::new);
    }

    public double[] values() {
        return features.values().stream().mapToDouble(Double::doubleValue).toArray();
    }

    public double get(String name) {
        Double value = features.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Unknown feature: " + name);
        }
        return value;
    }

    public Map<String, Double> asMap() {
        return Map.copyOf(features);
    }

    public static final class Builder {
        private final Map<String, Double> features = new LinkedHashMap<>();

        public Builder put(String name, double value) {
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                throw new IllegalArgumentException("Feature " + name + " is not finite: " + value);
            }
            if (features.putIfAbsent(name, value) != null) {
                throw new IllegalStateException("Duplicate feature: " + name);
            }
            return this;
        }

        public FeatureVector build() {
            return new FeatureVector(new LinkedHashMap<>(features));
        }
    }
}
