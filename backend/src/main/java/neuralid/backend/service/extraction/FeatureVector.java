package neuralid.backend.service.extraction;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

// Sıralı (isim → değer) özellik listesi. Ekleme sırası behavior_vector'deki dizi sırasıdır.
public final class FeatureVector {

    /**
     * Değeri küçük bir tam sayı olan (sayım) özellikler. Doğrulamada bunların sapma tabanı
     * sürekli özelliklerden farklıdır: bkz. {@code ScaledManhattan}. Yeni bir sayım özelliği
     * eklenirse buraya da eklenmeli. Adlar alan öneksizdir; denetim için {@link #isCountFeature}.
     */
    public static final Set<String> COUNT_FEATURES = Set.of(
            AbstractFeatureExtractor.PAUSE_COUNT,
            AbstractFeatureExtractor.NAVIGATION_COUNT,
            MouseFeatureExtractor.OVERSHOOT_COUNT,
            CodeEntryFeatureExtractor.CORRECTION_COUNT,
            SegmentFeatures.PASTE_COUNT,
            SegmentFeatures.TAB_SWITCH_COUNT,
            // 100 karakter/basışta sayım: taban 1 = 100'de bir olay
            ParagraphFeatureExtractor.ERRORS_PER_100,
            ParagraphFeatureExtractor.PAUSES_PER_100,
            ParagraphFeatureExtractor.ALIGNED_ERRORS_PER_100,
            ParagraphFeatureExtractor.BACKSPACES_PER_100,
            ParagraphFeatureExtractor.CORRECTED_ERRORS_PER_100,
            ParagraphFeatureExtractor.UNCORRECTED_ERRORS_PER_100,
            ParagraphFeatureExtractor.CONSECUTIVE_ERRORS_PER_100,
            // Fare testleri (adları test önekiyle: tgt_, sld_, trc_; BankField öneki değil)
            TargetFeatureExtractor.OVERSHOOT_COUNT,
            TargetFeatureExtractor.MISS_COUNT,
            SliderFeatureExtractor.OVERSHOOT_COUNT,
            SliderFeatureExtractor.REVERSAL_COUNT,
            SliderFeatureExtractor.POST_RELEASE_CORRECTION_COUNT,
            TraceFeatureExtractor.CORRECTION_COUNT,
            // Kod girişi (code_ alan önekiyle) ve Stroop (strp_ test önekiyle)
            DigitCodeFeatureExtractor.WRONG_CODE_COUNT,
            StroopFeatureExtractor.ERRORS_PER_100,
            StroopFeatureExtractor.TIMEOUT_COUNT,
            StroopFeatureExtractor.ANTICIPATION_COUNT
    );

    /**
     * Örneği olmayabilen özellikler: değeri NaN = eksik (ör. hata yapılmayan oturumda hatayı fark etme süresi).
     * 0 yazılsaydı "anında fark etti" gibi okunurdu. Profilde ortalama ve sapma yalnızca değeri olan
     * oturumlardan çıkar; skorda eksik özellik atlanır ve kalanların ağırlığı yeniden normalize edilir
     * ({@code ScaledManhattan}). Adlar alan öneksizdir. Başka hiçbir özellik NaN olamaz.
     */
    public static final Set<String> MAY_BE_MISSING = Set.of(
            ParagraphFeatureExtractor.ERROR_NOTICE_MS,
            ParagraphFeatureExtractor.ERROR_FIX_MS,
            ParagraphFeatureExtractor.POST_ERROR_INTERVAL_MS,
            ParagraphFeatureExtractor.POST_ERROR_SLOWDOWN);

    // Çift süreleri de eksik olabilir (PairTimings: oturumda yeterli örnek yoksa)
    public static boolean mayBeMissing(String name) {
        String base = BankField.stripPrefix(name);
        return MAY_BE_MISSING.contains(base)
                || base.startsWith(PairTimings.DD_PREFIX) || base.startsWith(PairTimings.UD_PREFIX)
                || base.startsWith(PairTimings.DDN_PREFIX) || base.startsWith(PairTimings.DD_MAD_PREFIX);
    }

    // Alan önekli adlar da sayılır: "pwd_pauseCount" → pauseCount
    public static boolean isCountFeature(String name) {
        return COUNT_FEATURES.contains(BankField.stripPrefix(name));
    }

    /**
     * Değeri milisaniye cinsinden süre olan özellikler: adı "Ms" ile bitenler ve TYPING'in tuş
     * başına (dwell_*) ve çift başına (flight_*) süreleri. Doğrulamada bunlara ms tabanı uygulanır:
     * bkz. {@code ScaledManhattan}. Yeni bir süre özelliğine bu kurala uyan bir ad verilmeli.
     * Alan öneki ({@link BankField}) yok sayılır: "desc_flight_a_r" de bir süredir.
     */
    public static boolean isMillisecondFeature(String name) {
        String base = BankField.stripPrefix(name);
        return base.endsWith("Ms")
                || base.startsWith(TypingFeatureExtractor.DWELL_PREFIX)
                || base.startsWith(TypingFeatureExtractor.FLIGHT_PREFIX)
                || base.startsWith(PairTimings.DD_PREFIX) || base.startsWith(PairTimings.UD_PREFIX)
                || base.startsWith(PairTimings.DD_MAD_PREFIX);
    }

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
            if (Double.isInfinite(value) || (Double.isNaN(value) && !mayBeMissing(name))) {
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
