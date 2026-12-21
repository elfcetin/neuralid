package neuralid.backend.service.verification;

import neuralid.backend.service.extraction.AbstractFeatureExtractor;
import neuralid.backend.service.extraction.BankField;
import neuralid.backend.service.extraction.CodeEntryFeatureExtractor;
import neuralid.backend.service.extraction.PairTimings;
import neuralid.backend.service.extraction.ParagraphFeatureExtractor;
import neuralid.backend.service.extraction.TypingFeatureExtractor;

import java.util.Set;

/**
 * PARAGRAPH özelliklerinin skor grupları (algo-v2, Parça B). {@link #of} null dönen özellik vektörde ölçüm
 * olarak kalır ama skora girmez:
 * <ul>
 *   <li>{@code errorsPer100}: konum karşılaştırması zincirleme hata sayar; yerine hizalamaya dayalı hata
 *       özellikleri ({@link #ERRORS});</li>
 *   <li>{@code correctionCount}: silme sayısı, {@code backspacesPer100} ile aynı davranış;</li>
 *   <li>{@code flight_<a>_<b>} (eski 11 çift, up-to-down ortalama): yerini {@code ud_}/{@code dd_} çiftleri aldı;</li>
 *   <li>{@code ddMad_}, {@code ddCount_}: güvenilirlik bilgisi.</li>
 * </ul>
 */
public enum ParagraphGroup {
    TRANSITIONS, ERRORS, DWELL, RHYTHM, PAUSES;

    private static final Set<String> ERROR_FEATURES = Set.copyOf(ParagraphFeatureExtractor.ERROR_FEATURES);
    private static final String WORD_BOUNDARY_START = TypingFeatureExtractor.FLIGHT_PREFIX + "LETTER_SPACE";
    private static final String WORD_BOUNDARY_END = TypingFeatureExtractor.FLIGHT_PREFIX + "SPACE_LETTER";

    /** Paragraf alanı özelliğinin grubu; skora girmeyenler ve alan dışı özellikler için null. */
    public static ParagraphGroup of(String featureName) {
        if (BankField.ofFeature(featureName) != BankField.PARAGRAPH) {
            return null;
        }
        String base = BankField.stripPrefix(featureName);
        if (base.startsWith(PairTimings.DD_PREFIX) || base.startsWith(PairTimings.UD_PREFIX)
                || base.startsWith(PairTimings.DDN_PREFIX) || base.startsWith("digraph")
                || base.equals(ParagraphFeatureExtractor.FAR_NEAR_RATIO)
                || base.equals(WORD_BOUNDARY_START) || base.equals(WORD_BOUNDARY_END)) {
            return TRANSITIONS;
        }
        if (ERROR_FEATURES.contains(base)) {
            return ERRORS;
        }
        if (base.startsWith(TypingFeatureExtractor.DWELL_PREFIX) || base.equals(AbstractFeatureExtractor.DWELL_MEAN_MS)
                || base.equals(AbstractFeatureExtractor.DWELL_STD_MS)
                || base.equals(ParagraphFeatureExtractor.TURKISH_DWELL_MEAN_MS)) {
            return DWELL;
        }
        if (base.equals(AbstractFeatureExtractor.FLIGHT_MEAN_MS) || base.equals(AbstractFeatureExtractor.FLIGHT_STD_MS)
                || base.equals(CodeEntryFeatureExtractor.TOTAL_TYPING_TIME_MS)) {
            return RHYTHM;
        }
        if (base.equals(AbstractFeatureExtractor.PAUSE_COUNT) || base.equals(ParagraphFeatureExtractor.PAUSES_PER_100)
                || base.equals(ParagraphFeatureExtractor.PAUSE_TOTAL_MS)) {
            return PAUSES;
        }
        return null;
    }
}
